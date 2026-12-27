package com.jarvis.assistant

import com.jarvis.assistant.service.CallAnnounceService
import com.jarvis.assistant.service.CallAnnounceService.CallVoiceAction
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
            "Boss, Rahul ka call aa raha hai. Uthana hai ya kaatna hai?",
            CallAnnounceService.formatAnnouncement("Rahul", isVip = false, language = "auto", askVoiceAction = true)
        )
        assertEquals(
            "Boss, VIP call. Mom ka call aa raha hai.",
            CallAnnounceService.formatAnnouncement("Mom", isVip = true, language = "auto")
        )
        assertEquals(
            "Boss, incoming call from Rahul. Answer or reject?",
            CallAnnounceService.formatAnnouncement("Rahul", isVip = false, language = "english", askVoiceAction = true)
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

    @Test
    fun parseVoiceCallAction_matchesCommandsAndIgnoresChatter() {
        assertEquals(CallVoiceAction.ANSWER, CallAnnounceService.parseVoiceCallAction("uthao"))
        assertEquals(CallVoiceAction.ANSWER, CallAnnounceService.parseVoiceCallAction("call utha lo"))
        assertEquals(CallVoiceAction.ANSWER, CallAnnounceService.parseVoiceCallAction("Answer"))
        assertEquals(CallVoiceAction.ANSWER, CallAnnounceService.parseVoiceCallAction("pick up"))
        assertEquals(CallVoiceAction.REJECT, CallAnnounceService.parseVoiceCallAction("kaat do"))
        assertEquals(CallVoiceAction.REJECT, CallAnnounceService.parseVoiceCallAction("cut call"))
        assertEquals(CallVoiceAction.REJECT, CallAnnounceService.parseVoiceCallAction("reject"))
        assertEquals(CallVoiceAction.SILENCE, CallAnnounceService.parseVoiceCallAction("chup"))
        assertEquals(CallVoiceAction.SILENCE, CallAnnounceService.parseVoiceCallAction("silent"))
        assertEquals(CallVoiceAction.NONE, CallAnnounceService.parseVoiceCallAction("where is my laptop"))
    }
}
