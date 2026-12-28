package com.jarvis.assistant.security.agi

import android.content.Context
import com.google.gson.JsonObject
import com.jarvis.assistant.security.data.local.SecurityDatabase
import java.util.Locale

/**
 * Conversational DFIR investigator over local security logs, correlated incidents,
 * trust posture, and behavioral baseline (0 tokens, offline, 2–3 line human answers).
 */
object ForensicQaCopilot {

    fun answer(context: Context, question: String): JsonObject {
        val trust = AdaptiveTrustEngine.state.value
        val logs = runCatching {
            SecurityDatabase.getInstance(context).dao.getRecentLogs(days = 7).take(40)
        }.getOrDefault(emptyList())

        val signals = logs.map {
            ThreatCorrelationAgent.SignalEvent(
                id = it.id.toString(),
                type = it.category,
                detail = "${it.title} ${it.details}",
                severity = it.severity,
                timestampMs = it.timestamp
            )
        }
        val incidents = ThreatCorrelationAgent.correlate(signals)
        val highCount = logs.count { it.severity.equals("HIGH", true) || it.severity.equals("CRITICAL", true) }
        val topCategory = logs.groupBy { it.category }.maxByOrNull { it.value.size }?.key ?: "None"
        val baselineDays = runCatching { BehavioralBaselineEngine.getInstance(context).getDaysObserved() }.getOrDefault(0)

        val summary = buildAnswer(
            question = question,
            trustScore = trust.score,
            postureLabel = trust.posture.label,
            highSeverityCount = highCount,
            totalLogs = logs.size,
            topCategory = topCategory,
            incidents = incidents,
            baselineDays = baselineDays
        )
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("trust_score", trust.score)
            addProperty("posture", trust.posture.label)
            addProperty("incidents_found", incidents.size)
            addProperty("high_severity_events", highCount)
            addProperty("message", summary)
        }
    }

    /** Pure-Kotlin investigator formatter safe for JVM unit tests. */
    fun buildAnswer(
        question: String,
        trustScore: Int,
        postureLabel: String,
        highSeverityCount: Int,
        totalLogs: Int,
        topCategory: String,
        incidents: List<ThreatCorrelationAgent.CorrelatedIncident>,
        baselineDays: Int
    ): String {
        val q = question.lowercase(Locale.US)
        return when {
            incidents.isNotEmpty() -> {
                val top = incidents.first()
                "Boss, ${incidents.size} correlated alert mila: ${top.title} (${top.severity}). ${top.explanation} Trust abhi $trustScore/100 ($postureLabel) hai."
            }
            q.contains("risk") || q.contains("khatra") || q.contains("biggest") -> {
                if (highSeverityCount > 0) {
                    "Abhi sabse bada focus '$topCategory' hai ($highSeverityCount high-severity events). Trust score $trustScore/100 ($postureLabel)."
                } else {
                    "Koi critical active risk nahi mila Boss. Total $totalLogs recent logs clean hain; trust score $trustScore/100 ($postureLabel)."
                }
            }
            q.contains("night") || q.contains("raat") || q.contains("sone") || q.contains("suspicious") -> {
                if (highSeverityCount > 0) {
                    "Recent window mein $highSeverityCount high-severity events mile (mostly $topCategory). Security Center mein timeline check kar lo."
                } else {
                    "Koi suspicious activity nahi dikhi Boss ($totalLogs logs checked). Digital Twin baseline: $baselineDays day(s) observed."
                }
            }
            else -> {
                "Security summary: Trust $trustScore/100 ($postureLabel), $highSeverityCount high-severity alerts out of $totalLogs logs, top category '$topCategory'."
            }
        }
    }
}
