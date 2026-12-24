package com.jarvis.assistant

import com.jarvis.assistant.service.JarvisNotificationListener
import com.jarvis.assistant.tools.BlockedApps
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityGuardsTest {

    @Test
    fun blocksSensitiveFinancialAndPasswordApps() {
        assertTrue(BlockedApps.isBlockedAppOrPackage("com.phonepe.app"))
        assertTrue(BlockedApps.isBlockedAppOrPackage("net.one97.paytm"))
        assertTrue(BlockedApps.isBlockedAppOrPackage("com.example.mybank"))
        assertTrue(BlockedApps.isBlockedAppOrPackage("com.example.app", "Bitwarden"))
        assertFalse(BlockedApps.isBlockedAppOrPackage("com.google.android.youtube", "YouTube"))
    }

    @Test
    fun detectsPasswordFieldsAndLuhnCardNumbers() {
        assertTrue(BlockedApps.isSensitiveTextInput(true, "input", "hello"))
        assertTrue(BlockedApps.isSensitiveTextInput(false, "Enter OTP", "123456"))
        assertTrue(BlockedApps.isSensitiveTextInput(false, "note", "4532015112830366"))
        assertFalse(BlockedApps.isSensitiveTextInput(false, "Message", "Meet me at 5 pm"))
    }

    @Test
    fun flagsRiskyTapLabels() {
        assertTrue(BlockedApps.isRiskyTapLabel("Confirm payment"))
        assertTrue(BlockedApps.isRiskyTapLabel("Send"))
        assertTrue(BlockedApps.isRiskyTapLabel("Delete"))
        assertFalse(BlockedApps.isRiskyTapLabel("Search"))
        assertFalse(BlockedApps.isRiskyTapLabel("Back"))
    }

    @Test
    fun notificationOtpFilterScrubsCodesButKeepsNormalMessages() {
        assertTrue(JarvisNotificationListener.containsOtpOrSecret("Your OTP for login is 482910"))
        assertTrue(JarvisNotificationListener.containsOtpOrSecret("Use verification code 991244"))
        assertTrue(JarvisNotificationListener.containsOtpOrSecret("Never share your UPI PIN"))
        assertFalse(JarvisNotificationListener.containsOtpOrSecret("Rahul: Hey, are we meeting at 6?"))
    }
}
