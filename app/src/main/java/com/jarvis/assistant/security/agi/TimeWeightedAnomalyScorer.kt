package com.jarvis.assistant.security.agi

/**
 * Time- & category-weighted anomaly scorer.
 * Distinguishes late-night screen-off upload/camera spikes from normal daytime activity
 * to sharply reduce false positives.
 */
object TimeWeightedAnomalyScorer {

    enum class SignalCategory(val baseWeight: Float) {
        NETWORK_UPLOAD(1.0f),
        CAMERA_OR_MIC(1.6f),
        USB_OR_ADB(1.5f),
        APK_INSTALL(1.3f),
        GENERIC(0.8f)
    }

    /**
     * Compute weighted anomaly score (`0..100`).
     */
    fun score(
        rawDeviation: Float,
        hourOfDay24: Int,
        screenOff: Boolean,
        category: SignalCategory
    ): Int {
        val isNight = hourOfDay24 in 0..5 || hourOfDay24 == 23
        val timeMultiplier = if (isNight) 1.55f else 1.0f
        val screenMultiplier = if (screenOff) 1.35f else 1.0f
        val weighted = rawDeviation.coerceAtLeast(0f) * category.baseWeight * timeMultiplier * screenMultiplier
        return weighted.toInt().coerceIn(0, 100)
    }
}
