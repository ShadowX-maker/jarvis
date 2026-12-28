package com.jarvis.assistant.security.sovereign

import android.content.Context
import android.os.Build
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.security.agi.BehavioralBaselineEngine
import com.jarvis.assistant.security.domain.scanners.PermissionAuditor
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Pre-attack exposure forecasting (0 tokens, offline, zero root).
 * Combines OS security patch age, risky app permission counts, and behavioral baseline
 * signals to rank likely attack vectors BEFORE an incident occurs.
 */
object PredictiveDefenseEngine {

    data class PredictedRisk(
        val id: String,
        val probabilityPct: Int, // 0..99
        val title: String,
        val vector: String,
        val preventiveStep: String
    )

    /** Pure-Kotlin exposure forecaster safe for JVM unit tests. */
    fun forecast(
        patchAgeDays: Int,
        highRiskPermissionApps: Int,
        unfamiliarWifiRecent: Boolean,
        daysObserved: Int
    ): List<PredictedRisk> {
        val risks = mutableListOf<PredictedRisk>()

        if (patchAgeDays >= 60 && highRiskPermissionApps >= 1) {
            risks.add(
                PredictedRisk(
                    id = "pred_overlay_patch",
                    probabilityPct = (55 + minOf(patchAgeDays / 6, 25) + minOf(highRiskPermissionApps * 5, 15)).coerceAtMost(95),
                    title = "Fake-Update / Overlay Hijacking Risk",
                    vector = "OS patch is $patchAgeDays days old with $highRiskPermissionApps high-risk app(s).",
                    preventiveStep = "Check Android System Update and review Accessibility/Overlay permissions."
                )
            )
        } else if (patchAgeDays >= 60) {
            risks.add(
                PredictedRisk(
                    id = "pred_os_patch",
                    probabilityPct = 48,
                    title = "Aging OS Security Patch Exposure",
                    vector = "Security patch level is $patchAgeDays days old.",
                    preventiveStep = "Install the latest Android security update when on Wi-Fi."
                )
            )
        }

        if (highRiskPermissionApps >= 2) {
            risks.add(
                PredictedRisk(
                    id = "pred_perm_combo",
                    probabilityPct = (42 + highRiskPermissionApps * 8).coerceAtMost(88),
                    title = "Background Spyware / Permission Creep",
                    vector = "$highRiskPermissionApps apps hold sensitive permission combinations.",
                    preventiveStep = "Run Permission Audit and revoke unused Accessibility/SMS/Mic access."
                )
            )
        }

        if (unfamiliarWifiRecent) {
            risks.add(
                PredictedRisk(
                    id = "pred_wifi_mitm",
                    probabilityPct = 52,
                    title = "Public Wi-Fi / Evil-Twin Interception",
                    vector = "Recent activity on an unfamiliar Wi-Fi BSSID.",
                    preventiveStep = "Prefer mobile data or trusted BSSIDs for sensitive logins."
                )
            )
        }

        if (risks.isEmpty()) {
            risks.add(
                PredictedRisk(
                    id = "pred_low_baseline",
                    probabilityPct = 12,
                    title = "Low Exposure Posture",
                    vector = "Baseline healthy ($daysObserved day(s) observed).",
                    preventiveStep = "Keep Play Protect ON and avoid sideloaded .pdf.apk files."
                )
            )
        }

        return risks.sortedByDescending { it.probabilityPct }
    }

    fun computePatchAgeDays(nowMs: Long = System.currentTimeMillis()): Int {
        val patchStr = Build.VERSION.SECURITY_PATCH
        return runCatching {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val parsed = sdf.parse(patchStr)?.time ?: return 0
            ((nowMs - parsed) / 86_400_000L).toInt().coerceAtLeast(0)
        }.getOrDefault(0)
    }

    fun evaluateDevice(context: Context): List<PredictedRisk> {
        val patchDays = computePatchAgeDays()
        val audited = runCatching { PermissionAuditor.auditInstalledApps(context) }.getOrDefault(emptyList())
        val highRiskApps = audited.count { it.riskScore >= 60 }
        val baseline = runCatching { BehavioralBaselineEngine.getInstance(context) }.getOrNull()
        val days = baseline?.getDaysObserved() ?: 0
        val anomaly = baseline?.evaluate()
        return forecast(
            patchAgeDays = patchDays,
            highRiskPermissionApps = highRiskApps,
            unfamiliarWifiRecent = (anomaly?.anomalyScore ?: 0) >= 28,
            daysObserved = days
        )
    }

    fun toJson(context: Context): JsonObject {
        val list = evaluateDevice(context)
        val arr = JsonArray()
        list.forEach { r ->
            arr.add(JsonObject().apply {
                addProperty("id", r.id)
                addProperty("probability_pct", r.probabilityPct)
                addProperty("title", r.title)
                addProperty("vector", r.vector)
                addProperty("preventive_step", r.preventiveStep)
            })
        }
        val top = list.first()
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", list.size)
            add("risks", arr)
            addProperty("message", "Top predicted risk (${top.probabilityPct}%): ${top.title}. ${top.preventiveStep}")
        }
    }
}
