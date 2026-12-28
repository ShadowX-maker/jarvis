package com.jarvis.assistant.security.agi

import android.content.Context

/**
 * On-device Digital Twin behavioral baseline & anomaly scorer (0 tokens, zero cloud upload).
 * Requires a safe warm-up period (>= 3 days of observations) before marking anomalies as
 * high-confidence to prevent false positives.
 */
class BehavioralBaselineEngine private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class AnomalyResult(
        val anomalyScore: Int, // 0..100
        val isHighConfidence: Boolean,
        val warmedUp: Boolean,
        val reasons: List<String>
    )

    fun recordObservation(bssid: String? = null, hourOfDay: Int? = null, packageName: String? = null) {
        val now = System.currentTimeMillis()
        val firstSeen = prefs.getLong(KEY_FIRST_SEEN_MS, 0L)
        val editor = prefs.edit()
        if (firstSeen == 0L) editor.putLong(KEY_FIRST_SEEN_MS, now)

        if (!bssid.isNullOrBlank()) {
            val trusted = prefs.getStringSet(KEY_TRUSTED_BSSIDS, emptySet()).orEmpty().toMutableSet()
            trusted.add(bssid.lowercase())
            editor.putStringSet(KEY_TRUSTED_BSSIDS, trusted.take(30).toSet())
        }
        if (hourOfDay != null && hourOfDay in 0..23) {
            val key = "hour_$hourOfDay"
            editor.putInt(key, prefs.getInt(key, 0) + 1)
        }
        if (!packageName.isNullOrBlank()) {
            val apps = prefs.getStringSet(KEY_KNOWN_APPS, emptySet()).orEmpty().toMutableSet()
            apps.add(packageName)
            editor.putStringSet(KEY_KNOWN_APPS, apps.take(120).toSet())
        }
        editor.apply()
    }

    fun getDaysObserved(nowMs: Long = System.currentTimeMillis()): Int {
        val first = prefs.getLong(KEY_FIRST_SEEN_MS, 0L)
        if (first == 0L || nowMs <= first) return 0
        return ((nowMs - first) / DAY_MS).toInt()
    }

    fun evaluate(
        bssid: String? = null,
        hourOfDay: Int? = null,
        usbDebugActive: Boolean = false,
        backgroundUploadHigh: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): AnomalyResult {
        val days = getDaysObserved(nowMs)
        val trustedBssids = prefs.getStringSet(KEY_TRUSTED_BSSIDS, emptySet()).orEmpty()
        val hourHits = if (hourOfDay != null && hourOfDay in 0..23) prefs.getInt("hour_$hourOfDay", 0) else 1
        return scoreAnomaly(
            daysObserved = days,
            knownBssid = bssid.isNullOrBlank() || bssid.lowercase() in trustedBssids,
            hourHits = hourHits,
            usbDebugActive = usbDebugActive,
            backgroundUploadHigh = backgroundUploadHigh
        )
    }

    companion object {
        private const val PREFS_NAME = "friday_behavioral_baseline"
        private const val KEY_FIRST_SEEN_MS = "first_seen_ms"
        private const val KEY_TRUSTED_BSSIDS = "trusted_bssids"
        private const val KEY_KNOWN_APPS = "known_apps"
        private const val DAY_MS = 86_400_000L
        const val WARMUP_DAYS = 3

        @Volatile
        private var cachedInstance: BehavioralBaselineEngine? = null

        fun getInstance(context: Context): BehavioralBaselineEngine =
            cachedInstance ?: synchronized(this) {
                cachedInstance ?: BehavioralBaselineEngine(context.applicationContext).also { cachedInstance = it }
            }

        /** Pure-Kotlin anomaly deviation scorer safe for JVM unit tests. */
        fun scoreAnomaly(
            daysObserved: Int,
            knownBssid: Boolean,
            hourHits: Int,
            usbDebugActive: Boolean,
            backgroundUploadHigh: Boolean
        ): AnomalyResult {
            val warmedUp = daysObserved >= WARMUP_DAYS
            var score = 0
            val reasons = mutableListOf<String>()

            if (!knownBssid) {
                score += 28
                reasons.add("Unfamiliar Wi-Fi BSSID")
            }
            if (hourHits == 0 && backgroundUploadHigh) {
                score += 36
                reasons.add("Heavy background upload during normally quiet hour")
            } else if (backgroundUploadHigh) {
                score += 18
                reasons.add("Elevated background upload")
            }
            if (usbDebugActive && !knownBssid) {
                score += 30
                reasons.add("USB debugging active on unfamiliar network")
            } else if (usbDebugActive) {
                score += 15
                reasons.add("USB debugging enabled")
            }

            val finalScore = score.coerceIn(0, 100)
            return AnomalyResult(
                anomalyScore = finalScore,
                isHighConfidence = warmedUp && finalScore >= 50,
                warmedUp = warmedUp,
                reasons = reasons
            )
        }
    }
}
