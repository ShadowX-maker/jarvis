package com.jarvis.assistant.system.storage

import android.content.Context
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import kotlin.math.roundToInt

/**
 * Tracks daily free-space deltas in `SharedPreferences` and forecasts when free storage
 * will drop below 10%. Zero cloud calls, zero polling.
 */
object PredictiveStorageForecaster {

    private const val PREFS_NAME = "friday_storage_forecast"
    private const val KEY_LAST_FREE = "last_free_bytes"
    private const val KEY_LAST_TS = "last_ts_ms"
    private const val KEY_AVG_DRAIN = "avg_daily_drain_bytes"
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun recordAndForecast(context: Context, totalBytes: Long, currentFreeBytes: Long): StorageForecast {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val prevFree = prefs.getLong(KEY_LAST_FREE, -1L)
        val prevTs = prefs.getLong(KEY_LAST_TS, 0L)
        var avgDrain = prefs.getLong(KEY_AVG_DRAIN, 0L)

        if (prevFree > 0L && prevTs > 0L && (now - prevTs) >= 6L * 60L * 60L * 1000L) {
            val daysElapsed = ((now - prevTs).toDouble() / DAY_MS).coerceAtLeast(0.25)
            val dailyDelta = ((prevFree - currentFreeBytes) / daysElapsed).toLong()
            if (dailyDelta > 0L) {
                avgDrain = if (avgDrain <= 0L) dailyDelta else ((avgDrain * 0.7) + (dailyDelta * 0.3)).toLong()
            }
            prefs.edit()
                .putLong(KEY_LAST_FREE, currentFreeBytes)
                .putLong(KEY_LAST_TS, now)
                .putLong(KEY_AVG_DRAIN, avgDrain)
                .apply()
        } else if (prevFree < 0L) {
            prefs.edit()
                .putLong(KEY_LAST_FREE, currentFreeBytes)
                .putLong(KEY_LAST_TS, now)
                .apply()
        }

        return computeForecast(totalBytes, currentFreeBytes, avgDrain)
    }

    /**
     * Pure JVM forecast computation directly unit-testable.
     */
    fun computeForecast(
        totalBytes: Long,
        currentFreeBytes: Long,
        avgDailyDrainBytes: Long
    ): StorageForecast {
        val lowThresholdBytes = (totalBytes * 0.10).toLong()
        val usedPct = if (totalBytes > 0L) (((totalBytes - currentFreeBytes) * 100.0) / totalBytes).roundToInt() else 0
        val bufferBytes = (currentFreeBytes - lowThresholdBytes).coerceAtLeast(0L)

        val daysLeft = if (avgDailyDrainBytes > 0L && bufferBytes > 0L) {
            (bufferBytes / avgDailyDrainBytes).toInt().coerceAtLeast(1)
        } else if (bufferBytes == 0L && totalBytes > 0L) {
            0
        } else null

        val health = when {
            usedPct >= 90 -> "CRITICAL"
            usedPct >= 82 -> "WARNING"
            else -> "HEALTHY"
        }

        val message = when {
            usedPct >= 90 -> "Storage critical ($usedPct% full). Turant safe cleanup karein."
            daysLeft != null && daysLeft <= 10 ->
                "Current pace par storage ~$daysLeft din mein 10% free se neeche gir sakta hai."
            usedPct >= 82 -> "Storage $usedPct% full hai — safe space free karne ka sahi time hai."
            else -> "Storage healthy hai (${FileOperationsEngine.formatBytes(currentFreeBytes)} free)."
        }

        return StorageForecast(
            currentFreeBytes = currentFreeBytes,
            avgDailyDrainBytes = avgDailyDrainBytes,
            daysUntilBelow10Pct = daysLeft,
            healthLevel = health,
            message = message
        )
    }
}
