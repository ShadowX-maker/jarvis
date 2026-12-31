package com.jarvis.assistant.core.v11

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Module #9: Attention & Notification Intelligence.
 * Prioritizes alerts, filters duplicate spam within 60s, and respects Focus/Quiet Hours
 * while letting VIP emergencies break through cleanly.
 */
object AttentionIntelligence {

    private const val DEDUP_WINDOW_MS = 60_000L

    enum class DeliveryDecision {
        SPEAK_NOW,
        SHOW_SILENTLY,
        BATCH_SUMMARY,
        DROP_DUPLICATE
    }

    private val seenKeys = ConcurrentHashMap<String, Long>()

    private val URGENT_WORDS = listOf("urgent", "emergency", "hospital", "accident", "otp", "security alert", "critical")

    fun evaluate(
        sender: String,
        body: String,
        isVip: Boolean,
        inFocusOrQuietMode: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): DeliveryDecision {
        val sig = "${sender.trim().lowercase(Locale.ROOT)}|${body.trim().lowercase(Locale.ROOT).take(48)}"
        val prev = seenKeys[sig]
        if (prev != null && (nowMs - prev) < DEDUP_WINDOW_MS) {
            return DeliveryDecision.DROP_DUPLICATE
        }
        seenKeys[sig] = nowMs

        val lower = body.lowercase(Locale.ROOT)
        val urgent = URGENT_WORDS.any { lower.contains(it) }

        return when {
            urgent || isVip -> DeliveryDecision.SPEAK_NOW
            inFocusOrQuietMode -> DeliveryDecision.BATCH_SUMMARY
            else -> DeliveryDecision.SHOW_SILENTLY
        }
    }

    fun clearForTest() {
        seenKeys.clear()
    }
}
