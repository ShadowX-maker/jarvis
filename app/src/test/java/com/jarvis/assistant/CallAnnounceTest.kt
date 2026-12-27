package com.jarvis.assistant

import com.jarvis.assistant.service.CallAnnounceService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallAnnounceTest {

    @Test
    fun formatAnnouncement_handlesHinglishEnglishVipAndPhoneNumbers() {
        assertEquals(
            "Boss, Rahul ka call aa raha hai.",
            CallAnnounceService.formatAnnouncement("Rahul", isVip = false, language = "auto")
        )
        assertEquals(
            "Boss, VIP call. Mom ka call aa raha hai.",
            CallAnnounceService.formatAnnouncement("Mom", isVip = true, language = "auto")
        )
        assertEquals(
            "Boss, incoming call from Rahul.",
            CallAnnounceService.formatAnnouncement("Rahul", isVip = false, language = "english")
        )
        assertEquals(
            "Boss, VIP call from Mom.",
            CallAnnounceService.formatAnnouncement("Mom", isVip = true, language = "en")
        )
        val numMsg = CallAnnounceService.formatAnnouncement("+91 9876543210", isVip = false, language = "auto")
        assertTrue(numMsg.contains("3 2 1 0"))
        assertEquals(
            "Boss, Unknown caller ka call aa raha hai.",
            CallAnnounceService.formatAnnouncement("", isVip = false, language = "auto")
        )
    }
}
