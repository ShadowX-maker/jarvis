package com.jarvis.assistant

import com.jarvis.assistant.core.agentic.engine.CrossAppContextBus
import com.jarvis.assistant.core.governor.engine.ToolSchemaPruner
import com.jarvis.assistant.live.PromptBuilder
import com.jarvis.assistant.security.agi.AdaptiveTrustEngine
import com.jarvis.assistant.security.agi.ThreatCorrelationAgent
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.sovereign.CyberBrainRuntime
import com.jarvis.assistant.security.sovereign.DynamicScopeLimiter
import com.jarvis.assistant.security.sovereign.SwarmTrustGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V96CyberBrainWiringTest {

    @Test
    fun coreLiveTools_exposesAllSevenCyberBrainToolsDirectly() {
        val v9Tools = listOf(
            "check_trust_score",
            "ask_forensic_copilot",
            "run_red_team_check",
            "analyze_scam_message",
            "get_predicted_risks",
            "run_threat_hunt",
            "explain_last_decision"
        )
        for (name in v9Tools) {
            assertTrue("Missing $name in CORE_LIVE_TOOLS", name in ToolSchemaPruner.CORE_LIVE_TOOLS)
        }
        val prunedSecurity = ToolSchemaPruner.prune("check trust score and threat hunt", maxTools = 6)
        assertTrue(prunedSecurity.isNotEmpty())
    }

    @Test
    fun evaluateDispatchGatePolicy_enforcesScopeAndTaintTogether() {
        // HIGH TRUST + UNTRUSTED_EXTERNAL requires confirmation on high-impact tools
        val taintedBlocked = CyberBrainRuntime.evaluateDispatchGatePolicy(
            toolName = "send_whatsapp_message",
            posture = AdaptiveTrustEngine.TrustPosture.HIGH_TRUST,
            busTaint = SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL,
            sessionTaint = SwarmTrustGate.TaintLevel.TRUSTED_LOCAL,
            userConfirmed = false
        )
        assertFalse(taintedBlocked.allowed)
        assertEquals("taint_confirmation_required", taintedBlocked.errorCode)
        assertEquals("SwarmTrustGate", taintedBlocked.module)

        // HIGH TRUST + UNTRUSTED_EXTERNAL + userConfirmed=true -> allowed
        val taintedApproved = CyberBrainRuntime.evaluateDispatchGatePolicy(
            toolName = "send_whatsapp_message",
            posture = AdaptiveTrustEngine.TrustPosture.HIGH_TRUST,
            busTaint = SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL,
            sessionTaint = SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL,
            userConfirmed = true
        )
        assertTrue(taintedApproved.allowed)

        // ELEVATED CAUTION blocks unconfirmed outbound actions
        val cautionBlocked = CyberBrainRuntime.evaluateDispatchGatePolicy(
            toolName = "prepare_ride",
            posture = AdaptiveTrustEngine.TrustPosture.ELEVATED_CAUTION,
            busTaint = SwarmTrustGate.TaintLevel.TRUSTED_LOCAL,
            sessionTaint = SwarmTrustGate.TaintLevel.TRUSTED_LOCAL,
            userConfirmed = false
        )
        assertFalse(cautionBlocked.allowed)
        assertEquals("scope_caution", cautionBlocked.errorCode)

        // STRICT LOCKDOWN blocks high-impact outbound even if confirmed
        val strictBlocked = CyberBrainRuntime.evaluateDispatchGatePolicy(
            toolName = "delete_note",
            posture = AdaptiveTrustEngine.TrustPosture.STRICT_LOCKDOWN,
            busTaint = SwarmTrustGate.TaintLevel.TRUSTED_USER,
            sessionTaint = SwarmTrustGate.TaintLevel.TRUSTED_LOCAL,
            userConfirmed = true
        )
        assertFalse(strictBlocked.allowed)
        assertEquals("scope_locked", strictBlocked.errorCode)
        assertEquals(DynamicScopeLimiter.ScopeMode.LOCKED.name.let { "scope_${it.lowercase()}" }, strictBlocked.errorCode)

        // Read-only defensive tools remain allowed during STRICT LOCKDOWN
        val readAllowed = CyberBrainRuntime.evaluateDispatchGatePolicy(
            toolName = "run_threat_hunt",
            posture = AdaptiveTrustEngine.TrustPosture.STRICT_LOCKDOWN,
            busTaint = SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL,
            sessionTaint = SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL,
            userConfirmed = false
        )
        assertTrue(readAllowed.allowed)
    }

    @Test
    fun crossAppContextBus_propagatesTaintAcrossStepTemplates() {
        val bus = CrossAppContextBus()
        bus.put("step1.output", "Summary of unread Gmail PDF", origin = "gmail_read")
        bus.put("step2.output", "5:00 PM", origin = "get_current_time")

        assertEquals(SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL, bus.getTaint("step1.output"))
        assertEquals(SwarmTrustGate.TaintLevel.TRUSTED_LOCAL, bus.getTaint("step2.output"))
        assertEquals(
            SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL,
            bus.taintForArgs(mapOf("recipient" to "Rahul", "message" to "{{step1.output}}"))
        )
        assertEquals(
            SwarmTrustGate.TaintLevel.TRUSTED_LOCAL,
            bus.taintForArgs(mapOf("message" to "{{step2.output}}"))
        )
    }

    @Test
    fun wifiTrustAndSignalMapping_correlateRealSecurityLogsIntoChains() {
        assertFalse(
            CyberBrainRuntime.computeWifiTrusted(
                connected = true,
                riskLevel = "HIGH",
                isEvilTwin = true,
                isCaptivePortal = false,
                ssid = "HomeWiFi",
                trustedSsids = setOf("HomeWiFi")
            )
        )
        assertTrue(
            CyberBrainRuntime.computeWifiTrusted(
                connected = false,
                riskLevel = "UNKNOWN",
                isEvilTwin = false,
                isCaptivePortal = false,
                ssid = "Not on Wi-Fi",
                trustedSsids = setOf("HomeWiFi")
            )
        )

        val now = 2_000_000_000L
        val logs = listOf(
            SecurityLogEntity(
                id = 1L,
                timestamp = now - 120_000L,
                category = SecurityCategory.USB,
                severity = SecuritySeverity.HIGH,
                title = "USB data mode active",
                details = "Connected with ADB, MTP"
            ),
            SecurityLogEntity(
                id = 2L,
                timestamp = now - 30_000L,
                category = "SENTRY",
                severity = SecuritySeverity.HIGH,
                title = "Sentry Alert: Motion",
                details = "Captured front+back"
            )
        )
        val signals = CyberBrainRuntime.mapSecurityLogsToSignals(logs, nowMs = now)
        val correlated = ThreatCorrelationAgent.correlate(signals, nowMs = now)
        assertEquals(1, correlated.size)
        assertTrue(correlated.first().title.contains("Physical Device Tampering"))
    }

    @Test
    fun promptBuilder_includesSovereignCyberRulesWithinSizeBudget() {
        val prompt = PromptBuilder.build("Boss", "auto", listOf("Home = Ahmedabad"), 1)
        assertTrue(prompt.contains("check_trust_score"))
        assertTrue(prompt.contains("SwarmTrustGate"))
        assertTrue("Expected prompt < 9500 chars, got ${prompt.length}", prompt.length < 9500)
    }
}
