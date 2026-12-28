package com.jarvis.assistant.security.agi

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.Locale

/**
 * Local psychological manipulation & urgency analyzer (0 tokens, offline).
 * Detects Digital Arrest, fake authority, and isolation scams even with NO URL or APK present.
 */
object SocialEngineeringDetector {

    enum class ManipulationAxis(val label: String) {
        URGENCY_FEAR("Urgency/Fear"),
        AUTHORITY("Authority Impersonation"),
        SECRECY_ISOLATION("Secrecy/Isolation Pressure")
    }

    data class ManipulationReport(
        val riskScore: Int, // 0..100
        val isScamLikely: Boolean,
        val triggeredAxes: List<ManipulationAxis>,
        val matchedSignals: List<String>,
        val guidance: String
    )

    private val urgencyKeywords = listOf(
        "10 minute", "15 minute", "30 minute", "immediately", "urgent",
        "account block", "account blocked", "account suspended", "arrest warrant",
        "police", "disconnect tonight", "last warning", "final notice", "legal action",
        "turant", "abhi", "band ho jaega", "giraftar", "fine"
    )
    private val authorityKeywords = listOf(
        "cbi", "ed ", "rbi", "cyber crime", "cyber cell", "fedex", "customs",
        "narcotics", "income tax", "trai", "hr department", "bank manager",
        "supreme court", "police station", "officer"
    )
    private val secrecyKeywords = listOf(
        "kisi ko mat batana", "kisi se mat kehna", "don't tell anyone", "do not tell anyone",
        "keep this confidential", "stay on video call", "video call mat kaatna",
        "screen share karo", "share your screen", "isolate", "don't hang up",
        "anydesk", "teamviewer"
    )

    /** Pure-Kotlin 3-axis psychological manipulation scorer safe for JVM unit tests. */
    fun analyze(rawText: String): ManipulationReport {
        val lower = " ${rawText.lowercase(Locale.US)} "
        val axes = mutableListOf<ManipulationAxis>()
        val matched = mutableListOf<String>()

        val uHits = urgencyKeywords.filter { lower.contains(it) }
        if (uHits.isNotEmpty()) {
            axes.add(ManipulationAxis.URGENCY_FEAR)
            matched.addAll(uHits.take(2))
        }
        val aHits = authorityKeywords.filter { lower.contains(it) }
        if (aHits.isNotEmpty()) {
            axes.add(ManipulationAxis.AUTHORITY)
            matched.addAll(aHits.map { it.trim() }.take(2))
        }
        val sHits = secrecyKeywords.filter { lower.contains(it) }
        if (sHits.isNotEmpty()) {
            axes.add(ManipulationAxis.SECRECY_ISOLATION)
            matched.addAll(sHits.take(2))
        }

        val score = (axes.size * 30 + (matched.size * 4)).coerceIn(0, 100)
        val scamLikely = axes.size >= 2
        val guidance = when {
            axes.size >= 3 ->
                "Boss, is message mein urgency + authority + secrecy pressure teeno hain — yeh classic Digital Arrest scam pattern lag raha hai. Koi transfer ya video call continue mat karo."
            axes.size == 2 ->
                "Boss, is message mein ${axes.joinToString(" + ") { it.label }} dikh raha hai. Kisi ko OTP, paisa, ya screen-share mat dena — pehle official number se verify karo."
            axes.size == 1 ->
                "Halka ${axes.first().label} signal mila hai. Action lene se pehle sender ko independently verify kar lo."
            else ->
                "Koi obvious psychological manipulation pattern nahi mila."
        }
        return ManipulationReport(score, scamLikely, axes, matched.distinct(), guidance)
    }

    fun toJson(rawText: String): JsonObject {
        val r = analyze(rawText)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("risk_score", r.riskScore)
            addProperty("is_scam_likely", r.isScamLikely)
            add("triggered_axes", JsonArray().apply { r.triggeredAxes.forEach { add(it.label) } })
            add("matched_signals", JsonArray().apply { r.matchedSignals.forEach { add(it) } })
            addProperty("message", r.guidance)
        }
    }
}
