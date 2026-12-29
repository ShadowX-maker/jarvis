package com.jarvis.assistant.comms.autoreply

import java.util.Locale

/**
 * VIP emergency breakthrough guard.
 * Combines VIP contact status with distress/urgency heuristics to bypass quiet modes
 * and immediately alert Boss while optionally preparing a polite holding draft.
 */
object UrgentBreakthroughGuard {

    private val EMERGENCY_KEYWORDS = listOf(
        "emergency", "hospital", "accident", "urgent", "turant", "abhi call", "call now",
        "bleeding", "ambulance", "help me", "madad", "stuck"
    )

    data class BreakthroughResult(
        val isUrgent: Boolean,
        val shouldBypassQuietMode: Boolean,
        val alertMessage: String,
        val holdingReplySuggestion: String?
    )

    fun evaluate(incomingText: String, persona: ContactPersona): BreakthroughResult {
        val lower = incomingText.trim().lowercase(Locale.ROOT)
        val hasEmergencyWord = EMERGENCY_KEYWORDS.any { lower.contains(it) }
        val urgent = (persona.isVip && hasEmergencyWord) ||
            listOf("hospital", "accident", "ambulance", "bleeding").any { lower.contains(it) }

        return if (urgent) {
            BreakthroughResult(
                isUrgent = true,
                shouldBypassQuietMode = true,
                alertMessage = "URGENT message from ${persona.displayName}: ${incomingText.take(80)}",
                holdingReplySuggestion = "Alerting Boss right now — please wait a moment."
            )
        } else {
            BreakthroughResult(
                isUrgent = false,
                shouldBypassQuietMode = false,
                alertMessage = "",
                holdingReplySuggestion = null
            )
        }
    }
}
