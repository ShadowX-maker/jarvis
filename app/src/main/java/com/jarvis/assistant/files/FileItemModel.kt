package com.jarvis.assistant.files

import java.util.Locale

/**
 * Models for smart on-device file, folder, media, and installed-app discovery.
 */
enum class FileCategory(val label: String) {
    PDF("PDF"),
    DOCUMENT("Document"),
    SPREADSHEET("Spreadsheet"),
    TEXT("Text"),
    AUDIO_MUSIC("Audio/Music"),
    IMAGE("Image"),
    VIDEO("Video"),
    APK("APK"),
    FOLDER("Folder"),
    APP("App"),
    ANY("Any");

    companion object {
        fun fromRaw(raw: String): FileCategory = when (raw.trim().lowercase(Locale.US)) {
            "pdf" -> PDF
            "doc", "docx", "document", "word" -> DOCUMENT
            "xls", "xlsx", "csv", "excel", "spreadsheet" -> SPREADSHEET
            "txt", "md", "text", "notes" -> TEXT
            "audio", "music", "mp3", "song", "audio_music" -> AUDIO_MUSIC
            "img", "image", "photo", "pic" -> IMAGE
            "vid", "video", "mp4" -> VIDEO
            "apk" -> APK
            "folder", "dir", "directory" -> FOLDER
            "app", "application" -> APP
            else -> ANY
        }

        fun fromFileName(name: String): FileCategory {
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
            return when (ext) {
                "pdf" -> PDF
                "doc", "docx", "odt", "rtf", "ppt", "pptx" -> DOCUMENT
                "xls", "xlsx", "csv", "ods" -> SPREADSHEET
                "txt", "md", "json", "xml", "log", "kt", "py" -> TEXT
                "mp3", "wav", "m4a", "flac", "ogg", "aac" -> AUDIO_MUSIC
                "jpg", "jpeg", "png", "webp", "heic", "gif" -> IMAGE
                "mp4", "mkv", "mov", "avi", "webm" -> VIDEO
                "apk" -> APK
                else -> ANY
            }
        }
    }
}

data class SmartFileMatch(
    val id: String,
    val name: String,
    val path: String,
    val uri: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val category: FileCategory,
    val matchScore: Float,
    val packageName: String? = null
) {
    fun humanSize(): String = when {
        sizeBytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", sizeBytes / 1_048_576.0)
        sizeBytes >= 1_024L -> "${sizeBytes / 1_024L} KB"
        sizeBytes > 0L -> "$sizeBytes B"
        else -> "Unknown"
    }
}
