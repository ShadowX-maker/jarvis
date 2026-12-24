package com.jarvis.assistant.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.service.SkillScheduleReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import java.util.Locale

/**
 * Local JSON-backed store for recurring schedules attached to saved custom skills.
 * Uses AlarmManager to fire a safe notification prompt with a Run Now button.
 */
class JarvisSkillScheduleStore(context: Context) {

    data class SkillSchedule(
        val id: Int,
        val skillName: String,
        val hour: Int,
        val minute: Int,
        val daysMask: Int // bit 0=Sun .. bit 6=Sat (Calendar.DAY_OF_WEEK - 1)
    )

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private val _schedulesFlow = MutableStateFlow(loadSchedules())
    val schedulesFlow: StateFlow<List<SkillSchedule>> = _schedulesFlow.asStateFlow()

    @Synchronized
    fun getSchedules(): List<SkillSchedule> = _schedulesFlow.value

    @Synchronized
    fun scheduleSkill(
        skillName: String,
        hour: Int,
        minute: Int,
        rawDays: String?
    ): Result<SkillSchedule> {
        val cleanName = skillName.trim()
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Skill name is required."))
        if (hour !in 0..23 || minute !in 0..59) {
            return Result.failure(IllegalArgumentException("Hour must be 0..23 and minute 0..59."))
        }
        val mask = parseDaysMask(rawDays)
        if (mask == 0) {
            return Result.failure(IllegalArgumentException("Specify valid days (daily, weekdays, weekends, or mon,wed,fri)."))
        }

        val current = _schedulesFlow.value.toMutableList()
        if (current.size >= MAX_SCHEDULES) {
            return Result.failure(IllegalStateException("Maximum $MAX_SCHEDULES skill schedules reached. Cancel one first."))
        }

        val id = prefs.getInt(KEY_NEXT_ID, 1)
        prefs.edit().putInt(KEY_NEXT_ID, id + 1).apply()

        val entry = SkillSchedule(
            id = id,
            skillName = cleanName,
            hour = hour,
            minute = minute,
            daysMask = mask
        )
        current.add(entry)
        persist(current)
        scheduleNextAlarm(entry)
        return Result.success(entry)
    }

    @Synchronized
    fun cancelSchedule(id: Int): Boolean {
        val current = _schedulesFlow.value
        val kept = current.filterNot { it.id == id }
        if (kept.size == current.size) return false
        persist(kept)
        cancelAlarm(id)
        return true
    }

    @Synchronized
    fun findById(id: Int): SkillSchedule? = _schedulesFlow.value.firstOrNull { it.id == id }

    @Synchronized
    fun rescheduleAll() {
        for (entry in _schedulesFlow.value) {
            scheduleNextAlarm(entry)
        }
    }

    fun scheduleNextAlarm(entry: SkillSchedule) {
        val triggerMs = computeNextTriggerMs(entry.hour, entry.minute, entry.daysMask, System.currentTimeMillis())
            ?: return
        val pending = buildFirePendingIntent(entry)
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pending)
            }
        }
    }

    private fun cancelAlarm(id: Int) {
        val intent = Intent(appContext, SkillScheduleReceiver::class.java).apply {
            action = SkillScheduleReceiver.ACTION_FIRE
        }
        val pending = PendingIntent.getBroadcast(
            appContext,
            REQ_BASE + id,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }

    private fun buildFirePendingIntent(entry: SkillSchedule): PendingIntent {
        val intent = Intent(appContext, SkillScheduleReceiver::class.java).apply {
            action = SkillScheduleReceiver.ACTION_FIRE
            putExtra(SkillScheduleReceiver.EXTRA_SCHEDULE_ID, entry.id)
            putExtra(SkillScheduleReceiver.EXTRA_SKILL_NAME, entry.skillName)
        }
        return PendingIntent.getBroadcast(
            appContext,
            REQ_BASE + entry.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun persist(list: List<SkillSchedule>) {
        val arr = JsonArray()
        for (item in list) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", item.id)
                    addProperty("skillName", item.skillName)
                    addProperty("hour", item.hour)
                    addProperty("minute", item.minute)
                    addProperty("daysMask", item.daysMask)
                }
            )
        }
        prefs.edit().putString(KEY_SCHEDULES, arr.toString()).apply()
        _schedulesFlow.value = list
    }

    private fun loadSchedules(): List<SkillSchedule> {
        val raw = prefs.getString(KEY_SCHEDULES, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val obj = el.asJsonObject
                    SkillSchedule(
                        id = obj.get("id").asInt,
                        skillName = obj.get("skillName").asString,
                        hour = obj.get("hour").asInt,
                        minute = obj.get("minute").asInt,
                        daysMask = obj.get("daysMask").asInt
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "jarvis_skill_schedules"
        private const val KEY_SCHEDULES = "schedules_json"
        private const val KEY_NEXT_ID = "next_schedule_id"
        private const val MAX_SCHEDULES = 20
        private const val REQ_BASE = 8000

        const val MASK_DAILY = 0b1111111
        const val MASK_WEEKDAYS = 0b0111110 // Mon..Fri
        const val MASK_WEEKENDS = 0b1000001 // Sun, Sat

        internal fun parseDaysMask(rawDays: String?): Int {
            val clean = rawDays?.trim()?.lowercase(Locale.US).orEmpty()
            if (clean.isEmpty() || clean == "daily" || clean == "everyday" || clean == "all") {
                return MASK_DAILY
            }
            if (clean == "weekdays" || clean == "weekday") return MASK_WEEKDAYS
            if (clean == "weekends" || clean == "weekend") return MASK_WEEKENDS

            var mask = 0
            clean.split(',', ' ', '/').forEach { token ->
                when (token.trim().take(3)) {
                    "sun" -> mask = mask or (1 shl 0)
                    "mon" -> mask = mask or (1 shl 1)
                    "tue" -> mask = mask or (1 shl 2)
                    "wed" -> mask = mask or (1 shl 3)
                    "thu" -> mask = mask or (1 shl 4)
                    "fri" -> mask = mask or (1 shl 5)
                    "sat" -> mask = mask or (1 shl 6)
                }
            }
            return mask
        }

        internal fun formatDaysMask(mask: Int): String = when (mask) {
            MASK_DAILY -> "Daily"
            MASK_WEEKDAYS -> "Mon–Fri"
            MASK_WEEKENDS -> "Sat–Sun"
            else -> {
                val names = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
                names.indices.filter { (mask and (1 shl it)) != 0 }.joinToString(", ") { names[it] }
            }
        }

        internal fun computeNextTriggerMs(
            hour: Int,
            minute: Int,
            daysMask: Int,
            nowMs: Long
        ): Long? {
            if (daysMask == 0) return null
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            for (offset in 0..7) {
                val bit = cal.get(Calendar.DAY_OF_WEEK) - 1 // 0=Sun..6=Sat
                val matchesDay = (daysMask and (1 shl bit)) != 0
                if (matchesDay && cal.timeInMillis > nowMs + 10_000L) {
                    return cal.timeInMillis
                }
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
            return null
        }
    }
}
