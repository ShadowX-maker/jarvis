package com.jarvis.assistant.tools

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.runBlocking
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Read-only Android CalendarContract helper for agenda summaries and reminder conflict checks.
 */
object CalendarHelper {

    data class EventItem(
        val title: String,
        val beginMs: Long,
        val endMs: Long,
        val allDay: Boolean
    )

    fun hasCalendarPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun getUpcomingEvents(context: Context, daysAhead: Int): JsonObject {
        if (!hasCalendarPermission(context)) {
            val granted = runBlocking {
                PermissionProxyActivity.ensurePermissions(
                    context,
                    arrayOf(Manifest.permission.READ_CALENDAR)
                )
            }
            if (!granted) {
                return JsonObject().apply {
                    addProperty("ok", false)
                    addProperty("error", "calendar_permission_denied")
                    addProperty("hint", "Ask the user to grant Calendar permission to read upcoming events.")
                }
            }
        }

        val clampedDays = daysAhead.coerceIn(1, 7)
        val now = System.currentTimeMillis()
        val endWindow = now + clampedDays * 24L * 60L * 60L * 1000L
        val events = queryInstances(context, now, endWindow)
        val fmt = SimpleDateFormat("EEE, MMM d, h:mm a", Locale.US)
        val arr = JsonArray()
        for (ev in events.take(25)) {
            arr.add(
                JsonObject().apply {
                    addProperty("title", ev.title)
                    addProperty("start", fmt.format(Date(ev.beginMs)))
                    addProperty("end", fmt.format(Date(ev.endMs)))
                    addProperty("all_day", ev.allDay)
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("days_ahead", clampedDays)
            addProperty("count", events.size)
            add("events", arr)
            if (events.isEmpty()) {
                addProperty("message", "No calendar events found in the next $clampedDays day(s).")
            }
        }
    }

    /**
     * Checks already-granted calendar events for conflicts within +/- 30 minutes of a reminder.
     * Never prompts for permission unexpectedly.
     */
    fun findConflictsAround(context: Context, targetMs: Long, windowMs: Long = 30 * 60_000L): List<EventItem> {
        if (!hasCalendarPermission(context)) return emptyList()
        return queryInstances(context, targetMs - windowMs, targetMs + windowMs)
            .filterNot { it.allDay }
    }

    /**
     * Silent read-only calendar fetch for ScheduleView UI (never triggers permission dialog).
     */
    fun getEventsSilent(context: Context, daysAhead: Int = 2): List<EventItem> {
        if (!hasCalendarPermission(context)) return emptyList()
        val now = System.currentTimeMillis()
        val end = now + daysAhead.coerceIn(1, 7) * 24L * 60L * 60L * 1000L
        return queryInstances(context, now, end).take(25)
    }

    private fun queryInstances(context: Context, beginMs: Long, endMs: Long): List<EventItem> {
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, beginMs)
        ContentUris.appendId(builder, endMs)
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY
        )
        val results = mutableListOf<EventItem>()
        runCatching {
            context.contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                while (cursor.moveToNext()) {
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx)?.trim().orEmpty() else ""
                    if (title.isEmpty()) continue
                    val start = if (beginIdx >= 0) cursor.getLong(beginIdx) else continue
                    val end = if (endIdx >= 0) cursor.getLong(endIdx) else start
                    val allDay = if (allDayIdx >= 0) cursor.getInt(allDayIdx) == 1 else false
                    results.add(EventItem(title, start, end, allDay))
                }
            }
        }
        return results
    }
}
