package com.jarvis.assistant.system.storage

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.system.filemanager.FileOperationsEngine

/**
 * Shared models for F.R.I.D.A.Y.'s Autonomous Storage Brain.
 */
enum class CleanupCategory(val displayName: String) {
    LEFTOVER_APKS("Leftover APKs"),
    EXACT_DUPLICATES("Exact Duplicate Files"),
    OLD_DOWNLOADS("Old Downloads (>30d)"),
    WHATSAPP_MEDIA("WhatsApp Media Bloat"),
    DEV_JUNK("Dev & Temp Junk"),
    OVERSIZED_VIDEOS("Oversized Old Videos")
}

data class CategoryUsage(
    val label: String,
    val bytes: Long,
    val fileCount: Int
)

data class StorageSummary(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val categories: List<CategoryUsage>
) {
    val usedPercent: Int
        get() = if (totalBytes > 0L) ((usedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0

    val freePercent: Int
        get() = (100 - usedPercent).coerceIn(0, 100)

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("total_bytes", totalBytes)
        addProperty("free_bytes", freeBytes)
        addProperty("used_bytes", usedBytes)
        addProperty("used_percent", usedPercent)
        addProperty("free_percent", freePercent)
        addProperty("summary_text", "${FileOperationsEngine.formatBytes(usedBytes)} / ${FileOperationsEngine.formatBytes(totalBytes)} used ($usedPercent%)")
        val arr = JsonArray()
        categories.forEach { c ->
            arr.add(JsonObject().apply {
                addProperty("label", c.label)
                addProperty("bytes", c.bytes)
                addProperty("file_count", c.fileCount)
            })
        }
        add("categories", arr)
    }
}

data class CleanupSuggestion(
    val category: CleanupCategory,
    val title: String,
    val filePaths: List<String>,
    val reclaimableBytes: Long,
    val reason: String
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("category", category.name)
        addProperty("title", title)
        addProperty("file_count", filePaths.size)
        addProperty("reclaimable_bytes", reclaimableBytes)
        addProperty("reclaimable_human", FileOperationsEngine.formatBytes(reclaimableBytes))
        addProperty("reason", reason)
    }
}

data class StorageForecast(
    val currentFreeBytes: Long,
    val avgDailyDrainBytes: Long,
    val daysUntilBelow10Pct: Int?,
    val healthLevel: String,
    val message: String
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("current_free_bytes", currentFreeBytes)
        addProperty("avg_daily_drain_bytes", avgDailyDrainBytes)
        daysUntilBelow10Pct?.let { addProperty("days_until_low", it) }
        addProperty("health_level", healthLevel)
        addProperty("message", message)
    }
}

data class CleanupExecutionResult(
    val success: Boolean,
    val message: String,
    val deletedCount: Int = 0,
    val reclaimedBytes: Long = 0L,
    val requiresConfirmation: Boolean = false
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("success", success)
        addProperty("message", message)
        addProperty("deleted_count", deletedCount)
        addProperty("reclaimed_bytes", reclaimedBytes)
        addProperty("requires_confirmation", requiresConfirmation)
    }
}
