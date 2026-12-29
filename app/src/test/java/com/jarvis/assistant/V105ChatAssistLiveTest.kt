package com.jarvis.assistant

import com.jarvis.assistant.core.chat.ChatMessage
import com.jarvis.assistant.core.chat.ChatModality
import com.jarvis.assistant.core.chat.ChatRole
import com.jarvis.assistant.live.GeminiLiveMultimodalSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V105ChatAssistLiveTest {

    @Test
    fun chatMessageSupportsUnifiedModalities() {
        val m1 = ChatMessage(role = ChatRole.USER, modality = ChatModality.TEXT, text = "Hey Friday")
        val m2 = ChatMessage(role = ChatRole.ASSISTANT, modality = ChatModality.VOICE, text = "Yes Boss", toolSummary = "Checked Swiggy")
        assertEquals(ChatRole.USER, m1.role)
        assertEquals(ChatModality.VOICE, m2.modality)
        assertEquals("Checked Swiggy", m2.toolSummary)
    }

    @Test
    fun geminiLiveMultimodalSessionHandlesPacingBargeInAndSafetyPause() {
        GeminiLiveMultimodalSession.stop()
        GeminiLiveMultimodalSession.start(GeminiLiveMultimodalSession.FeedMode.CAMERA_LIVE)
        assertTrue(GeminiLiveMultimodalSession.state.value.active)
        assertTrue(GeminiLiveMultimodalSession.shouldSendFrame(nowMs = 10_000L, contentChanged = false))

        GeminiLiveMultimodalSession.markFrameSent(10_000L)
        assertFalse(GeminiLiveMultimodalSession.shouldSendFrame(nowMs = 10_300L, contentChanged = true))
        assertTrue(GeminiLiveMultimodalSession.shouldSendFrame(nowMs = 10_600L, contentChanged = true))
        assertFalse(GeminiLiveMultimodalSession.shouldSendFrame(nowMs = 10_600L, contentChanged = false))
        assertTrue(GeminiLiveMultimodalSession.shouldSendFrame(nowMs = 11_100L, contentChanged = false))

        // Safety gate pauses frame transmission for BlockedApps / screen off
        GeminiLiveMultimodalSession.onSafetyGate(screenOn = true, isBlockedAppForeground = true)
        assertFalse(GeminiLiveMultimodalSession.shouldSendFrame(nowMs = 20_000L, contentChanged = true))

        GeminiLiveMultimodalSession.onSafetyGate(screenOn = false, isBlockedAppForeground = false)
        assertFalse(GeminiLiveMultimodalSession.shouldSendFrame(nowMs = 25_000L, contentChanged = true))

        // Barge-in immediately clears speaking state
        GeminiLiveMultimodalSession.setSpeaking(true)
        assertTrue(GeminiLiveMultimodalSession.state.value.speaking)
        GeminiLiveMultimodalSession.onBargeIn()
        assertFalse(GeminiLiveMultimodalSession.state.value.speaking)

        GeminiLiveMultimodalSession.stop()
        assertFalse(GeminiLiveMultimodalSession.state.value.active)
    }
}
