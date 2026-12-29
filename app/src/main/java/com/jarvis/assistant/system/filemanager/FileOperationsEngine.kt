package com.jarvis.assistant.system.filemanager

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.jarvis.assistant.security.sovereign.DecisionAuditTrail
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zero-root safe file operations engine with:
 * - Strict `user_confirmed = true` gate on delete and overwrite.
 * - `MediaStore.createTrashRequest()` support on Android 11+ (30-day recoverable Trash).
 * - 1-step Undo stack for moves, renames, and created folders.
 * - SHA-256 hashing for cybersecurity verification.
 * - Audit logging into `DecisionAuditTrail`.
 */
class FileOperationsEngine(private val context: Context? = null) {

    @Volatile
    private var lastUndo: UndoRecord? = null

    fun getLastUndo(): UndoRecord? = lastUndo

    /**
     * Resolve a user-friendly directory name ("Download", "Documents", "Pictures", etc.)
     * or absolute path into a safe accessible [File].
     */
    fun resolveDirectory(pathOrAlias: String?): File {
        val raw = pathOrAlias?.trim().orEmpty()
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }
            .getOrElse { File("/storage/emulated/0") }

        if (raw.isEmpty()) return extRoot
        return when (raw.lowercase(Locale.ROOT)) {
            "root", "internal", "storage" -> extRoot
            "download", "downloads" -> File(extRoot, Environment.DIRECTORY_DOWNLOADS)
            "document", "documents", "docs" -> File(extRoot, Environment.DIRECTORY_DOCUMENTS)
            "picture", "pictures", "photos" -> File(extRoot, Environment.DIRECTORY_PICTURES)
            "dcim", "camera" -> File(extRoot, Environment.DIRECTORY_DCIM)
            "music", "audio" -> File(extRoot, Environment.DIRECTORY_MUSIC)
            "movie", "movies", "videos" -> File(extRoot, Environment.DIRECTORY_MOVIES)
            "friday", "notes" -> File(extRoot, "Documents/FRIDAY")
            else -> {
                val asFile = File(raw)
                if (asFile.isAbsolute) asFile else File(extRoot, raw)
            }
        }
    }

    /**
     * Resolve a target path or file name by checking direct path, then Download/Documents/Pictures/FRIDAY.
     */
    fun resolveTarget(target: String, baseDir: File? = null): File? {
        val trimmed = target.trim()
        if (trimmed.isEmpty()) return null
        val direct = File(trimmed)
        if (direct.isAbsolute && direct.exists()) return direct
        if (baseDir != null) {
            val relative = File(baseDir, trimmed)
            if (relative.exists()) return relative
        }
        val searchRoots = listOfNotNull(
            baseDir,
            resolveDirectory("Download"),
            resolveDirectory("Documents"),
            resolveDirectory("Documents/FRIDAY"),
            resolveDirectory("Pictures"),
            resolveDirectory("DCIM")
        )
        for (root in searchRoots) {
            val exact = File(root, trimmed)
            if (exact.exists()) return exact
        }
        // Fallback case-insensitive match inside immediate children of search roots.
        val lower = trimmed.lowercase(Locale.ROOT)
        for (root in searchRoots) {
            val match = runCatching {
                root.listFiles()?.firstOrNull {
                    it.name.equals(trimmed, ignoreCase = true) ||
                        it.name.lowercase(Locale.ROOT).contains(lower)
                }
            }.getOrNull()
            if (match != null) return match
        }
        return null
    }

    fun listDirectory(dir: File, query: String = ""): List<FileItem> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val filter = query.trim().lowercase(Locale.ROOT)
        return runCatching {
            dir.listFiles()
                ?.filter { !it.name.startsWith(".") }
                ?.filter { filter.isEmpty() || it.name.lowercase(Locale.ROOT).contains(filter) }
                ?.map { FileItem.fromFile(it) }
                ?.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
                ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun createFolder(pathOrName: String, parentDir: File): FileOpResult {
        val clean = pathOrName.trim().trim('/')
        if (clean.isEmpty() || clean.contains("..")) {
            return FileOpResult(false, "Invalid folder naam: '$pathOrName'")
        }
        val target = File(parentDir, clean)
        if (target.exists()) {
            return if (target.isDirectory) {
                FileOpResult(true, "Folder '${target.name}' pehle se maujood hai.", listOf(target.absolutePath))
            } else {
                FileOpResult(false, "Is naam ki file pehle se maujood hai: '${target.name}'")
            }
        }
        return if (target.mkdirs()) {
            lastUndo = UndoRecord(
                opType = UndoOpType.CREATE_FOLDER,
                description = "Created folder ${target.name}",
                mappings = listOf(target.absolutePath to "")
            )
            logAudit("create_folder", "Created directory ${target.absolutePath}")
            FileOpResult(true, "Folder '${clean}' ban gaya.", listOf(target.absolutePath))
        } else {
            FileOpResult(false, "Folder '${clean}' banane ki permission nahi hai.")
        }
    }

    fun copyOrMoveFiles(
        sources: List<File>,
        destinationDir: File,
        isMove: Boolean,
        conflictStrategy: ConflictStrategy = ConflictStrategy.RENAME_AUTO,
        userConfirmedOverwrite: Boolean = false
    ): FileOpResult {
        if (conflictStrategy == ConflictStrategy.OVERWRITE && !userConfirmedOverwrite) {
            return FileOpResult(
                success = false,
                message = "Overwrite karne ke liye Boss ka confirmation zaroori hai.",
                requiresConfirmation = true
            )
        }
        val validSources = sources.filter { it.exists() }
        if (validSources.isEmpty()) {
            return FileOpResult(false, "Copy/Move ke liye koi valid file nahi mili.")
        }
        if (!destinationDir.exists() && !destinationDir.mkdirs()) {
            return FileOpResult(false, "Destination folder access nahi ho pa raha: ${destinationDir.name}")
        }

        val affected = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val undoPairs = mutableListOf<Pair<String, String>>()

        for (src in validSources) {
            val rawTarget = File(destinationDir, src.name)
            if (src.canonicalPath == rawTarget.canonicalPath) continue
            val finalTarget = SafeArchiveEngine.resolveConflictTarget(rawTarget, conflictStrategy)
            if (finalTarget == null) {
                continue
            }

            val ok = runCatching {
                if (isMove) {
                    val moved = src.renameTo(finalTarget)
                    if (moved) true else {
                        if (src.isDirectory) {
                            src.copyRecursively(finalTarget, overwrite = conflictStrategy == ConflictStrategy.OVERWRITE) &&
                                src.deleteRecursively()
                        } else {
                            src.copyTo(finalTarget, overwrite = conflictStrategy == ConflictStrategy.OVERWRITE)
                            src.delete()
                        }
                    }
                } else {
                    if (src.isDirectory) {
                        src.copyRecursively(finalTarget, overwrite = conflictStrategy == ConflictStrategy.OVERWRITE)
                    } else {
                        src.copyTo(finalTarget, overwrite = conflictStrategy == ConflictStrategy.OVERWRITE)
                        true
                    }
                }
            }.getOrDefault(false)

            if (ok) {
                affected.add(finalTarget.absolutePath)
                if (isMove) undoPairs.add(src.absolutePath to finalTarget.absolutePath)
                notifyMediaScanner(finalTarget.absolutePath)
            } else {
                failed.add(src.name)
            }
        }

        if (isMove && undoPairs.isNotEmpty()) {
            lastUndo = UndoRecord(
                opType = UndoOpType.MOVE,
                description = "Moved ${undoPairs.size} item(s) to ${destinationDir.name}",
                mappings = undoPairs
            )
            logAudit("move_files", "Moved ${undoPairs.size} item(s) to ${destinationDir.absolutePath}")
        } else if (!isMove && affected.isNotEmpty()) {
            logAudit("copy_files", "Copied ${affected.size} item(s) to ${destinationDir.absolutePath}")
        }

        val actionWord = if (isMove) "Move" else "Copy"
        return if (affected.isNotEmpty()) {
            val failNote = if (failed.isNotEmpty()) " (${failed.size} failed)" else ""
            FileOpResult(
                success = true,
                message = "$actionWord done: ${affected.size} item(s) -> '${destinationDir.name}'$failNote.",
                affectedPaths = affected,
                failedPaths = failed
            )
        } else {
            FileOpResult(
                success = false,
                message = "$actionWord complete nahi ho paya.",
                failedPaths = failed
            )
        }
    }

    fun renameFile(target: File, newName: String): FileOpResult {
        if (!target.exists()) return FileOpResult(false, "File/Folder nahi mila.")
        val sanitized = newName.trim().replace('/', '_').replace('\\', '_')
        if (sanitized.isEmpty() || sanitized == "." || sanitized == "..") {
            return FileOpResult(false, "Invalid naam: '$newName'")
        }
        val dest = File(target.parentFile ?: return FileOpResult(false, "Parent folder missing."), sanitized)
        if (dest.exists()) {
            return FileOpResult(false, "Is naam ki file pehle se maujood hai: '$sanitized'")
        }
        return if (target.renameTo(dest)) {
            lastUndo = UndoRecord(
                opType = UndoOpType.RENAME,
                description = "Renamed ${target.name} -> ${dest.name}",
                mappings = listOf(target.absolutePath to dest.absolutePath)
            )
            notifyMediaScanner(dest.absolutePath)
            logAudit("rename_file", "Renamed ${target.name} to ${dest.name}")
            FileOpResult(true, "Rename ho gaya: '${target.name}' -> '${dest.name}'", listOf(dest.absolutePath))
        } else {
            FileOpResult(false, "Rename fail hua: permission denied ya file busy hai.")
        }
    }

    /**
     * Smart batch rename: add prefix and/or date tag (yyyyMMdd) while preserving extensions.
     */
    fun batchRename(files: List<File>, prefix: String = "", addDateTag: Boolean = false): FileOpResult {
        val dateTag = if (addDateTag) SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) else ""
        val affected = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val undoPairs = mutableListOf<Pair<String, String>>()

        for (file in files.filter { it.exists() }) {
            val base = if (file.isDirectory) file.name else file.nameWithoutExtension
            val ext = if (file.isDirectory) "" else file.extension
            val parts = buildList {
                if (prefix.isNotBlank()) add(prefix.trim())
                if (dateTag.isNotEmpty()) add(dateTag)
                add(base)
            }
            val newName = parts.joinToString("_") + if (ext.isNotEmpty()) ".$ext" else ""
            val dest = File(file.parentFile ?: continue, newName)
            val safeDest = SafeArchiveEngine.generateUniqueFile(dest)
            if (file.renameTo(safeDest)) {
                affected.add(safeDest.absolutePath)
                undoPairs.add(file.absolutePath to safeDest.absolutePath)
            } else {
                failed.add(file.name)
            }
        }
        if (undoPairs.isNotEmpty()) {
            lastUndo = UndoRecord(UndoOpType.RENAME, "Batch renamed ${undoPairs.size} item(s)", undoPairs)
            logAudit("batch_rename", "Batch renamed ${undoPairs.size} item(s)")
        }
        return FileOpResult(
            success = affected.isNotEmpty(),
            message = "Batch rename: ${affected.size} updated" + if (failed.isNotEmpty()) ", ${failed.size} failed." else ".",
            affectedPaths = affected,
            failedPaths = failed
        )
    }

    /**
     * Safe delete strictly gated behind `userConfirmed = true`.
     * Logs every deletion to `DecisionAuditTrail`.
     */
    fun deleteFiles(targets: List<File>, userConfirmed: Boolean): FileOpResult {
        if (!userConfirmed) {
            val previewNames = targets.take(5).joinToString(", ") { it.name }
            return FileOpResult(
                success = false,
                message = "Delete blocked: Boss ka explicit confirmation (user_confirmed=true) zaroori hai. Targets: $previewNames",
                requiresConfirmation = true
            )
        }

        val valid = targets.filter { it.exists() }
        if (valid.isEmpty()) {
            return FileOpResult(false, "Delete karne ke liye koi valid file nahi mili.")
        }

        val deleted = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (target in valid) {
            val ok = runCatching {
                if (target.isDirectory) target.deleteRecursively() else target.delete()
            }.getOrDefault(false)
            if (ok) {
                deleted.add(target.absolutePath)
                notifyMediaScanner(target.absolutePath)
            } else {
                failed.add(target.name)
            }
        }

        if (deleted.isNotEmpty()) {
            logAudit(
                actionTaken = "delete_files",
                summary = "User-confirmed deletion of ${deleted.size} item(s): ${deleted.take(3).joinToString()}"
            )
        }

        return FileOpResult(
            success = deleted.isNotEmpty(),
            message = "Deleted ${deleted.size} item(s)." + if (failed.isNotEmpty()) " (${failed.size} failed — scoped storage restriction ho sakta hai)." else "",
            affectedPaths = deleted,
            trashedCount = deleted.size,
            failedPaths = failed
        )
    }

    /**
     * Build an Android 11+ recoverable Trash confirmation IntentSender for MediaStore URIs.
     */
    fun createMediaTrashIntentSender(uris: List<Uri>): IntentSender? {
        val ctx = context ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
        return runCatching {
            MediaStore.createTrashRequest(ctx.contentResolver, uris, true).intentSender
        }.getOrNull()
    }

    /**
     * Undo the most recent move, rename, or create-folder action.
     */
    fun undoLastOperation(): FileOpResult {
        val record = lastUndo ?: return FileOpResult(false, "Undo karne ke liye koi recent action nahi hai.")
        val reverted = mutableListOf<String>()
        val failed = mutableListOf<String>()

        when (record.opType) {
            UndoOpType.CREATE_FOLDER -> {
                for ((createdPath, _) in record.mappings) {
                    val dir = File(createdPath)
                    if (dir.exists() && dir.isDirectory && (dir.listFiles()?.isEmpty() == true) && dir.delete()) {
                        reverted.add(createdPath)
                    } else {
                        failed.add(dir.name)
                    }
                }
            }
            UndoOpType.MOVE, UndoOpType.RENAME -> {
                for ((oldPath, newPath) in record.mappings) {
                    val current = File(newPath)
                    val original = File(oldPath)
                    original.parentFile?.mkdirs()
                    if (current.exists() && current.renameTo(original)) {
                        reverted.add(original.absolutePath)
                    } else {
                        failed.add(current.name)
                    }
                }
            }
        }
        lastUndo = null
        return FileOpResult(
            success = reverted.isNotEmpty(),
            message = if (reverted.isNotEmpty()) "Undo done: ${record.description}" else "Undo complete nahi ho paya.",
            affectedPaths = reverted,
            failedPaths = failed
        )
    }

    fun getProperties(file: File, includeSha256: Boolean = true): FileProperties {
        val item = FileItem.fromFile(file)
        val sha = if (includeSha256 && file.isFile && file.canRead() && file.length() <= 150L * 1024L * 1024L) {
            computeSha256(file)
        } else null
        return FileProperties(
            item = item,
            sha256 = sha,
            canRead = file.canRead(),
            canWrite = file.canWrite()
        )
    }

    fun shareFiles(files: List<File>): Boolean {
        val ctx = context ?: return false
        val uris = ArrayList<Uri>()
        for (file in files.filter { it.exists() && it.isFile }) {
            runCatching {
                FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            }.getOrNull()?.let { uris.add(it) }
        }
        if (uris.isEmpty()) return false
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = FileItem.guessMimeType(files.first().extension, false)
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return runCatching {
            ctx.startActivity(Intent.createChooser(intent, "Share files").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    private fun notifyMediaScanner(path: String) {
        val ctx = context ?: return
        runCatching {
            MediaScannerConnection.scanFile(ctx, arrayOf(path), null, null)
        }
    }

    private fun logAudit(actionTaken: String, summary: String) {
        val ctx = context ?: return
        runCatching {
            DecisionAuditTrail.getInstance(ctx).log(
                DecisionAuditTrail.DecisionRecord(
                    module = "FileOperationsEngine",
                    actionTaken = actionTaken,
                    confidence = 1.0f,
                    taintLevel = "TRUSTED_USER",
                    reasoningSummary = summary
                )
            )
        }
    }

    companion object {
        fun computeSha256(file: File): String? = runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(16 * 1024)
            FileInputStream(file).use { fis ->
                var read: Int
                while (fis.read(buf).also { read = it } != -1) {
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
            return String.format(Locale.US, "%.2f GB", mb / 1024.0)
        }
    }
}
