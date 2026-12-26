package com.jarvis.assistant

import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.ui.SecurityViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityPhase1Test {

    @Test
    fun normalizesIndianAndInternationalPhoneNumbers() {
        assertEquals("9876543210", EncryptedVaultManager.normalizeLast10Digits("+91 98765-43210"))
        assertEquals("9876543210", EncryptedVaultManager.normalizeLast10Digits("09876543210"))
        assertEquals("9876543210", EncryptedVaultManager.normalizeLast10Digits("9876543210"))
    }

    @Test
    fun sha256HashIsDeterministicAndHex64() {
        val h1 = EncryptedVaultManager.sha256("#FRIDAY_LOCATE")
        val h2 = EncryptedVaultManager.sha256("#FRIDAY_LOCATE")
        assertEquals(h1, h2)
        assertEquals(64, h1.length)
    }

    @Test
    fun computesSecurityScoreWithPenaltyAndBounds() {
        val max = SecurityViewModel.calculateSecurityScore(9, 9, 5, 5, ghostBeaconReady = true, unresolvedHighOrCritical = 0)
        assertEquals(100, max)

        val penalized = SecurityViewModel.calculateSecurityScore(7, 9, 2, 5, ghostBeaconReady = false, unresolvedHighOrCritical = 2)
        assertTrue(penalized in 20..50)

        val floor = SecurityViewModel.calculateSecurityScore(0, 9, 0, 5, ghostBeaconReady = false, unresolvedHighOrCritical = 10)
        assertEquals(0, floor)
    }
}
