package com.jarvis.assistant.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.service.ReminderReceiver
import com.jarvis.assistant.tools.BlockedApps
import java.util.Calendar

/**
 * Local JSON-backed reminder store paired with AlarmManager scheduling.
 * Falls back cleanly to inexact allow-while-idle alarms on API 31+ when exact alarm access is off.
 */
class JarvisReminderStore(context: Context) {

    data class ReminderEntry(
        val id: Int,
        val text: String,
        val triggerAtMs: Long
    )

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    @Synchronized
    fun scheduleReminder(rawText: String, triggerAtMs: Long): Result<Pair<ReminderEntry, Boolean>> {
        val text = rawText.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("Reminder text is required."))
        if (text.length > MAX_TEXT_LENGTH) {
            return Result.failure(IllegalArgumentException("Reminder text is too long (max $MAX_TEXT_LENGTH chars)."))
        }
        if (BlockedApps.isSensitiveTextInput(false, "", text)) {
            return Result.failure(IllegalArgumentException("Refusing to store payment card numbers in reminders."))
        }
        if (triggerAtMs <= System.currentTimeMillis() + 5_000L) {
            return Result.failure(IllegalArgumentException("Reminder time must be in the future."))
        }

        val current = loadReminders().filter { it.triggerAtMs > System.currentTimeMillis() }.toMutableList()
        if (current.size >= MAX_REMINDERS) {
            return Result.failure(IllegalStateException("Too many active reminders (max $MAX_REMINDERS). Cancel one first."))
        }

        val id = prefs.getInt(KEY_NEXT_ID, 1)
        prefs.edit().putInt(KEY_NEXT_ID, id + 1).apply()

        val entry = ReminderEntry(id = id, text = text, triggerAtMs = triggerAtMs)
        current.add(entry)
        current.sortBy { it.triggerAtMs }
        saveReminders(current)

        val exactUsed = scheduleAlarmInternal(entry)
        return Result.success(entry to exactUsed)
    }

    @Synchronized
    fun listUpcoming(): List<ReminderEntry> {
        val now = System.currentTimeMillis()
        val all = loadReminders()
        val upcoming = all.filter { it.triggerAtMs > now }.sortedBy { it.triggerAtMs }
        if (upcoming.size != all.size) {
            saveReminders(upcoming)
        }
        return upcoming
    }

    @Synchronized
    fun cancelReminder(id: Int): Boolean {
        val all = loadReminders()
        val kept = all.filterNot { it.id == id }
        if (kept.size == all.size) return false
        saveReminders(kept)
        cancelAlarmInternal(id)
        return true
    }

    @Synchronized
    fun removeFiredReminder(id: Int) {
        val kept = loadReminders().filterNot { it.id == id }
        saveReminders(kept)
    }

    @Synchronized
    fun rescheduleAllUpcoming() {
        val now = System.currentTimeMillis()
        val upcoming = loadReminders().filter { it.triggerAtMs > now }.sortedBy { it.triggerAtMs }
        saveReminders(upcoming)
        for (entry in upcoming) {
            scheduleAlarmInternal(entry)
        }
    }

    private fun scheduleAlarmInternal(entry: ReminderEntry): Boolean {
        val pending = buildFirePendingIntent(entry)
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        return if (canExact) {
            runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAtMs, pending)
                true
            }.getOrElse {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAtMs, pending)
                false
            }
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.triggerAtMs, pending)
            false
        }
    }

    private fun cancelAlarmInternal(id: Int) {
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FIRE
        }
        val pending = PendingIntent.getBroadcast(
            appContext,
            id,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }

    private fun buildFirePendingIntent(entry: ReminderEntry): PendingIntent {
        val intent = Intent(appContext, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FIRE
            putExtra(ReminderReceiver.EXTRA_ID, entry.id)
            putExtra(ReminderReceiver.EXTRA_TEXT, entry.text)
        }
        return PendingIntent.getBroadcast(
            appContext,
            entry.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun loadReminders(): List<ReminderEntry> {
        val raw = prefs.getString(KEY_REMINDERS, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val obj = el.asJsonObject
                    ReminderEntry(
                        id = obj.get("id").asInt,
                        text = obj.get("text").asString,
                        triggerAtMs = obj.get("triggerAtMs").asLong
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun saveReminders(list: List<ReminderEntry>) {
        val arr = JsonArray()
        for (entry in list) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", entry.id)
                    addProperty("text", entry.text)
                    addProperty("triggerAtMs", entry.triggerAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_REMINDERS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_reminders"
        private const val KEY_REMINDERS = "reminders_json"
        private const val KEY_NEXT_ID = "next_reminder_id"
        private const val MAX_REMINDERS = 50
        private const val MAX_TEXT_LENGTH = 300

        /**
         * Resolves either a relative minute offset or an hour/minute/day offset in local time.
         */
        fun resolveTriggerTimeMs(
            minutesFromNow: Int?,
            hour: Int?,
            minute: Int?,
            daysFromNow: Int?
        ): Long? {
            if (minutesFromNow != null && minutesFromNow > 0) {
                return System.currentTimeMillis() + minutesFromNow * 60_000L
            }
            if (hour != null && hour in 0..23) {
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, (minute ?: 0).coerceIn(0, 59))
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (daysFromNow != null && daysFromNow > 0) {
                        add(Calendar.DAY_OF_YEAR, daysFromNow)
                    } else if (timeInMillis <= System.currentTimeMillis()) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
                return cal.timeInMillis
            }
            return null
        }
    }
}
