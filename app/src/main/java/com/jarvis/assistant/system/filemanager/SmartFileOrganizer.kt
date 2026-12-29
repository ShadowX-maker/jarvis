package com.jarvis.assistant.system.filemanager

import java.io.File
import java.util.Locale

/**
 * Smart clutter organizer with strict dry-run preview before moving any files.
 * Sorts loose files into `PDFs/`, `Images/`, `APKs/`, `Archives/`, `Videos/`, `Audio/`, `Docs/`, `Code/`.
 */
object SmartFileOrganizer {

    fun classifyFolderName(extension: String): String? = when (extension.lowercase(Locale.ROOT)) {
        "pdf" -> "PDFs"
        "jpg", "jpeg", "png", "webp", "gif", "heic", "bmp" -> "Images"
        "apk", "xapk", "apks" -> "APKs"
        "zip", "rar", "7z", "tar", "gz", "bz2" -> "Archives"
        "mp4", "mkv", "mov", "avi", "webm", "3gp" -> "Videos"
        "mp3", "wav", "m4a", "ogg", "flac", "aac" -> "Audio"
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "txt", "md" -> "Docs"
        "kt", "java", "py", "js", "ts", "html", "css", "json", "xml", "sh", "sql", "c", "cpp" -> "Code"
        else -> null
    }

    /**
     * Build a non-destructive dry-run preview plan for immediate loose files inside [folder].
     */
    fun buildPlan(folder: File): OrganizePlan {
        if (!folder.exists() || !folder.isDirectory) {
            return OrganizePlan(folder.absolutePath, emptyList(), emptyMap(), 0L)
        }
        val moves = mutableListOf<OrganizeMoveItem>()
        val counts = linkedMapOf<String, Int>()
        var totalBytes = 0L

        val children = runCatching { folder.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        for (file in children) {
            if (!file.isFile || file.name.startsWith(".")) continue
            val bucket = classifyFolderName(file.extension) ?: continue
            val targetDir = File(folder, bucket)
            val targetPath = File(targetDir, file.name).absolutePath
            val size = runCatching { file.length() }.getOrDefault(0L)
            moves.add(
                OrganizeMoveItem(
                    sourcePath = file.absolutePath,
                    fileName = file.name,
                    targetFolderName = bucket,
                    targetPath = targetPath,
                    sizeBytes = size
                )
            )
            counts[bucket] = (counts[bucket] ?: 0) + 1
            totalBytes += size
        }

        return OrganizePlan(
            rootFolder = folder.absolutePath,
            items = moves.sortedBy { it.targetFolderName },
            categoryCounts = counts,
            totalBytes = totalBytes
        )
    }

    /**
     * Execute a previously previewed [OrganizePlan] safely (never overwrites existing files).
     */
    fun applyPlan(plan: OrganizePlan, fileOps: FileOperationsEngine): FileOpResult {
        if (plan.items.isEmpty()) {
            return FileOpResult(true, "Organize karne ke liye koi files nahi hain.")
        }
        val root = File(plan.rootFolder)
        var movedCount = 0
        val failed = mutableListOf<String>()
        val affected = mutableListOf<String>()

        val grouped = plan.items.groupBy { it.targetFolderName }
        for ((folderName, groupItems) in grouped) {
            val targetDir = File(root, folderName)
            val sources = groupItems.map { File(it.sourcePath) }.filter { it.exists() }
            if (sources.isEmpty()) continue
            val res = fileOps.copyOrMoveFiles(
                sources = sources,
                destinationDir = targetDir,
                isMove = true,
                conflictStrategy = ConflictStrategy.RENAME_AUTO
            )
            movedCount += res.affectedPaths.size
            affected.addAll(res.affectedPaths)
            failed.addAll(res.failedPaths)
        }

        return FileOpResult(
            success = movedCount > 0,
            message = "Organized $movedCount files into ${grouped.size} folders." +
                if (failed.isNotEmpty()) " (${failed.size} failed)" else "",
            affectedPaths = affected,
            failedPaths = failed
        )
    }
}
