package com.jarvis.assistant.system.storage.agi

import android.os.Environment
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import java.io.File

/**
 * Identifies oversized old videos (`> 50 MB`, older than `14 days`) and estimates
 * recoverable space under safe H.264/HEVC bitrate reduction (without touching originals).
 */
object SmartVaultCompressor {

    private const val DAY_MS = 24L * 60L * 60L * 1000L
    const val DEFAULT_MIN_SIZE_BYTES = 50L * 1024L * 1024L // 50 MB
    const val DEFAULT_MIN_AGE_DAYS = 14

    data class VideoCandidate(
        val path: String,
        val name: String,
        val sizeBytes: Long,
        val ageDays: Int,
        val estimatedSavedBytes: Long
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("name", name)
            addProperty("path", path)
            addProperty("size_bytes", sizeBytes)
            addProperty("size_human", FileOperationsEngine.formatBytes(sizeBytes))
            addProperty("age_days", ageDays)
            addProperty("estimated_saved_bytes", estimatedSavedBytes)
            addProperty("estimated_saved_human", FileOperationsEngine.formatBytes(estimatedSavedBytes))
        }
    }

    data class CompressorReport(
        val candidates: List<VideoCandidate>,
        val totalSizeBytes: Long,
        val totalEstimatedSavedBytes: Long
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("video_count", candidates.size)
            addProperty("total_size_bytes", totalSizeBytes)
            addProperty("estimated_saved_bytes", totalEstimatedSavedBytes)
            addProperty("estimated_saved_human", FileOperationsEngine.formatBytes(totalEstimatedSavedBytes))
            val arr = JsonArray()
            candidates.take(10).forEach { arr.add(it.toJson()) }
            add("candidates", arr)
        }
    }

    fun scanOversizedVideos(
        minSizeBytes: Long = DEFAULT_MIN_SIZE_BYTES,
        minAgeDays: Int = DEFAULT_MIN_AGE_DAYS,
        nowMs: Long = System.currentTimeMillis()
    ): CompressorReport {
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }
            .getOrElse { File("/storage/emulated/0") }
        val roots = listOf(
            File(extRoot, Environment.DIRECTORY_DCIM),
            File(extRoot, Environment.DIRECTORY_MOVIES),
            File(extRoot, Environment.DIRECTORY_DOWNLOADS),
            File(extRoot, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video")
        ).filter { it.exists() && it.isDirectory }

        val minAgeMs = minAgeDays.toLong() * DAY_MS
        val videoExts = setOf("mp4", "mkv", "mov", "webm")
        val found = mutableListOf<VideoCandidate>()

        for (root in roots) {
            runCatching {
                root.walkTopDown().maxDepth(3).forEach { f ->
                    if (!f.isFile || f.extension.lowercase() !in videoExts) return@forEach
                    val size = f.length()
                    val ageMs = nowMs - f.lastModified()
                    if (size >= minSizeBytes && ageMs >= minAgeMs) {
                        val estSaved = (size * 0.45).toLong() // typical ~45% savings at 720p/lower bitrate
                        found.add(
                            VideoCandidate(
                                path = f.absolutePath,
                                name = f.name,
                                sizeBytes = size,
                                ageDays = (ageMs / DAY_MS).toInt(),
                                estimatedSavedBytes = estSaved
                            )
                        )
                    }
                }
            }
        }

        val sorted = found.sortedByDescending { it.estimatedSavedBytes }
        return CompressorReport(
            candidates = sorted,
            totalSizeBytes = sorted.sumOf { it.sizeBytes },
            totalEstimatedSavedBytes = sorted.sumOf { it.estimatedSavedBytes }
        )
    }
}
