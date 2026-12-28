package com.jarvis.assistant

import com.jarvis.assistant.security.agi.SelfRedTeamAgent
import com.jarvis.assistant.security.sovereign.AutonomousHunterAgent
import com.jarvis.assistant.security.telemetry.AppInstallWatchReceiver
import com.jarvis.assistant.security.telemetry.AppTrafficWatch
import com.jarvis.assistant.security.telemetry.FridayMediaLease
import com.jarvis.assistant.security.telemetry.SilentMicCamWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V97RealTelemetryAndRedTeamTest {

    @Test
    fun appTrafficWatch_flagsScreenOffAndPostNotifSpikesButIgnoresDownloads() {
        // Screen-off large background upload -> flagged HIGH
        val offSpike = AppTrafficWatch.evaluateUploadDelta(
            deltaTxBytes = 2_600_000L,
            deltaRxBytes = 400_000L,
            elapsedMs = 120_000L,
            screenOff = true
        )
        assertTrue(offSpike.flagged)

        // Post-notification screen-off upload >= 750 KB -> flagged HIGH
        val notifSpike = AppTrafficWatch.evaluateUploadDelta(
            deltaTxBytes = 900_000L,
            deltaRxBytes = 200_000L,
            elapsedMs = 90_000L,
            screenOff = true
        )
        assertTrue(notifSpike.flagged)

        // Huge video download / Spotify stream where RX >> TX (ratio < 35%) -> NOT flagged as upload exfil
        val streamDownload = AppTrafficWatch.evaluateUploadDelta(
            deltaTxBytes = 2_200_000L,
            deltaRxBytes = 45_000_000L,
            elapsedMs = 120_000L,
            screenOff = true
        )
        assertFalse(streamDownload.flagged)
    }

    @Test
    fun silentMicCamWatch_andMediaLease_excludeFridayStreamsAccurately() {
        assertFalse(SilentMicCamWatch.evaluateMicAnomaly(observedCount = 1, expectedFridayMicCount = 1, screenOff = true))
        assertTrue(SilentMicCamWatch.evaluateMicAnomaly(observedCount = 2, expectedFridayMicCount = 1, screenOff = true))
        assertFalse(SilentMicCamWatch.evaluateMicAnomaly(observedCount = 2, expectedFridayMicCount = 0, screenOff = false))

        FridayMediaLease.acquireCamera()
        assertTrue(FridayMediaLease.isCameraHeldOrRecent())
        FridayMediaLease.releaseCamera()

        val before = FridayMediaLease.expectedMicCount()
        FridayMediaLease.acquireMic()
        assertEquals(before + 1, FridayMediaLease.expectedMicCount())
        FridayMediaLease.releaseMic()
        assertEquals(before, FridayMediaLease.expectedMicCount())
    }

    @Test
    fun appInstallWatch_distinguishesTrustedStoresFromSideloads() {
        assertTrue(AppInstallWatchReceiver.isTrustedInstaller("com.android.vending"))
        assertTrue(AppInstallWatchReceiver.isTrustedInstaller("com.xiaomi.market"))
        assertFalse(AppInstallWatchReceiver.isTrustedInstaller(null))
        assertFalse(AppInstallWatchReceiver.isTrustedInstaller("com.whatsapp"))
        assertFalse(AppInstallWatchReceiver.isTrustedInstaller("com.android.chrome"))
    }

    @Test
    fun selfRedTeamAgent_evaluatesRealDevicePostureWeaknessesAndKeepsCoreProbes() {
        val core = SelfRedTeamAgent.runCoreProbes()
        assertEquals(5, core.totalProbes)

        val live = SelfRedTeamAgent.evaluateLivePostureProbes(
            deviceLockSecure = false,
            patchAgeDays = 140,
            highRiskAppCount = 2,
            topRiskyAppSummary = "SpyNote (85), Helper (70)",
            remoteOrAccessExposureCount = 1,
            exposureSummary = "Remote: AnyDesk",
            activeCoreShields = 2,
            totalCoreShields = 4
        )
        assertEquals(5, live.size)
        assertEquals(0, live.count { it.passed })
        assertTrue(live.first { it.name.contains("High-risk") }.detail.contains("SpyNote"))
    }

    @Test
    fun realTelemetryEvents_triggerAllThreeThreatHuntHypotheses() {
        val now = 3_000_000_000L
        val events = listOf(
            AutonomousHunterAgent.HuntEvent(
                id = "1",
                category = "WIFI",
                detail = "Background upload spike (1.2 MB). (notification background_upload traffic_spike)",
                timestampMs = now - 30_000L
            ),
            AutonomousHunterAgent.HuntEvent(
                id = "2",
                category = "PERMISSION",
                detail = "Screen-off camera access (ID 1) (camera screen_off)",
                timestampMs = now - 25_000L
            ),
            AutonomousHunterAgent.HuntEvent(
                id = "3",
                category = "PERMISSION",
                detail = "Screen-off microphone recording (microphone silent_mic screen_off)",
                timestampMs = now - 20_000L
            ),
            AutonomousHunterAgent.HuntEvent(
                id = "4",
                category = "APK",
                detail = "Sideloaded APK installed: FreePDF (sideload_apk)",
                timestampMs = now - 15_000L
            ),
            AutonomousHunterAgent.HuntEvent(
                id = "5",
                category = "WIFI",
                detail = "Evil Twin Wi-Fi warning BSSID mismatch",
                timestampMs = now - 10_000L
            )
        )
        val findings = AutonomousHunterAgent.evaluateHypotheses(events)
        assertEquals(3, findings.size)
        assertTrue(findings.all { it.status != AutonomousHunterAgent.HuntStatus.DISMISSED })
    }
}
