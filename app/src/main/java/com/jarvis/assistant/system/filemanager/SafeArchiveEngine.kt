package com.jarvis.assistant.system.filemanager

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * OWASP M4 hardened Zip compression & extraction engine.
 * - Blocks Zip-Slip directory traversal (`../`, absolute entry paths, canonical escape).
 * - Blocks Zip-Bomb attacks via max uncompressed bytes, max entry count, and compression ratio guard.
 * - Pure Kotlin / java.util.zip with zero external dependencies and progress callbacks.
 */
object SafeArchiveEngine {

    const val DEFAULT_MAX_UNCOMPRESSED_BYTES: Long = 500L * 1024L * 1024L // 500 MB
    const val DEFAULT_MAX_ENTRIES: Int = 5_000
    const val MAX_COMPRESSION_RATIO: Long = 100L
    private const val BUFFER_SIZE = 16 * 1024

    private val RISKY_ARCHIVE_EXT_REGEX = Regex("\\.(apk|xapk|exe|bat|cmd|sh|js|vbs|scr)$", RegexOption.IGNORE_CASE)
    private val DOUBLE_ARCHIVE_EXT_REGEX = Regex("\\.(pdf|jpg|jpeg|png|mp4|docx?|txt)\\.(apk|xapk|exe|bat|sh)$", RegexOption.IGNORE_CASE)

    data class ArchivePreview(
        val archiveName: String,
        val entryCount: Int,
        val totalUncompressedBytes: Long,
        val hasZipSlipEntry: Boolean,
        val riskyEntries: List<String>,
        val sampleEntries: List<String>
    )

    /**
     * Inspect a `.zip` archive's entries, total uncompressed size, and risky extensions
     * WITHOUT extracting any bytes to disk.
     */
    fun previewArchive(zipFile: File, maxInspectEntries: Int = 500): ArchivePreview {
        if (!zipFile.exists() || !zipFile.isFile || !zipFile.canRead()) {
            return ArchivePreview(zipFile.name, 0, 0L, false, emptyList(), emptyList())
        }
        var count = 0
        var totalSize = 0L
        var zipSlip = false
        val risky = mutableListOf<String>()
        val samples = mutableListOf<String>()

        runCatching {
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null && count < maxInspectEntries) {
                    count++
                    val name = entry.name
                    val normalized = name.replace('\\', '/')
                    if (normalized.startsWith("/") || normalized.contains("\u0000") ||
                        normalized.split('/').any { it == ".." }
                    ) {
                        zipSlip = true
                        risky.add(name)
                    } else if (RISKY_ARCHIVE_EXT_REGEX.containsMatchIn(name) || DOUBLE_ARCHIVE_EXT_REGEX.containsMatchIn(name)) {
                        risky.add(name)
                    }
                    if (entry.size > 0L) totalSize += entry.size
                    if (samples.size < 20) samples.add(name)
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        return ArchivePreview(
            archiveName = zipFile.name,
            entryCount = count,
            totalUncompressedBytes = totalSize,
            hasZipSlipEntry = zipSlip,
            riskyEntries = risky.distinct(),
            sampleEntries = samples
        )
    }

    /**
     * Validate that a Zip entry resolves strictly inside [destinationDir].
     * Pure JVM helper so Zip-Slip defense is directly unit-testable.
     */
    fun resolveSafeEntryTarget(destinationDir: File, entryName: String): File? {
        if (entryName.isBlank()) return null
        val normalized = entryName.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.contains("\u0000")) return null
        if (normalized.split('/').any { it == ".." }) return null

        val destCanonical = destinationDir.canonicalFile
        val targetFile = File(destCanonical, normalized).canonicalFile
        val destPrefix = if (destCanonical.path.endsWith(File.separator)) {
            destCanonical.path
        } else {
            destCanonical.path + File.separator
        }
        return if (targetFile.path == destCanonical.path || targetFile.path.startsWith(destPrefix)) {
            targetFile
        } else {
            null
        }
    }

    /**
     * Returns true if extracting [entryUncompressedBytes] into a stream that has already extracted
     * [alreadyExtractedBytes] exceeds safe Zip-Bomb limits.
     */
    fun isZipBombLimitExceeded(
        entryCount: Int,
        alreadyExtractedBytes: Long,
        compressedSizeHint: Long,
        entryBytesSoFar: Long,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxTotalBytes: Long = DEFAULT_MAX_UNCOMPRESSED_BYTES
    ): Boolean {
        if (entryCount > maxEntries) return true
        if (alreadyExtractedBytes > maxTotalBytes) return true
        if (compressedSizeHint > 0L && entryBytesSoFar > 4L * 1024L * 1024L) {
            val ratio = entryBytesSoFar / compressedSizeHint.coerceAtLeast(1L)
            if (ratio > MAX_COMPRESSION_RATIO) return true
        }
        return false
    }

    /**
     * Compress one or more files/directories into a `.zip` archive.
     */
    fun compressFiles(
        targets: List<File>,
        outputZipFile: File,
        overwriteConfirmed: Boolean = false,
        compressionLevel: Int = Deflater.DEFAULT_COMPRESSION,
        onProgress: ((percent: Int, currentName: String) -> Unit)? = null
    ): ArchiveResult {
        val validTargets = targets.filter { it.exists() && it.canRead() }
        if (validTargets.isEmpty()) {
            return ArchiveResult(false, "Zip karne ke liye koi valid file ya folder nahi mila.")
        }

        if (outputZipFile.exists() && !overwriteConfirmed) {
            return ArchiveResult(
                success = false,
                message = "Target zip '${outputZipFile.name}' pehle se maujood hai. Overwrite confirm karein.",
                archivePath = outputZipFile.absolutePath
            )
        }

        val allFiles = mutableListOf<Pair<File, String>>()
        var totalInputBytes = 0L
        validTargets.forEach { target ->
            if (target.isFile) {
                allFiles.add(target to target.name)
                totalInputBytes += target.length()
            } else if (target.isDirectory) {
                val baseParent = target.parentFile ?: target
                target.walkTopDown().forEach { child ->
                    if (child.isFile && child.canRead() && child.canonicalPath != outputZipFile.canonicalPath) {
                        val relPath = child.relativeTo(baseParent).path.replace('\\', '/')
                        allFiles.add(child to relPath)
                        totalInputBytes += child.length()
                    }
                }
            }
        }

        if (allFiles.isEmpty()) {
            return ArchiveResult(false, "Selected folders khaali hain, zip banayi nahi ja saki.")
        }

        outputZipFile.parentFile?.mkdirs()
        val tempZip = File(outputZipFile.parentFile, ".${outputZipFile.name}.${System.currentTimeMillis()}.tmp")
        var processed = 0
        var writtenInputBytes = 0L
        val buffer = ByteArray(BUFFER_SIZE)

        return try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tempZip))).use { zos ->
                zos.setLevel(compressionLevel.coerceIn(Deflater.NO_COMPRESSION, Deflater.BEST_COMPRESSION))
                for ((file, entryName) in allFiles) {
                    val entry = ZipEntry(entryName).apply {
                        time = file.lastModified()
                    }
                    zos.putNextEntry(entry)
                    BufferedInputStream(FileInputStream(file)).use { bis ->
                        var read: Int
                        while (bis.read(buffer).also { read = it } != -1) {
                            zos.write(buffer, 0, read)
                            writtenInputBytes += read
                        }
                    }
                    zos.closeEntry()
                    processed++
                    val pct = if (totalInputBytes > 0L) {
                        ((writtenInputBytes * 100L) / totalInputBytes).toInt().coerceIn(0, 100)
                    } else {
                        ((processed * 100) / allFiles.size).coerceIn(0, 100)
                    }
                    onProgress?.invoke(pct, file.name)
                }
            }

            if (outputZipFile.exists()) outputZipFile.delete()
            if (!tempZip.renameTo(outputZipFile)) {
                tempZip.copyTo(outputZipFile, overwrite = true)
                tempZip.delete()
            }

            val outputBytes = outputZipFile.length()
            val savedPct = if (totalInputBytes > 0L) {
                (((totalInputBytes - outputBytes).coerceAtLeast(0L) * 100L) / totalInputBytes).toInt()
            } else 0

            ArchiveResult(
                success = true,
                message = "Zip ready: ${outputZipFile.name} ($processed files, $savedPct% space saved).",
                archivePath = outputZipFile.absolutePath,
                processedFiles = processed,
                totalInputBytes = totalInputBytes,
                totalOutputBytes = outputBytes
            )
        } catch (e: Exception) {
            tempZip.delete()
            ArchiveResult(false, "Zip banane mein error: ${e.message ?: "unknown"}")
        }
    }

    /**
     * Safely extract a `.zip` file into [destinationDir].
     * Enforces Zip-Slip canonical path check and Zip-Bomb limits.
     */
    fun extractArchive(
        zipFile: File,
        destinationDir: File,
        conflictStrategy: ConflictStrategy = ConflictStrategy.RENAME_AUTO,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
        maxTotalBytes: Long = DEFAULT_MAX_UNCOMPRESSED_BYTES,
        onProgress: ((extractedCount: Int, currentEntry: String) -> Unit)? = null
    ): ArchiveResult {
        if (!zipFile.exists() || !zipFile.isFile || !zipFile.canRead()) {
            return ArchiveResult(false, "Zip file nahi mili ya readable nahi hai: ${zipFile.name}")
        }

        if (!destinationDir.exists() && !destinationDir.mkdirs()) {
            return ArchiveResult(false, "Destination folder banaya nahi ja saka: ${destinationDir.absolutePath}")
        }

        val blocked = mutableListOf<String>()
        var entryCount = 0
        var extractedFiles = 0
        var skippedFiles = 0
        var totalExtractedBytes = 0L
        val buffer = ByteArray(BUFFER_SIZE)

        return try {
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > maxEntries) {
                        return ArchiveResult(
                            success = false,
                            message = "Zip-Bomb guard triggered: archive mein $maxEntries se zyada entries hain.",
                            archivePath = zipFile.absolutePath,
                            outputDirPath = destinationDir.absolutePath,
                            processedFiles = extractedFiles,
                            skippedFiles = skippedFiles,
                            totalInputBytes = zipFile.length(),
                            totalOutputBytes = totalExtractedBytes,
                            blockedEntries = blocked
                        )
                    }

                    val rawName = entry.name
                    val safeTarget = resolveSafeEntryTarget(destinationDir, rawName)
                    if (safeTarget == null) {
                        blocked.add(rawName)
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }

                    if (entry.isDirectory) {
                        safeTarget.mkdirs()
                    } else {
                        val finalTarget = resolveConflictTarget(safeTarget, conflictStrategy)
                        if (finalTarget == null) {
                            skippedFiles++
                            zis.closeEntry()
                            entry = zis.nextEntry
                            continue
                        }

                        finalTarget.parentFile?.mkdirs()
                        var entryBytes = 0L
                        val compressedHint = entry.compressedSize
                        BufferedOutputStream(FileOutputStream(finalTarget)).use { bos ->
                            var read: Int
                            while (zis.read(buffer).also { read = it } != -1) {
                                entryBytes += read
                                totalExtractedBytes += read
                                if (isZipBombLimitExceeded(
                                        entryCount = entryCount,
                                        alreadyExtractedBytes = totalExtractedBytes,
                                        compressedSizeHint = compressedHint,
                                        entryBytesSoFar = entryBytes,
                                        maxEntries = maxEntries,
                                        maxTotalBytes = maxTotalBytes
                                    )
                                ) {
                                    bos.flush()
                                    runCatching { finalTarget.delete() }
                                    return ArchiveResult(
                                        success = false,
                                        message = "Zip-Bomb guard triggered: extracted size safe limit se zyada ho gaya.",
                                        archivePath = zipFile.absolutePath,
                                        outputDirPath = destinationDir.absolutePath,
                                        processedFiles = extractedFiles,
                                        skippedFiles = skippedFiles,
                                        totalInputBytes = zipFile.length(),
                                        totalOutputBytes = totalExtractedBytes,
                                        blockedEntries = blocked + rawName
                                    )
                                }
                                bos.write(buffer, 0, read)
                            }
                        }
                        extractedFiles++
                        onProgress?.invoke(extractedFiles, finalTarget.name)
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val blockedNote = if (blocked.isNotEmpty()) " (${blocked.size} unsafe entries blocked)" else ""
            ArchiveResult(
                success = true,
                message = "Extracted $extractedFiles files to '${destinationDir.name}'$blockedNote.",
                archivePath = zipFile.absolutePath,
                outputDirPath = destinationDir.absolutePath,
                processedFiles = extractedFiles,
                skippedFiles = skippedFiles,
                totalInputBytes = zipFile.length(),
                totalOutputBytes = totalExtractedBytes,
                blockedEntries = blocked
            )
        } catch (e: Exception) {
            ArchiveResult(
                success = false,
                message = "Unzip error: ${e.message ?: "corrupted archive"}",
                archivePath = zipFile.absolutePath,
                outputDirPath = destinationDir.absolutePath,
                blockedEntries = blocked
            )
        }
    }

    fun resolveConflictTarget(target: File, strategy: ConflictStrategy): File? {
        if (!target.exists()) return target
        return when (strategy) {
            ConflictStrategy.SKIP -> null
            ConflictStrategy.OVERWRITE -> target
            ConflictStrategy.RENAME_AUTO -> generateUniqueFile(target)
        }
    }

    fun generateUniqueFile(target: File): File {
        if (!target.exists()) return target
        val parent = target.parentFile ?: return target
        val base = target.nameWithoutExtension
        val ext = target.extension
        var index = 1
        while (index < 10_000) {
            val candidateName = if (ext.isNotEmpty()) "$base ($index).$ext" else "$base ($index)"
            val candidate = File(parent, candidateName)
            if (!candidate.exists()) return candidate
            index++
        }
        return File(parent, "${base}_${System.currentTimeMillis()}" + if (ext.isNotEmpty()) ".$ext" else "")
    }
}
