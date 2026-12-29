package com.jarvis.assistant.system.storage

import android.os.Environment
import android.os.StatFs
import java.io.File
import java.util.Locale

/**
 * Zero-root storage analyzer using `StatFs` and safe accessible directory scans.
 * Categorizes Videos, Images, Screenshots, Audio, APKs, Documents, WhatsApp Media, and old Downloads.
 */
object StorageDeepAnalyzer {

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun analyze(): StorageSummary {
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }
            .getOrElse { File("/storage/emulated/0") }
        val stat = runCatching { StatFs(extRoot.path) }.getOrNull()
        val total = stat?.totalBytes ?: 0L
        val free = stat?.availableBytes ?: 0L
        val used = (total - free).coerceAtLeast(0L)

        var videoBytes = 0L; var videoCount = 0
        var imageBytes = 0L; var imageCount = 0
        var screenshotBytes = 0L; var screenshotCount = 0
        var audioBytes = 0L; var audioCount = 0
        var apkBytes = 0L; var apkCount = 0
        var docBytes = 0L; var docCount = 0
        var waBytes = 0L; var waCount = 0
        var oldDlBytes = 0L; var oldDlCount = 0

        val now = System.currentTimeMillis()
        val oldThreshold = now - 30L * DAY_MS

        val scanRoots = listOf(
            File(extRoot, Environment.DIRECTORY_DOWNLOADS),
            File(extRoot, Environment.DIRECTORY_DOCUMENTS),
            File(extRoot, Environment.DIRECTORY_PICTURES),
            File(extRoot, Environment.DIRECTORY_DCIM),
            File(extRoot, Environment.DIRECTORY_MOVIES),
            File(extRoot, Environment.DIRECTORY_MUSIC),
            File(extRoot, "Android/media/com.whatsapp/WhatsApp/Media")
        ).filter { it.exists() && it.isDirectory }

        var scannedFiles = 0
        val maxFiles = 3_500

        for (root in scanRoots) {
            val isWa = root.absolutePath.contains("whatsapp", ignoreCase = true)
            val isDl = root.name.equals(Environment.DIRECTORY_DOWNLOADS, ignoreCase = true)

            runCatching {
                root.walkTopDown().maxDepth(4).forEach { file ->
                    if (scannedFiles >= maxFiles) return@forEach
                    if (!file.isFile || file.name.startsWith(".")) return@forEach
                    scannedFiles++
                    val size = file.length()
                    val ext = file.extension.lowercase(Locale.ROOT)
                    val lowerPath = file.absolutePath.lowercase(Locale.ROOT)

                    if (isWa) {
                        waBytes += size; waCount++
                    }
                    if (isDl && file.lastModified() in 1L..oldThreshold) {
                        oldDlBytes += size; oldDlCount++
                    }

                    when {
                        ext in setOf("mp4", "mkv", "mov", "webm", "avi", "3gp") -> {
                            videoBytes += size; videoCount++
                        }
                        ext in setOf("jpg", "jpeg", "png", "webp", "heic", "gif") -> {
                            if (lowerPath.contains("screenshot")) {
                                screenshotBytes += size; screenshotCount++
                            } else {
                                imageBytes += size; imageCount++
                            }
                        }
                        ext in setOf("mp3", "m4a", "wav", "ogg", "flac", "aac") -> {
                            audioBytes += size; audioCount++
                        }
                        ext in setOf("apk", "xapk", "apks") -> {
                            apkBytes += size; apkCount++
                        }
                        ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md") -> {
                            docBytes += size; docCount++
                        }
                    }
                }
            }
        }

        val categories = listOf(
            CategoryUsage("Videos", videoBytes, videoCount),
            CategoryUsage("Images", imageBytes, imageCount),
            CategoryUsage("Screenshots", screenshotBytes, screenshotCount),
            CategoryUsage("WhatsApp Media", waBytes, waCount),
            CategoryUsage("Documents", docBytes, docCount),
            CategoryUsage("Audio", audioBytes, audioCount),
            CategoryUsage("APKs", apkBytes, apkCount),
            CategoryUsage("Old Downloads (30d+)", oldDlBytes, oldDlCount)
        ).filter { it.bytes > 0L }.sortedByDescending { it.bytes }

        return StorageSummary(
            totalBytes = total,
            freeBytes = free,
            usedBytes = used,
            categories = categories
        )
    }
}
