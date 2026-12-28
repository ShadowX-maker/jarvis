package com.jarvis.assistant

import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.telemetry.AppInstallWatchReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V98PackageWatchHardeningTest {

    @Test
    fun packageEventDedup_blocksDuplicateWithinWindowAndAllowsAfterExpiry() {
        AppInstallWatchReceiver.clearRecentEventsForTest()
        val t0 = 1_000_000_000L
        assertTrue(AppInstallWatchReceiver.shouldProcessPackageEvent("com.example.spy", t0))
        assertFalse(AppInstallWatchReceiver.shouldProcessPackageEvent("com.example.spy", t0 + 5_000L))
        assertTrue(AppInstallWatchReceiver.shouldProcessPackageEvent("com.example.other", t0 + 5_000L))
        assertTrue(AppInstallWatchReceiver.shouldProcessPackageEvent("com.example.spy", t0 + 16_000L))
    }

    @Test
    fun installDecision_distinguishesSideloadsFromTrustedUpdates() {
        val sideloadNew = AppInstallWatchReceiver.evaluateInstallDecision(
            sideloaded = true,
            isReplacing = false,
            riskScore = 30,
            riskyPermissions = listOf("Camera")
        )
        assertTrue(sideloadNew.shouldLog)
        assertEquals(SecurityCategory.APK, sideloadNew.category)
        assertEquals(SecuritySeverity.MEDIUM, sideloadNew.severity)
        assertEquals("Sideloaded APK installed", sideloadNew.titlePrefix)

        val sideloadUpdateRisky = AppInstallWatchReceiver.evaluateInstallDecision(
            sideloaded = true,
            isReplacing = true,
            riskScore = 75,
            riskyPermissions = listOf("Accessibility", "Read SMS")
        )
        assertTrue(sideloadUpdateRisky.shouldLog)
        assertEquals(SecuritySeverity.HIGH, sideloadUpdateRisky.severity)
        assertEquals("Sideloaded APK updated", sideloadUpdateRisky.titlePrefix)

        // Benign Play Store update (score 58, no Accessibility/Notif Listener) -> no alert noise
        val benignPlayUpdate = AppInstallWatchReceiver.evaluateInstallDecision(
            sideloaded = false,
            isReplacing = true,
            riskScore = 58,
            riskyPermissions = listOf("Camera", "Microphone", "Contacts")
        )
        assertFalse(benignPlayUpdate.shouldLog)

        // Trusted Play Store update adding Accessibility -> MUST alert HIGH
        val escalatedPlayUpdate = AppInstallWatchReceiver.evaluateInstallDecision(
            sideloaded = false,
            isReplacing = true,
            riskScore = 45,
            riskyPermissions = listOf("Accessibility")
        )
        assertTrue(escalatedPlayUpdate.shouldLog)
        assertEquals(SecuritySeverity.HIGH, escalatedPlayUpdate.severity)
        assertEquals(SecurityCategory.PERMISSION, escalatedPlayUpdate.category)
    }
}
