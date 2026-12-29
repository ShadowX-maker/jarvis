package com.jarvis.assistant.system.filemanager

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.File

/**
 * Shared models for F.R.I.D.A.Y.'s v9.9 Autonomous File Manager & Archive Engine.
 * All operations are strictly zero-root and confirm-gated for destructive actions.
 */
enum class ConflictStrategy {
    SKIP,
    RENAME_AUTO,
    OVERWRITE
}

enum class UndoOpType {
    MOVE,
    RENAME,
    CREATE_FOLDER
}

data class FileItem(
    val name: String,
    val absolutePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val extension: String,
    val mimeType: String,
    val childCount: Int = 0
) {
    val isZip: Boolean
        get() = !isDirectory && extension.equals("zip", ignoreCase = true)

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("name", name)
        addProperty("path", absolutePath)
        addProperty("is_directory", isDirectory)
        addProperty("size_bytes", sizeBytes)
        addProperty("last_modified_ms", lastModifiedMs)
        addProperty("extension", extension)
        addProperty("mime_type", mimeType)
        if (isDirectory) addProperty("child_count", childCount)
    }

    companion object {
        fun fromFile(file: File): FileItem {
            val ext = if (file.isDirectory) "" else file.extension.lowercase()
            return FileItem(
                name = file.name,
                absolutePath = file.absolutePath,
                isDirectory = file.isDirectory,
                sizeBytes = if (file.isDirectory) 0L else runCatching { file.length() }.getOrDefault(0L),
                lastModifiedMs = runCatching { file.lastModified() }.getOrDefault(0L),
                extension = ext,
                mimeType = guessMimeType(ext, file.isDirectory),
                childCount = if (file.isDirectory) runCatching { file.listFiles()?.size ?: 0 }.getOrDefault(0) else 0
            )
        }

        fun guessMimeType(ext: String, isDir: Boolean): String {
            if (isDir) return "inode/directory"
            return when (ext.lowercase()) {
                "pdf" -> "application/pdf"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                "mp4", "mkv", "mov", "webm" -> "video/*"
                "mp3", "wav", "m4a", "ogg", "flac" -> "audio/*"
                "zip", "rar", "7z", "tar", "gz" -> "application/zip"
                "apk" -> "application/vnd.android.package-archive"
                "txt", "md", "log", "csv" -> "text/plain"
                "json", "xml", "kt", "java", "py", "js", "ts", "html", "css" -> "text/plain"
                "doc", "docx" -> "application/msword"
                "xls", "xlsx" -> "application/vnd.ms-excel"
                "ppt", "pptx" -> "application/vnd.ms-powerpoint"
                else -> "application/octet-stream"
            }
        }
    }
}

data class FileProperties(
    val item: FileItem,
    val sha256: String? = null,
    val canRead: Boolean = true,
    val canWrite: Boolean = true
) {
    fun toJson(): JsonObject = item.toJson().apply {
        sha256?.let { addProperty("sha256", it) }
        addProperty("can_read", canRead)
        addProperty("can_write", canWrite)
    }
}

data class ArchiveResult(
    val success: Boolean,
    val message: String,
    val archivePath: String? = null,
    val outputDirPath: String? = null,
    val processedFiles: Int = 0,
    val skippedFiles: Int = 0,
    val totalInputBytes: Long = 0L,
    val totalOutputBytes: Long = 0L,
    val blockedEntries: List<String> = emptyList()
) {
    val savedBytes: Long
        get() = (totalInputBytes - totalOutputBytes).coerceAtLeast(0L)

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("success", success)
        addProperty("message", message)
        archivePath?.let { addProperty("archive_path", it) }
        outputDirPath?.let { addProperty("output_dir", it) }
        addProperty("processed_files", processedFiles)
        addProperty("skipped_files", skippedFiles)
        addProperty("input_bytes", totalInputBytes)
        addProperty("output_bytes", totalOutputBytes)
        addProperty("saved_bytes", savedBytes)
        if (blockedEntries.isNotEmpty()) {
            add("blocked_entries", JsonArray().apply { blockedEntries.forEach { add(it) } })
        }
    }
}

data class FileOpResult(
    val success: Boolean,
    val message: String,
    val affectedPaths: List<String> = emptyList(),
    val requiresConfirmation: Boolean = false,
    val trashedCount: Int = 0,
    val failedPaths: List<String> = emptyList()
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("success", success)
        addProperty("message", message)
        addProperty("requires_confirmation", requiresConfirmation)
        addProperty("trashed_count", trashedCount)
        if (affectedPaths.isNotEmpty()) {
            add("affected_paths", JsonArray().apply { affectedPaths.forEach { add(it) } })
        }
        if (failedPaths.isNotEmpty()) {
            add("failed_paths", JsonArray().apply { failedPaths.forEach { add(it) } })
        }
    }
}

data class UndoRecord(
    val opType: UndoOpType,
    val description: String,
    val mappings: List<Pair<String, String>>,
    val timestampMs: Long = System.currentTimeMillis()
)

data class OrganizeMoveItem(
    val sourcePath: String,
    val fileName: String,
    val targetFolderName: String,
    val targetPath: String,
    val sizeBytes: Long
)

data class OrganizePlan(
    val rootFolder: String,
    val items: List<OrganizeMoveItem>,
    val categoryCounts: Map<String, Int>,
    val totalBytes: Long
) {
    fun toSummaryText(): String {
        if (items.isEmpty()) return "Is folder mein organize karne layak koi clutter files nahi mili."
        val parts = categoryCounts.entries
            .sortedByDescending { it.value }
            .joinToString(", ") { "${it.value} ${it.key}" }
        return "${items.size} files organize hongi: $parts"
    }

    fun toJson(executed: Boolean = false): JsonObject = JsonObject().apply {
        addProperty("root_folder", rootFolder)
        addProperty("executed", executed)
        addProperty("total_files", items.size)
        addProperty("total_bytes", totalBytes)
        addProperty("summary", toSummaryText())
        val countsObj = JsonObject()
        categoryCounts.forEach { (k, v) -> countsObj.addProperty(k, v) }
        add("categories", countsObj)
        val arr = JsonArray()
        items.take(20).forEach { item ->
            arr.add(JsonObject().apply {
                addProperty("file", item.fileName)
                addProperty("to", item.targetFolderName)
                addProperty("size_bytes", item.sizeBytes)
            })
        }
        add("preview_items", arr)
    }
}
