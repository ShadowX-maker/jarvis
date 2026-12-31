package com.jarvis.assistant.core.v11

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.google.gson.JsonObject

/**
 * Module #2: Adaptive Resource & Battery Intelligence.
 * Evaluates live battery %, charging state, temperature (°C), and available RAM to
 * dynamically throttle background indexing, Gemini Live, and Vision engines.
 */
object AdaptiveResourceIntelligence {

    data class ResourceSnapshot(
        val batteryPercent: Int,
        val isCharging: Boolean,
        val temperatureCelsius: Float,
        val availableRamMb: Long,
        val isLowMemory: Boolean,
        val recommendedMode: FridayOperatingMode,
        val allowHeavyVision: Boolean,
        val allowBackgroundIndexing: Boolean,
        val preferLocalOnly: Boolean,
        val reason: String
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("battery_percent", batteryPercent)
            addProperty("is_charging", isCharging)
            addProperty("temperature_c", temperatureCelsius)
            addProperty("available_ram_mb", availableRamMb)
            addProperty("is_low_memory", isLowMemory)
            addProperty("recommended_mode", recommendedMode.name)
            addProperty("allow_heavy_vision", allowHeavyVision)
            addProperty("allow_background_indexing", allowBackgroundIndexing)
            addProperty("prefer_local_only", preferLocalOnly)
            addProperty("reason", reason)
        }
    }

    /**
     * Pure JVM decision helper so battery/thermal/RAM policies are directly unit-testable.
     */
    fun evaluatePolicy(
        batteryPercent: Int,
        isCharging: Boolean,
        temperatureCelsius: Float,
        isLowMemory: Boolean,
        availableRamMb: Long
    ): ResourceSnapshot {
        val lowBattery = !isCharging && batteryPercent in 1..15
        val hotDevice = temperatureCelsius >= 42.0f
        val stressed = lowBattery || hotDevice || isLowMemory

        val recommended = when {
            stressed -> FridayOperatingMode.ECO
            isCharging && batteryPercent >= 60 && !hotDevice -> FridayOperatingMode.ADVANCED
            else -> FridayOperatingMode.BALANCED
        }
        val reason = when {
            lowBattery -> "Low battery ($batteryPercent%) — switched to Eco/local-first to preserve power."
            hotDevice -> "Thermal guard (${temperatureCelsius}°C) — throttling heavy Vision & background jobs."
            isLowMemory -> "Low RAM (${availableRamMb} MB free) — keeping lightweight local engines only."
            isCharging -> "Charging ($batteryPercent%) — full adaptive capacity available."
            else -> "Healthy device resources ($batteryPercent%, ${temperatureCelsius}°C)."
        }

        return ResourceSnapshot(
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            temperatureCelsius = temperatureCelsius,
            availableRamMb = availableRamMb,
            isLowMemory = isLowMemory,
            recommendedMode = recommended,
            allowHeavyVision = !stressed,
            allowBackgroundIndexing = isCharging && !hotDevice,
            preferLocalOnly = stressed,
            reason = reason
        )
    }

    fun inspect(context: Context): ResourceSnapshot {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
        val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else 80
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300
        val tempC = tempTenths / 10.0f

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val availMb = memInfo.availMem / (1024L * 1024L)

        return evaluatePolicy(
            batteryPercent = pct,
            isCharging = charging,
            temperatureCelsius = tempC,
            isLowMemory = memInfo.lowMemory,
            availableRamMb = availMb
        )
    }
}
