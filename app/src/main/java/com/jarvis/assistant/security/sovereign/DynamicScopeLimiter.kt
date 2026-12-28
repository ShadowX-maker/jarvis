package com.jarvis.assistant.security.sovereign

import com.jarvis.assistant.security.agi.AdaptiveTrustEngine

/**
 * Runtime tool-scope limiter tied directly to [AdaptiveTrustEngine] posture.
 * - HIGH TRUST (75-100): full normal tool scope (existing confirmation rules apply).
 * - ELEVATED CAUTION (45-74): outbound/file-share/messaging tools require explicit user confirmation.
 * - STRICT LOCKDOWN (0-44): programmatically blocks high-impact outbound/destructive tools.
 */
object DynamicScopeLimiter {

    enum class ScopeMode(val label: String) {
        FULL("FULL"),
        CAUTION("CAUTION"),
        LOCKED("LOCKED")
    }

    data class ScopeVerdict(
        val allowed: Boolean,
        val scopeMode: ScopeMode,
        val requiresConfirmation: Boolean,
        val reason: String
    )

    private val outboundTools = setOf(
        "send_whatsapp_message",
        "send_whatsapp_document",
        "find_and_send_whatsapp",
        "reply_whatsapp_quick",
        "gmail_draft_send",
        "drive_upload_file",
        "send_sms",
        "call_contact",
        "whatsapp_call",
        "prepare_ride"
    )

    fun currentScopeMode(): ScopeMode = when (AdaptiveTrustEngine.state.value.posture) {
        AdaptiveTrustEngine.TrustPosture.HIGH_TRUST -> ScopeMode.FULL
        AdaptiveTrustEngine.TrustPosture.ELEVATED_CAUTION -> ScopeMode.CAUTION
        AdaptiveTrustEngine.TrustPosture.STRICT_LOCKDOWN -> ScopeMode.LOCKED
    }

    /** Pure-Kotlin policy check safe for JVM unit tests. */
    fun check(
        toolName: String,
        posture: AdaptiveTrustEngine.TrustPosture,
        userConfirmed: Boolean
    ): ScopeVerdict {
        val isOutbound = toolName in outboundTools
        val isDestructive = toolName.startsWith("delete_") || toolName == "forget_fact"

        return when (posture) {
            AdaptiveTrustEngine.TrustPosture.HIGH_TRUST ->
                ScopeVerdict(true, ScopeMode.FULL, false, "HIGH TRUST: normal scope.")
            AdaptiveTrustEngine.TrustPosture.ELEVATED_CAUTION ->
                if ((isOutbound || isDestructive) && !userConfirmed) {
                    ScopeVerdict(
                        allowed = false,
                        scopeMode = ScopeMode.CAUTION,
                        requiresConfirmation = true,
                        reason = "CAUTION posture: confirm '$toolName' before outbound/destructive action."
                    )
                } else {
                    ScopeVerdict(true, ScopeMode.CAUTION, false, "CAUTION posture: allowed.")
                }
            AdaptiveTrustEngine.TrustPosture.STRICT_LOCKDOWN ->
                if (isOutbound || isDestructive) {
                    ScopeVerdict(
                        allowed = false,
                        scopeMode = ScopeMode.LOCKED,
                        requiresConfirmation = true,
                        reason = "STRICT LOCKDOWN: '$toolName' blocked at dispatcher layer until Boss verifies."
                    )
                } else {
                    ScopeVerdict(true, ScopeMode.LOCKED, false, "STRICT LOCKDOWN: read/defensive tool allowed.")
                }
        }
    }
}
