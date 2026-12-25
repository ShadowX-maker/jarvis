package com.jarvis.assistant.tools

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisPreferences
import java.util.Locale

/**
 * Opt-in Focus & Distraction Coach ("Tokna" Engine).
 * Uses UsageStatsManager when granted to gently flag distracting apps during a focus session.
 */
object FocusCoachHelper {

    val DEFAULT_DISTRACTION_KEYWORDS = setOf(
        "instagram",
        "youtube",
        "reddit",
        "twitter",
        "zhiliaoapp", // TikTok
        "musically",
        "facebook",
        "snapchat",
        "pubg",
        "bgmi",
        "freefire",
        "netflix"
    )

    private const val DISTRACTION_THRESHOLD_MIN = 10L

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageStatsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun startFocus(prefs: JarvisPreferences, minutes: Int, label: String): JsonObject {
        val clamped = minutes.coerceIn(5, 240)
        val cleanLabel = label.trim().ifBlank { "Deep Focus" }.take(50)
        val endMs = System.currentTimeMillis() + clamped * 60_000L
        prefs.setFocusSession(active = true, label = cleanLabel, endMs = endMs)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("label", cleanLabel)
            addProperty("minutes", clamped)
            addProperty("message", "Focus mode '$cleanLabel' started for $clamped minutes.")
        }
    }

    fun stopFocus(prefs: JarvisPreferences): JsonObject {
        prefs.setFocusSession(active = false, label = "", endMs = 0L)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("message", "Focus mode stopped.")
        }
    }

    fun checkFocusStatus(context: Context, prefs: JarvisPreferences): JsonObject {
        val now = System.currentTimeMillis()
        val endMs = prefs.getFocusEndMs()
        val active = prefs.isFocusActive() && endMs > now
        if (!active && prefs.isFocusActive()) {
            prefs.setFocusSession(active = false, label = "", endMs = 0L)
        }
        val remainingMin = if (active) ((endMs - now) / 60_000L).coerceAtLeast(1L) else 0L
        val usageGranted = hasUsageStatsPermission(context)

        val flaggedArr = JsonArray()
        if (usageGranted) {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val since = now - 60 * 60_000L
            val stats = runCatching {
                usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, since, now)
            }.getOrDefault(emptyList())
            val appMinutes = HashMap<String, Long>()
            for (s in stats) {
                val mins = s.totalTimeInForeground / 60_000L
                if (mins > 0L) {
                    appMinutes[s.packageName] = (appMinutes[s.packageName] ?: 0L) + mins
                }
            }
            for ((pkg, mins) in evaluateDistractions(appMinutes, DISTRACTION_THRESHOLD_MIN)) {
                flaggedArr.add(
                    JsonObject().apply {
                        addProperty("package", pkg)
                        addProperty("minutes", mins)
                    }
                )
            }
        }

        val coachNudge = when {
            active && flaggedArr.size() > 0 ->
                "Focus mode '${prefs.getFocusLabel()}' is active ($remainingMin min left) and distracting app usage crossed ${DISTRACTION_THRESHOLD_MIN} min — gently nudge the user back on track."
            active ->
                "Focus mode '${prefs.getFocusLabel()}' is running smoothly with $remainingMin min left."
            !usageGranted ->
                "Usage Access is off — grant it in Privacy Shield to enable distraction coaching."
            else ->
                "No active focus session."
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("focus_active", active)
            if (active) {
                addProperty("label", prefs.getFocusLabel())
                addProperty("remaining_minutes", remainingMin)
            }
            addProperty("usage_access_granted", usageGranted)
            add("distraction_alerts", flaggedArr)
            addProperty("hint", coachNudge)
        }
    }

    internal fun evaluateDistractions(
        appMinutes: Map<String, Long>,
        thresholdMinutes: Long,
        keywords: Set<String> = DEFAULT_DISTRACTION_KEYWORDS
    ): List<Pair<String, Long>> {
        return appMinutes.entries
            .filter { (pkg, mins) ->
                val lower = pkg.lowercase(Locale.US)
                mins >= thresholdMinutes && keywords.any { lower.contains(it) }
            }
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }
}
