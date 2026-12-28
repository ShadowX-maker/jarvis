package com.jarvis.assistant.security.sovereign

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.security.data.local.SecurityDatabase
import java.util.Locale

/**
 * Hypothesis-driven local threat hunting over security event timelines (0 tokens, offline).
 * Evaluates 3 structured hunting hypotheses (H1, H2, H3) and emits concise findings.
 */
object AutonomousHunterAgent {

    enum class HuntStatus { DISMISSED, SUSPICIOUS, CONFIRMED }

    data class HuntFinding(
        val hypothesisId: String,
        val question: String,
        val status: HuntStatus,
        val evidenceSummary: String,
        val linkedEventIds: List<String> = emptyList()
    )

    data class HuntEvent(
        val id: String,
        val category: String,
        val detail: String,
        val timestampMs: Long
    )

    /** Pure-Kotlin hypothesis evaluator safe for JVM unit tests. */
    fun evaluateHypotheses(events: List<HuntEvent>): List<HuntFinding> {
        val findings = mutableListOf<HuntFinding>()

        // H1: Upload/network spike within 3 minutes of SMS/notification arrival
        val smsEvents = events.filter { containsAny(it, "sms", "notification", "phishing", "whatsapp") }
        val spikeEvents = events.filter { containsAny(it, "upload", "exfil", "traffic_spike", "background_upload") }
        val h1Links = mutableListOf<String>()
        for (s in smsEvents) {
            val match = spikeEvents.firstOrNull { kotlin.math.abs(it.timestampMs - s.timestampMs) <= 3 * 60_000L }
            if (match != null) {
                h1Links.add(s.id)
                h1Links.add(match.id)
            }
        }
        findings.add(
            HuntFinding(
                hypothesisId = "H1",
                question = "Upload spike within 3 min of SMS/notification?",
                status = when {
                    h1Links.size >= 4 -> HuntStatus.CONFIRMED
                    h1Links.isNotEmpty() -> HuntStatus.SUSPICIOUS
                    else -> HuntStatus.DISMISSED
                },
                evidenceSummary = if (h1Links.isNotEmpty()) {
                    "Matched SMS/notification and background upload activity within 3 min."
                } else {
                    "No correlated SMS-to-upload spikes found."
                },
                linkedEventIds = h1Links.distinct()
            )
        )

        // H2: Camera/mic activation during screen-off outside FRIDAY
        val camMicHits = events.filter { containsAny(it, "camera", "microphone", "silent_mic", "screen_off") }
            .filter { !containsAny(it, "friday", "sentry", "ghost") }
        findings.add(
            HuntFinding(
                hypothesisId = "H2",
                question = "Unauthorized screen-off camera/mic activation?",
                status = if (camMicHits.size >= 2) HuntStatus.SUSPICIOUS else HuntStatus.DISMISSED,
                evidenceSummary = if (camMicHits.size >= 2) {
                    "Found ${camMicHits.size} unexplained camera/mic events."
                } else {
                    "No unauthorized camera/mic activity detected."
                },
                linkedEventIds = camMicHits.map { it.id }.take(6)
            )
        )

        // H3: New/sideloaded APK coinciding with DNS or BSSID anomaly
        val apkHits = events.filter { containsAny(it, "apk", "sideload", "double_ext") }
        val netHits = events.filter { containsAny(it, "dns", "bssid", "evil_twin", "wifi") }
        val h3Links = if (apkHits.isNotEmpty() && netHits.isNotEmpty()) {
            (apkHits + netHits).map { it.id }.distinct()
        } else emptyList()
        findings.add(
            HuntFinding(
                hypothesisId = "H3",
                question = "Sideloaded APK coinciding with DNS/BSSID anomaly?",
                status = if (h3Links.isNotEmpty()) HuntStatus.SUSPICIOUS else HuntStatus.DISMISSED,
                evidenceSummary = if (h3Links.isNotEmpty()) {
                    "Sideloaded APK event coincides with network/DNS anomaly."
                } else {
                    "No APK + network anomaly overlap found."
                },
                linkedEventIds = h3Links.take(6)
            )
        )

        return findings
    }

    fun runHunt(context: Context): List<HuntFinding> {
        val logs = runCatching {
            SecurityDatabase.getInstance(context).dao.getRecentLogs(days = 7).take(60)
        }.getOrDefault(emptyList())
        val events = logs.map {
            HuntEvent(it.id.toString(), it.category, "${it.title} ${it.details}", it.timestamp)
        }
        return evaluateHypotheses(events)
    }

    fun toJson(context: Context): JsonObject {
        val findings = runHunt(context)
        val flagged = findings.count { it.status != HuntStatus.DISMISSED }
        val arr = JsonArray()
        findings.forEach { f ->
            arr.add(JsonObject().apply {
                addProperty("hypothesis", f.hypothesisId)
                addProperty("status", f.status.name)
                addProperty("question", f.question)
                addProperty("evidence", f.evidenceSummary)
            })
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("flagged_count", flagged)
            add("findings", arr)
            addProperty(
                "message",
                if (flagged == 0) "Threat Hunt clean Boss — all 3 hypotheses (H1–H3) dismissed."
                else "Threat Hunt flagged $flagged/3 hypotheses — check Sovereign Brain card in Security Center."
            )
        }
    }

    private fun containsAny(e: HuntEvent, vararg tokens: String): Boolean {
        val h = "${e.category} ${e.detail}".lowercase(Locale.US)
        return tokens.any { h.contains(it) }
    }
}
