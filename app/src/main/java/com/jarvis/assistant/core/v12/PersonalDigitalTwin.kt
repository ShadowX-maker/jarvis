package com.jarvis.assistant.core.v12

import android.content.Context

/**
 * #8 Personal Digital Twin (100% local, editable, zero cloud upload).
 * Captures Boss's preferred language, tone, work/focus hours, and privacy posture.
 */
object PersonalDigitalTwin {

    private const val PREFS_NAME = "friday_digital_twin"

    data class TwinProfile(
        val preferredLanguage: String = "Hinglish",
        val conciseReplies: Boolean = true,
        val peakWorkStartHour: Int = 18,
        val peakWorkEndHour: Int = 23,
        val privacyStrictMode: Boolean = true
    )

    fun load(context: Context): TwinProfile {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return TwinProfile(
            preferredLanguage = p.getString("lang", "Hinglish") ?: "Hinglish",
            conciseReplies = p.getBoolean("concise", true),
            peakWorkStartHour = p.getInt("peak_start", 18),
            peakWorkEndHour = p.getInt("peak_end", 23),
            privacyStrictMode = p.getBoolean("privacy_strict", true)
        )
    }

    fun save(context: Context, profile: TwinProfile) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("lang", profile.preferredLanguage)
            .putBoolean("concise", profile.conciseReplies)
            .putInt("peak_start", profile.peakWorkStartHour.coerceIn(0, 23))
            .putInt("peak_end", profile.peakWorkEndHour.coerceIn(0, 23))
            .putBoolean("privacy_strict", profile.privacyStrictMode)
            .apply()
    }

    fun isInPeakWorkWindow(profile: TwinProfile, hourOfDay24: Int): Boolean =
        if (profile.peakWorkStartHour <= profile.peakWorkEndHour) {
            hourOfDay24 in profile.peakWorkStartHour..profile.peakWorkEndHour
        } else {
            hourOfDay24 >= profile.peakWorkStartHour || hourOfDay24 <= profile.peakWorkEndHour
        }
}
