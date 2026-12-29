package com.jarvis.assistant.media.gallery.data

import com.google.gson.JsonObject

/**
 * Local SQLite index record for F.R.I.D.A.Y.'s Smart Gallery Brain.
 * Stores lightweight perceptual hashes, blur scores, EXIF metadata, and OCR/label hints —
 * zero raw image bytes are duplicated.
 */
data class GalleryIndexEntity(
    val mediaId: Long,
    val uri: String,
    val displayName: String,
    val bucketName: String,
    val dateTakenMs: Long,
    val dateAddedSec: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val ocrText: String = "",
    val labels: String = "",
    val dHash: String = "",
    val blurScore: Float = 0f,
    val brightnessScore: Float = 0f,
    val isScreenshot: Boolean = false,
    val hasSensitiveText: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null
) {
    fun toJson(matchReason: String? = null): JsonObject = JsonObject().apply {
        addProperty("media_id", mediaId)
        addProperty("uri", uri)
        addProperty("name", displayName)
        addProperty("bucket", bucketName)
        addProperty("date_taken_ms", dateTakenMs)
        addProperty("size_bytes", sizeBytes)
        addProperty("width", width)
        addProperty("height", height)
        addProperty("is_screenshot", isScreenshot)
        addProperty("has_sensitive_text", hasSensitiveText)
        addProperty("blur_score", blurScore)
        if (labels.isNotBlank()) addProperty("labels", labels)
        if (ocrText.isNotBlank()) addProperty("ocr_snippet", ocrText.take(180))
        matchReason?.let { addProperty("match_reason", it) }
    }
}
