package com.jarvis.assistant.tools

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.runBlocking
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Opt-in read-only Android CallLog intelligence helper for missed-call briefings,
 * repeated caller detection, and pre-call context.
 */
object CallLogHelper {

    data class CallEntry(
        val name: String,
        val number: String,
        val type: String,
        val timestampMs: Long,
        val durationSec: Long
    )

    fun hasCallLogPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun getCallLogSummary(context: Context, limit: Int, filter: String): JsonObject {
        if (!hasCallLogPermission(context)) {
            val granted = runBlocking {
                PermissionProxyActivity.ensurePermissions(
                    context,
                    arrayOf(Manifest.permission.READ_CALL_LOG)
                )
            }
            if (!granted) {
                return JsonObject().apply {
                    addProperty("ok", false)
                    addProperty("error", "call_log_permission_denied")
                    addProperty("hint", "Ask the user to grant Call Log permission to check missed/recent calls.")
                }
            }
        }

        val normFilter = filter.trim().lowercase(Locale.US)
        val clamped = limit.coerceIn(1, 30)
        val all = queryRecent(context, 40)
        val filtered = when (normFilter) {
            "missed" -> all.filter { it.type == "missed" }
            "incoming" -> all.filter { it.type == "incoming" }
            "outgoing" -> all.filter { it.type == "outgoing" }
            else -> all
        }.take(clamped)

        val fmt = SimpleDateFormat("EEE h:mm a", Locale.US)
        val arr = JsonArray()
        for (c in filtered) {
            arr.add(
                JsonObject().apply {
                    addProperty("caller", c.name.ifBlank { c.number })
                    addProperty("type", c.type)
                    addProperty("when", fmt.format(Date(c.timestampMs)))
                    if (c.durationSec > 0L) addProperty("duration_sec", c.durationSec)
                }
            )
        }

        // Group repeated missed calls today for proactive callback nudge.
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val missedCounts = all
            .filter { it.type == "missed" && it.timestampMs >= startOfDay }
            .groupingBy { it.name.ifBlank { it.number } }
            .eachCount()
        val repeated = JsonArray()
        for ((caller, count) in missedCounts) {
            if (count >= 2) {
                repeated.add("$caller ($count missed)")
            }
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", filtered.size)
            add("calls", arr)
            if (repeated.size() > 0) {
                add("repeated_missed_today", repeated)
            }
        }
    }

    /**
     * Silent check (never prompts for permission) for Morning Briefing / Daily Digest / Pre-Call context.
     */
    fun countMissedToday(context: Context): Int {
        if (!hasCallLogPermission(context)) return -1
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return queryRecent(context, 40).count { it.type == "missed" && it.timestampMs >= startOfDay }
    }

    fun countRecentMissedForCaller(context: Context, name: String, number: String): Int {
        if (!hasCallLogPermission(context)) return 0
        val tail = number.filter(Char::isDigit).takeLast(10)
        val normName = name.trim().lowercase(Locale.US)
        val since = System.currentTimeMillis() - 48L * 60L * 60L * 1000L
        return queryRecent(context, 40).count { entry ->
            entry.type == "missed" &&
                entry.timestampMs >= since &&
                ((tail.length >= 7 && entry.number.filter(Char::isDigit).takeLast(10) == tail) ||
                    (normName.isNotEmpty() && entry.name.lowercase(Locale.US).contains(normName)))
        }
    }

    private fun queryRecent(context: Context, maxRows: Int): List<CallEntry> {
        val list = mutableListOf<CallEntry>()
        val projection = arrayOf(
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.NUMBER,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION
        )
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                while (c.moveToNext() && list.size < maxRows) {
                    val name = c.getString(0)?.trim().orEmpty()
                    val num = c.getString(1)?.trim().orEmpty()
                    val type = when (c.getInt(2)) {
                        CallLog.Calls.INCOMING_TYPE -> "incoming"
                        CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                        CallLog.Calls.MISSED_TYPE -> "missed"
                        CallLog.Calls.REJECTED_TYPE -> "rejected"
                        else -> "other"
                    }
                    val date = c.getLong(3)
                    val dur = c.getLong(4)
                    if (num.isNotEmpty() || name.isNotEmpty()) {
                        list.add(CallEntry(name, num, type, date, dur))
                    }
                }
            }
        }
        return list
    }
}
