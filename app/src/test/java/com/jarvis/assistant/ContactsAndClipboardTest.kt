package com.jarvis.assistant

import com.jarvis.assistant.data.JarvisContactStore
import com.jarvis.assistant.tools.ClipboardHelper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsAndClipboardTest {

    @Test
    fun fuzzyMatchHandlesIndianNameSpellings() {
        assertTrue(JarvisContactStore.isFuzzyMatch("Arav", "Aarav Patel"))
        assertTrue(JarvisContactStore.isFuzzyMatch("Subham", "Shubham Verma"))
        assertTrue(JarvisContactStore.isFuzzyMatch("Pria", "Priya Sharma"))
        assertTrue(JarvisContactStore.isFuzzyMatch("Sidharth", "Siddharth Mehta"))
        assertFalse(JarvisContactStore.isFuzzyMatch("Rohan", "Priya Sharma"))
    }

    @Test
    fun clipboardScrubberBlocksOtpAndCards() {
        assertTrue(ClipboardHelper.looksLikeOtpOrSecret("Your OTP is 482910 for login"))
        assertTrue(ClipboardHelper.looksLikeOtpOrSecret("PIN 1234"))
        assertFalse(ClipboardHelper.looksLikeOtpOrSecret("Meeting notes: check API latency tomorrow"))

        assertTrue(ClipboardHelper.scrubSharedText("Your verification code is 991234").contains("redacted"))
        assertTrue(ClipboardHelper.scrubSharedText("Card 4532015112830366").contains("redacted"))
        assertTrue(ClipboardHelper.scrubSharedText("Hello from Share Sheet").contains("Share Sheet"))
    }
}
