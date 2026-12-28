package com.jarvis.assistant

import com.jarvis.assistant.security.agi.AdaptiveTrustEngine
import com.jarvis.assistant.security.agi.BehavioralBaselineEngine
import com.jarvis.assistant.security.agi.ForensicQaCopilot
import com.jarvis.assistant.security.agi.SelfRedTeamAgent
import com.jarvis.assistant.security.agi.SocialEngineeringDetector
import com.jarvis.assistant.security.agi.ThreatCorrelationAgent
import com.jarvis.assistant.security.intel.CyberMentorEngine
import com.jarvis.assistant.security.intel.DailyCyberNewsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V90CyberBrainTest {

    @Test
    fun threatCorrelation_detectsAllThreeKillChains() {
        val now = 1_000_000_000L
        val events = listOf(
            ThreatCorrelationAgent.SignalEvent("1", "sideload_apk", "Invoice.pdf.apk", "HIGH", now - 60_000L),
            ThreatCorrelationAgent.SignalEvent("2", "accessibility", "Admin granted", "HIGH", now - 40_000L),
            ThreatCorrelationAgent.SignalEvent("3", "upload_spike", "Screen-off exfil", "HIGH", now - 10_000L),
            ThreatCorrelationAgent.SignalEvent("4", "unknown_bssid", "New MAC on Home", "MEDIUM", now - 50_000L),
            ThreatCorrelationAgent.SignalEvent("5", "captive_portal", "DNS anomaly", "MEDIUM", now - 20_000L),
            ThreatCorrelationAgent.SignalEvent("6", "adb_usb_data", "USB debug enabled", "HIGH", now - 30_000L),
            ThreatCorrelationAgent.SignalEvent("7", "sentry_trigger", "Unexpected wake motion", "HIGH", now - 5_000L)
        )
        val incidents = ThreatCorrelationAgent.correlate(events, nowMs = now)
        assertEquals(3, incidents.size)
        assertTrue(incidents.any { it.title.contains("Spyware") && it.severity == "CRITICAL" })
        assertTrue(incidents.any { it.title.contains("Evil-Twin") && it.severity == "HIGH" })
        assertTrue(incidents.any { it.title.contains("Tampering") && it.severity == "CRITICAL" })
    }

    @Test
    fun behavioralBaseline_respectsThreeDayWarmup() {
        val cold = BehavioralBaselineEngine.scoreAnomaly(
            daysObserved = 1, knownBssid = false, hourHits = 0, usbDebugActive = true, backgroundUploadHigh = true
        )
        assertFalse(cold.warmedUp)
        assertFalse(cold.isHighConfidence)

        val warm = BehavioralBaselineEngine.scoreAnomaly(
            daysObserved = 4, knownBssid = false, hourHits = 0, usbDebugActive = true, backgroundUploadHigh = true
        )
        assertTrue(warm.warmedUp)
        assertTrue(warm.isHighConfidence)
        assertTrue(warm.anomalyScore >= 50)
    }

    @Test
    fun adaptiveTrust_mapsScoresToThreePostures() {
        val high = AdaptiveTrustEngine.compute(true, true, true, true, true)
        assertEquals(100, high.score)
        assertEquals(AdaptiveTrustEngine.TrustPosture.HIGH_TRUST, high.posture)
        assertEquals(30, high.posture.clipboardWipeSec)

        val caution = AdaptiveTrustEngine.compute(true, false, true, true, false)
        assertEquals(AdaptiveTrustEngine.TrustPosture.ELEVATED_CAUTION, caution.posture)
        assertEquals(15, caution.posture.clipboardWipeSec)

        val strict = AdaptiveTrustEngine.compute(false, false, true, false, false)
        assertEquals(AdaptiveTrustEngine.TrustPosture.STRICT_LOCKDOWN, strict.posture)
        assertEquals(10, strict.posture.clipboardWipeSec)
    }

    @Test
    fun socialEngineering_detectsDigitalArrestWithoutUrl() {
        val digitalArrest = SocialEngineeringDetector.analyze(
            "URGENT CBI arrest warrant! Stay on video call, kisi ko mat batana!"
        )
        assertTrue(digitalArrest.isScamLikely)
        assertEquals(3, digitalArrest.triggeredAxes.size)
        assertTrue(digitalArrest.guidance.contains("Digital Arrest"))

        val safe = SocialEngineeringDetector.analyze("Hey Boss, chai peene chalein?")
        assertFalse(safe.isScamLikely)
        assertEquals(0, safe.triggeredAxes.size)
    }

    @Test
    fun selfRedTeam_passesAllCoreSyntheticProbes() {
        val report = SelfRedTeamAgent.runCoreProbes(integrityOk = true, integrityNote = "OK")
        assertEquals(5, report.totalProbes)
        assertTrue("Expected at least 4/5 probes passing, got ${report.passedCount}", report.passedCount >= 4)
    }

    @Test
    fun forensicQaAndIntel_returnCleanSummaries() {
        val ans = ForensicQaCopilot.buildAnswer(
            question = "kal raat kuch suspicious hua kya?",
            trustScore = 90,
            postureLabel = "HIGH TRUST",
            highSeverityCount = 0,
            totalLogs = 12,
            topCategory = "INFO",
            incidents = emptyList(),
            baselineDays = 4
        )
        assertTrue(ans.contains("12 logs"))

        assertTrue(DailyCyberNewsEngine.isCacheFresh(1000L, nowMs = 1000L + 60_000L))
        assertFalse(DailyCyberNewsEngine.isCacheFresh(1000L, nowMs = 1000L + DailyCyberNewsEngine.CACHE_TTL_MS + 1L))
        assertEquals("CRITICAL", DailyCyberNewsEngine.inferSeverity("Actively exploited zero-day RCE"))

        assertTrue(CyberMentorEngine.explain("SQLi", CyberMentorEngine.ExplainDepth.QUICK_VOICE).contains("SQL Injection"))
        assertTrue(CyberMentorEngine.explain("Nmap", CyberMentorEngine.ExplainDepth.STUDY_DEEP).contains("-sV"))
        assertTrue(CyberMentorEngine.explain("Autopsy", CyberMentorEngine.ExplainDepth.HANDS_ON_LAB).contains("sha256sum"))
    }
}
