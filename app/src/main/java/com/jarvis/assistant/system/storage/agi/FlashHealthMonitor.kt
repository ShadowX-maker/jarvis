package com.jarvis.assistant.system.storage.agi

/**
 * Monitors flash storage wear/slowdown thresholds (`85%` warning, `90%` critical)
 * so F.R.I.D.A.Y. warns Boss proactively before Android starts lagging.
 */
object FlashHealthMonitor {

    enum class Status {
        OPTIMAL,
        WATCH,
        CRITICAL_LAG_RISK
    }

    data class HealthAlert(
        val status: Status,
        val usedPercent: Int,
        val headline: String,
        val recommendation: String
    )

    fun evaluate(totalBytes: Long, freeBytes: Long): HealthAlert {
        val usedPct = if (totalBytes > 0L) {
            (((totalBytes - freeBytes).coerceAtLeast(0L) * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else 0

        return when {
            usedPct >= 90 -> HealthAlert(
                status = Status.CRITICAL_LAG_RISK,
                usedPercent = usedPct,
                headline = "Flash storage $usedPct% full — write slowdown risk!",
                recommendation = "Leftover APKs, exact duplicates, aur purane oversized videos turant review karein."
            )
            usedPct >= 85 -> HealthAlert(
                status = Status.WATCH,
                usedPercent = usedPct,
                headline = "Storage $usedPct% par pahunch chuka hai.",
                recommendation = "Performance smooth rakhne ke liye safe cleanup run karein."
            )
            else -> HealthAlert(
                status = Status.OPTIMAL,
                usedPercent = usedPct,
                headline = "Flash storage healthy ($usedPct% used).",
                recommendation = "Write speed aur free buffer optimal range mein hai."
            )
        }
    }
}
