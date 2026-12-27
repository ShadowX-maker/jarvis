package com.jarvis.assistant.core.agentic.engine

import android.content.Context
import com.jarvis.assistant.core.agentic.models.ProactiveTrigger
import java.util.Calendar
import java.util.UUID

/**
 * Battery-friendly, non-spammy proactive suggestion engine.
 * - Zero continuous background polling (evaluated strictly on lightweight OS/app events).
 * - Enforces quiet hours (23:00 – 07:00) and a max of 3 proactive nudges per day.
 */
object ProactiveSuggestionEngine {

    const val MAX_NUDGES_PER_DAY = 3
    const val QUIET_START_HOUR = 23
    const val QUIET_END_HOUR = 7

    private const val PREFS_NAME = "friday_proactive_gate"

    fun evaluateEvent(
        context: Context,
        upcomingEventMinutes: Int? = null,
        upcomingEventTitle: String? = null,
        batteryPct: Int? = null,
        isCharging: Boolean = false,
        unreadImportantCount: Int = 0
    ): ProactiveTrigger? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val dayKey = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"

        val storedDay = prefs.getString("day_key", "").orEmpty()
        var countToday = if (storedDay == dayKey) prefs.getInt("count", 0) else 0

        if (!canNudge(hour, countToday)) return null

        val trigger = buildSuggestion(upcomingEventMinutes, upcomingEventTitle, batteryPct, isCharging, unreadImportantCount)
            ?: return null

        countToday++
        prefs.edit().putString("day_key", dayKey).putInt("count", countToday).apply()
        return trigger
    }

    /** Pure-Kotlin quiet-hours & anti-spam gate safe for JVM unit tests. */
    fun canNudge(hourOfDay: Int, nudgesSentToday: Int, maxPerDay: Int = MAX_NUDGES_PER_DAY): Boolean {
        if (nudgesSentToday >= maxPerDay) return false
        val inQuietHours = hourOfDay >= QUIET_START_HOUR || hourOfDay < QUIET_END_HOUR
        return !inQuietHours
    }

    /** Pure-Kotlin context nudge builder. */
    fun buildSuggestion(
        upcomingEventMinutes: Int?,
        upcomingEventTitle: String?,
        batteryPct: Int?,
        isCharging: Boolean,
        unreadImportantCount: Int
    ): ProactiveTrigger? {
        val id = "pro_${UUID.randomUUID().toString().take(6)}"
        return when {
            upcomingEventMinutes != null && upcomingEventMinutes in 1..20 -> ProactiveTrigger(
                id = id,
                title = "Upcoming Event",
                message = "Boss, '${upcomingEventTitle ?: "event"}' $upcomingEventMinutes min mein hai. Traffic ya ride fare check karoon?",
                suggestedAction = "prepare_ride"
            )
            batteryPct != null && batteryPct in 1..17 && !isCharging -> ProactiveTrigger(
                id = id,
                title = "Low Battery Warning",
                message = "Battery sirf $batteryPct% bachi hai Boss — bahar nikalne se pehle thoda charge kar lo.",
                suggestedAction = "get_device_status"
            )
            unreadImportantCount >= 3 -> ProactiveTrigger(
                id = id,
                title = "Unread Digest Ready",
                message = "Aapke $unreadImportantCount important unread messages/emails hain. Quick summary sunaun?",
                suggestedAction = "get_daily_digest"
            )
            else -> null
        }
    }
}
