package com.jarvis.assistant

import com.jarvis.assistant.accessibility.action.NodeMatcher
import com.jarvis.assistant.core.governor.engine.LocalIntentRouter
import com.jarvis.assistant.security.voiceid.data.VoicePermission
import com.jarvis.assistant.security.voiceid.data.VoiceProfile
import com.jarvis.assistant.security.voiceid.data.VoiceRole
import com.jarvis.assistant.security.voiceid.data.VoiceVerificationResult
import com.jarvis.assistant.security.voiceid.ml.ActiveSpeakerGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V80AutomationAndVoiceGateTest {

    @Test
    fun activeSpeakerGate_blocksUnknownAndRestrictedFamilyVoices() {
        val familyProfile = VoiceProfile(
            id = "mom",
            displayName = "Mummy",
            role = VoiceRole.FAMILY,
            embeddingVectors = listOf(floatArrayOf(1f, 0f)),
            allowedPermissions = setOf(VoicePermission.MUSIC_MEDIA_CONTROL)
        )
        val ownerProfile = VoiceProfile(
            id = "boss",
            displayName = "Boss",
            role = VoiceRole.OWNER,
            embeddingVectors = listOf(floatArrayOf(0f, 1f)),
            allowedPermissions = VoicePermission.values().toSet()
        )

        // Disabled -> always allowed
        assertTrue(ActiveSpeakerGate.evaluate("lock_phone", false, true, VoiceVerificationResult.Rejected(0.2f, "Boss"), 100L).allowed)

        // Unknown rejected voice -> blocked on sensitive tools (0 tokens!)
        val rejected = ActiveSpeakerGate.evaluate("send_whatsapp_message", true, true, VoiceVerificationResult.Rejected(0.3f, "Boss"), 500L)
        assertFalse(rejected.allowed)
        assertNotNull(rejected.denialReason)

        // Family voice allowed music, blocked lock_phone
        assertTrue(ActiveSpeakerGate.evaluate("control_music", true, true, VoiceVerificationResult.Matched(familyProfile, 0.85f), 500L).allowed)
        assertFalse(ActiveSpeakerGate.evaluate("lock_phone", true, true, VoiceVerificationResult.Matched(familyProfile, 0.85f), 500L).allowed)

        // Owner allowed everything
        assertTrue(ActiveSpeakerGate.evaluate("lock_phone", true, true, VoiceVerificationResult.Matched(ownerProfile, 0.9f), 500L).allowed)

        // Expired speaker sample -> bypassed safely (e.g. manual tap)
        assertTrue(ActiveSpeakerGate.evaluate("lock_phone", true, true, VoiceVerificationResult.Rejected(0.2f, "Boss"), 60_000L).allowed)
    }

    @Test
    fun localIntentRouter_classifiesScreenMacrosZeroToken() {
        assertEquals(LocalIntentRouter.LocalKind.SCREEN_MACRO, LocalIntentRouter.classify("go back"))
        assertEquals(LocalIntentRouter.LocalKind.SCREEN_MACRO, LocalIntentRouter.classify("peeche jao"))
        assertEquals(LocalIntentRouter.LocalKind.SCREEN_MACRO, LocalIntentRouter.classify("scroll bottom"))
        assertEquals(LocalIntentRouter.LocalKind.SCREEN_MACRO, LocalIntentRouter.classify("dismiss popup"))
        assertNull(LocalIntentRouter.requiredVoicePermission(LocalIntentRouter.LocalKind.SCREEN_MACRO))
    }

    @Test
    fun nodeMatcher_relocatesShiftedElementLocally() {
        val candidates = listOf(
            NodeMatcher.MatchCandidate(0, "Dismiss Banner", "button"),
            NodeMatcher.MatchCandidate(1, "Send Message", "button"),
            NodeMatcher.MatchCandidate(2, "Attach File", "button")
        )
        // Banner pushed Send from index 0 to index 1
        val hit = NodeMatcher.findBest(expectedIndex = 0, expectedLabel = "Send Message", expectedRole = "button", candidates = candidates)
        assertNotNull(hit.candidate)
        assertEquals(1, hit.candidate!!.index)
        assertTrue(hit.confidence >= 0.7f)
    }
}
