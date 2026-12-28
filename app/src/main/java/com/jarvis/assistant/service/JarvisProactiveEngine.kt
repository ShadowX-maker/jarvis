package com.jarvis.assistant.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.data.JarvisPreferences
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Lightweight, opt-in, quiet-hours-aware proactive trigger engine.
 * Suggests actions via non-intrusive notifications only — never auto-sends or auto-calls.
 */
object JarvisProactiveEngine {

    private const val CHANNEL_ID = "jarvis_proactive_channel"
    private const val PREFS_NAME = "jarvis_proactive_state"
    private const val KEY_LAST_BATTERY_ALERT_MS = "last_battery_alert_ms"
    private const val KEY_LAST_MORNING_DATE = "last_morning_date"
    private const val KEY_LAST_BURST_PREFIX = "last_burst_"

    private const val BATTERY_LOW_THRESHOLD = 15
    private const val BATTERY_COOLDOWN_MS = 60 * 60_000L
    private const val BURST_WINDOW_MS = 2 * 60_000L
    private const val BURST_THRESHOLD = 3
    private const val BURST_COOLDOWN_MS = 15 * 60_000L

    private val recentPerPackage = HashMap<String, ArrayDeque<Long>>()

    fun onBatteryLow(context: Context) {
        val prefs = JarvisPreferences(context)
        if (!prefs.isProactiveLowBatteryEnabled()) return
        if (prefs.isProactiveQuietHoursEnabled() && isQuietHour(currentHour())) return

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        if (charging) return

        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else -1
        if (pct in (BATTERY_LOW_THRESHOLD + 1)..100) return

        val statePrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = statePrefs.getLong(KEY_LAST_BATTERY_ALERT_MS, 0L)
        if (now - last < BATTERY_COOLDOWN_MS) return
        statePrefs.edit().putLong(KEY_LAST_BATTERY_ALERT_MS, now).apply()

        val label = if (pct >= 0) "$pct%" else "low"
        postSuggestion(
            context = context,
            notifId = 5101,
            title = "Battery $label",
            body = "Tap Friday to enable battery saver or switch to night mode."
        )
    }

    fun onUserUnlock(context: Context) {
        val prefs = JarvisPreferences(context)
        if (!prefs.isProactiveMorningEnabled()) return
        val hour = currentHour()
        if (hour !in 6..11) return

        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val statePrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (statePrefs.getString(KEY_LAST_MORNING_DATE, null) == today) return
        statePrefs.edit().putString(KEY_LAST_MORNING_DATE, today).apply()

        val name = prefs.getUserName()
        val greeting = if (name.isNotBlank()) "Good morning, $name" else "Good morning"
        postSuggestion(
            context = context,
            notifId = 5102,
            title = greeting,
            body = "Tap to open Friday for your morning briefing."
        )
    }

    fun onAllowedNotificationPosted(context: Context, packageName: String, appName: String, postedAtMs: Long) {
        val prefs = JarvisPreferences(context)
        if (!prefs.isProactiveUrgentBurstEnabled()) return
        if (prefs.isProactiveQuietHoursEnabled() && isQuietHour(currentHour())) return

        val shouldAlert = synchronized(recentPerPackage) {
            val dq = recentPerPackage.getOrPut(packageName) { ArrayDeque() }
            dq.addLast(postedAtMs)
            shouldFireBurst(dq, postedAtMs, BURST_WINDOW_MS, BURST_THRESHOLD)
        }
        if (!shouldAlert) return

        val statePrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = KEY_LAST_BURST_PREFIX + packageName
        val now = System.currentTimeMillis()
        val last = statePrefs.getLong(key, 0L)
        if (now - last < BURST_COOLDOWN_MS) return
        statePrefs.edit().putLong(key, now).apply()

        postSuggestion(
            context = context,
            notifId = 5200 + (packageName.hashCode() and 0xFF),
            title = "Busy on $appName",
            body = "$BURST_THRESHOLD+ recent notifications. Tap to ask Friday for a quick summary."
        )
    }

    /** Evaluates an upcoming calendar event through the unified ProactiveSuggestionEngine anti-spam gate. */
    fun onUpcomingEvent(context: Context, eventTitle: String, minutesAway: Int) {
        val trigger = com.jarvis.assistant.core.agentic.engine.ProactiveSuggestionEngine.evaluateEvent(
            context = context,
            upcomingEventMinutes = minutesAway,
            upcomingEventTitle = eventTitle
        ) ?: return
        postSuggestion(
            context = context,
            notifId = 5105,
            title = trigger.title,
            body = trigger.message
        )
    }

    /** Posts an immediate calm security notification (e.g., Digital Arrest scam alert or critical containment). */
    fun postSecurityAlert(context: Context, notifId: Int, title: String, body: String) {
        postSuggestion(context, notifId, title, body)
    }

    private fun postSuggestion(context: Context, notifId: Int, title: String, body: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(nm)

        val openApp = PendingIntent.getActivity(
            context,
            notifId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching { nm.notify(notifId, notification) }
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Friday Proactive Suggestions",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Optional low-battery, morning briefing, and busy-chat suggestions"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun currentHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

    /**
     * Quiet hours run from 22:00 (10 PM) to 06:59 (before 7 AM).
     */
    internal fun isQuietHour(hourOfDay: Int): Boolean {
        return hourOfDay >= 22 || hourOfDay < 7
    }

    internal fun shouldFireBurst(
        timestamps: ArrayDeque<Long>,
        nowMs: Long,
        windowMs: Long,
        threshold: Int
    ): Boolean {
        while (timestamps.isNotEmpty() && nowMs - timestamps.first() > windowMs) {
            timestamps.removeFirst()
        }
        return timestamps.size >= threshold
    }
}
