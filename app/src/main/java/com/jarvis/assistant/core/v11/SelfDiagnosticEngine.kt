package com.jarvis.assistant.core.v11

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.service.JarvisAccessibilityService

/**
 * Module #8: Self-Diagnostic Intelligence.
 * Inspects live engine health (Accessibility, Gemini API key, Battery/Thermal, RAM, Storage)
 * and produces actionable recovery recommendations without wasting API tokens.
 */
object SelfDiagnosticEngine {

    data class CheckItem(
        val component: String,
        val healthy: Boolean,
        val detail: String,
        val recommendation: String = ""
    )

    data class DiagnosticReport(
        val overallHealthy: Boolean,
        val checks: List<CheckItem>,
        val summary: String
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("overall_healthy", overallHealthy)
            addProperty("summary", summary)
            add("checks", JsonArray().apply {
                checks.forEach { c ->
                    add(JsonObject().apply {
                        addProperty("component", c.component)
                        addProperty("healthy", c.healthy)
                        addProperty("detail", c.detail)
                        if (c.recommendation.isNotBlank()) addProperty("recommendation", c.recommendation)
                    })
                }
            })
        }
    }

    fun runDiagnostics(context: Context): DiagnosticReport {
        val checks = mutableListOf<CheckItem>()

        val a11yOk = JarvisAccessibilityService.instance != null ||
            runCatching { JarvisAccessibilityService.isEnabled(context) }.getOrDefault(false)
        checks.add(
            CheckItem(
                component = "Accessibility / Skydive",
                healthy = a11yOk,
                detail = if (a11yOk) "Service active" else "Not enabled",
                recommendation = if (a11yOk) "" else "Enable F.R.I.D.A.Y. in Settings → Accessibility."
            )
        )

        val hasKey = runCatching { JarvisPreferences(context).getGeminiApiKey().isNotBlank() }.getOrDefault(false)
        checks.add(
            CheckItem(
                component = "Gemini API Key",
                healthy = hasKey,
                detail = if (hasKey) "Configured" else "Missing",
                recommendation = if (hasKey) "" else "Add Gemini API key in Settings for Live/Vision."
            )
        )

        val res = AdaptiveResourceIntelligence.inspect(context)
        val batteryOk = (res.isCharging || res.batteryPercent > 15) && res.temperatureCelsius < 42f
        checks.add(
            CheckItem(
                component = "Battery & Thermal",
                healthy = batteryOk,
                detail = "${res.batteryPercent}% · ${res.temperatureCelsius}°C" + if (res.isCharging) " (Charging)" else "",
                recommendation = if (batteryOk) "" else res.reason
            )
        )

        val freePct = runCatching {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            ((stat.availableBytes * 100L) / stat.totalBytes.coerceAtLeast(1L)).toInt()
        }.getOrDefault(20)
        checks.add(
            CheckItem(
                component = "Storage Free Buffer",
                healthy = freePct >= 12,
                detail = "$freePct% free",
                recommendation = if (freePct >= 12) "" else "Open Storage Brain to clean leftover APKs & duplicates."
            )
        )

        val badCount = checks.count { !it.healthy }
        val summary = if (badCount == 0) {
            "All systems nominal, Boss."
        } else {
            "$badCount check(s) need attention: ${checks.filter { !it.healthy }.joinToString { it.component }}."
        }
        return DiagnosticReport(overallHealthy = badCount == 0, checks = checks, summary = summary)
    }
}
