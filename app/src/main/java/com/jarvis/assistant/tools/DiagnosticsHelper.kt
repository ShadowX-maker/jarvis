package com.jarvis.assistant.tools

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.service.JarvisAccessibilityService
import com.jarvis.assistant.service.JarvisNotificationListener
import java.util.Locale

/**
 * Suit-style one-shot device diagnostics: battery thermals/health, RAM, storage,
 * network transport, permission matrix, and top noisy notification apps.
 */
object DiagnosticsHelper {

    fun runDiagnostics(context: Context): JsonObject {
        val battery = readBattery(context)
        val ram = readMemory(context)
        val storage = readStorage()
        val network = readNetwork(context)
        val perms = readPermissions(context)
        val noisyApps = readNoisyApps()

        val summary = buildString {
            append("Battery ${battery.get("percent")?.asInt ?: -1}% ")
            append("(${battery.get("thermal")?.asString ?: "unknown"}, ${battery.get("temp_c")?.asString ?: "?"}°C), ")
            append("RAM ${ram.get("free_mb")?.asLong ?: 0}MB free, ")
            append("Storage ${storage.get("free_gb")?.asString ?: "?"}GB free (${storage.get("status")?.asString ?: "ok"}), ")
            append("Network ${network.get("type")?.asString ?: "unknown"}.")
        }

        return JsonObject().apply {
            addProperty("ok", true)
            add("battery", battery)
            add("ram", ram)
            add("storage", storage)
            add("network", network)
            add("permissions", perms)
            add("noisy_apps", noisyApps)
            addProperty("summary", summary)
        }
    }

    private fun readBattery(context: Context): JsonObject {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else -1
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val voltageMv = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val health = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "over_voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "cold"
            else -> "unknown"
        }
        return JsonObject().apply {
            addProperty("percent", pct)
            addProperty("charging", charging)
            addProperty("health", health)
            addProperty("temp_c", String.format(Locale.US, "%.1f", tempTenths / 10.0))
            addProperty("thermal", classifyThermal(tempTenths))
            addProperty("voltage_mv", voltageMv)
        }
    }

    private fun readMemory(context: Context): JsonObject {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalMb = info.totalMem / (1024L * 1024L)
        val freeMb = info.availMem / (1024L * 1024L)
        return JsonObject().apply {
            addProperty("total_mb", totalMb)
            addProperty("free_mb", freeMb)
            addProperty("low_memory", info.lowMemory)
        }
    }

    private fun readStorage(): JsonObject {
        val stat = StatFs(Environment.getDataDirectory().path)
        val totalGb = stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val freeGb = stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return JsonObject().apply {
            addProperty("total_gb", String.format(Locale.US, "%.1f", totalGb))
            addProperty("free_gb", String.format(Locale.US, "%.1f", freeGb))
            addProperty("status", classifyStorage(freeGb, totalGb))
        }
    }

    private fun readNetwork(context: Context): JsonObject {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val type = when {
            caps == null -> "offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "connected"
        }
        val metered = cm.isActiveNetworkMetered
        return JsonObject().apply {
            addProperty("type", type)
            addProperty("metered", metered)
        }
    }

    private fun readPermissions(context: Context): JsonObject {
        fun granted(perm: String) = ContextCompat.checkSelfPermission(
            context,
            perm
        ) == PackageManager.PERMISSION_GRANTED

        return JsonObject().apply {
            addProperty("mic", granted(Manifest.permission.RECORD_AUDIO))
            addProperty("camera", granted(Manifest.permission.CAMERA))
            addProperty("contacts", granted(Manifest.permission.READ_CONTACTS))
            addProperty("call_log", granted(Manifest.permission.READ_CALL_LOG))
            addProperty("calendar", granted(Manifest.permission.READ_CALENDAR))
            addProperty("accessibility", JarvisAccessibilityService.isEnabled(context))
            addProperty("notifications", JarvisNotificationListener.isEnabled(context))
            addProperty("usage_stats", FocusCoachHelper.hasUsageStatsPermission(context))
        }
    }

    private fun readNoisyApps(): JsonArray {
        val recent = JarvisNotificationListener.getRecent(50)
        val counts = recent.groupingBy { it.appName.ifBlank { it.packageName } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(5)
        val arr = JsonArray()
        for ((app, count) in counts) {
            arr.add(
                JsonObject().apply {
                    addProperty("app", app)
                    addProperty("recent_alerts", count)
                }
            )
        }
        return arr
    }

    internal fun classifyThermal(tempTenthsC: Int): String {
        return when {
            tempTenthsC <= 0 -> "unknown"
            tempTenthsC >= 430 -> "hot"
            tempTenthsC >= 385 -> "warm"
            tempTenthsC < 100 -> "cold"
            else -> "normal"
        }
    }

    internal fun classifyStorage(freeGb: Double, totalGb: Double): String {
        if (totalGb <= 0.0) return "unknown"
        val freePct = (freeGb / totalGb) * 100.0
        return when {
            freeGb < 2.0 || freePct < 5.0 -> "critical"
            freeGb < 8.0 || freePct < 12.0 -> "low"
            else -> "healthy"
        }
    }
}
