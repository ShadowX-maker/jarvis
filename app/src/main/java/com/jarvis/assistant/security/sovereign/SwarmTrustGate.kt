package com.jarvis.assistant.security.sovereign

import java.util.Locale

/**
 * Zero-trust taint tracking between internal sub-agents and CrossAppContextBus payloads.
 * Ensures data labeled UNTRUSTED_EXTERNAL can never directly trigger high-impact side-effect
 * tools without explicit Boss confirmation (user_confirmed = true).
 */
object SwarmTrustGate {

    enum class TaintLevel(val severityRank: Int) {
        TRUSTED_USER(0),
        TRUSTED_LOCAL(1),
        UNTRUSTED_EXTERNAL(2)
    }

    data class TaintedPayload(
        val key: String,
        val value: String,
        val taint: TaintLevel,
        val origin: String
    )

    data class GateDecision(
        val allowed: Boolean,
        val requiresConfirmation: Boolean,
        val reason: String
    )

    private val highImpactTools = setOf(
        "send_whatsapp_message",
        "send_whatsapp_document",
        "find_and_send_whatsapp",
        "reply_whatsapp_quick",
        "gmail_draft_send",
        "send_sms",
        "call_contact",
        "whatsapp_call",
        "prepare_ride",
        "lockdown_mode",
        "delete_alarm",
        "delete_task",
        "delete_note",
        "delete_skill",
        "delete_mode",
        "forget_fact"
    )

    private val externalSources = setOf(
        "tavily_search", "gmail_read", "drive_search", "summarize_whatsapp_unread",
        "get_notifications", "get_clipboard_text", "inspect_screen", "see_screen",
        "rag_search", "search_doc_brain", "ocr", "web", "sms", "notification"
    )

    fun classifyOrigin(sourceToolOrLabel: String): TaintLevel {
        val norm = sourceToolOrLabel.lowercase(Locale.US).trim()
        if (norm in externalSources || externalSources.any { norm.startsWith(it) || norm.contains("external") || norm.contains("web") || norm.contains("email") }) {
            return TaintLevel.UNTRUSTED_EXTERNAL
        }
        if (norm.contains("user") || norm.contains("boss") || norm.contains("voice")) {
            return TaintLevel.TRUSTED_USER
        }
        return TaintLevel.TRUSTED_LOCAL
    }

    fun isHighImpactTool(toolName: String): Boolean {
        val norm = toolName.lowercase(Locale.US).trim()
        return norm in highImpactTools || norm.startsWith("delete_")
    }

    /**
     * Evaluates whether a tool call may proceed given the taint level of its input data
     * and whether Boss has explicitly confirmed it. Pure-Kotlin & JVM-testable.
     */
    fun evaluate(
        toolName: String,
        inputTaint: TaintLevel,
        userConfirmed: Boolean
    ): GateDecision {
        if (!isHighImpactTool(toolName)) {
            return GateDecision(allowed = true, requiresConfirmation = false, reason = "Read-only or low-impact tool.")
        }
        if (inputTaint == TaintLevel.UNTRUSTED_EXTERNAL && !userConfirmed) {
            return GateDecision(
                allowed = false,
                requiresConfirmation = true,
                reason = "Blocked '$toolName': input is tainted UNTRUSTED_EXTERNAL and requires explicit Boss confirmation."
            )
        }
        return GateDecision(allowed = true, requiresConfirmation = false, reason = "Allowed under taint policy.")
    }
}
