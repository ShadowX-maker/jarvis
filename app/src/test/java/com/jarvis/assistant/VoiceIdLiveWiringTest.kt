package com.jarvis.assistant

import com.jarvis.assistant.security.voiceid.data.VoiceProfile
import com.jarvis.assistant.security.voiceid.data.VoiceRole
import com.jarvis.assistant.security.voiceid.data.VoiceVerificationResult
import com.jarvis.assistant.security.voiceid.ml.ActiveSpeakerGate
import com.jarvis.assistant.security.voiceid.ml.AdaptiveVoiceProfileRefiner
import com.jarvis.assistant.security.voiceid.ml.VoiceIdVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class VoiceIdLiveWiringTest {

    @Test
    fun activeSpeakerGate_blocksRejectedSpeakerOnSensitiveTool() {
        val decision = ActiveSpeakerGate.evaluate(
            toolName = "send_whatsapp_message",
            voiceIdEnabled = true,
            hasEnrolledProfiles = true,
            lastResult = VoiceVerificationResult.Rejected(0.41f, "Boss"),
            ageMs = 1_000L
        )
        assertFalse(decision.allowed)
        assertNotNull(decision.denialReason)
    }

    @Test
    fun activeSpeakerGate_allowsVerifiedOwnerOnSensitiveTool() {
        val owner = VoiceProfile(
            id = "owner_1",
            displayName = "Boss",
            role = VoiceRole.OWNER,
            embeddingVectors = listOf(floatArrayOf(1f, 0f, 0f))
        )
        val decision = ActiveSpeakerGate.evaluate(
            toolName = "lock_phone",
            voiceIdEnabled = true,
            hasEnrolledProfiles = true,
            lastResult = VoiceVerificationResult.Matched(owner, 0.91f, 0.4f),
            ageMs = 500L
        )
        assertTrue(decision.allowed)
    }

    @Test
    fun adaptiveRefiner_onlyUpdatesHighConfidenceAndRenormalizes() {
        val base = floatArrayOf(1f, 0f, 0f, 0f)
        val drift = floatArrayOf(0.8f, 0.6f, 0f, 0f)

        assertNull(AdaptiveVoiceProfileRefiner.refineCentroid(base, drift, confidence = 0.70f))

        val refined = AdaptiveVoiceProfileRefiner.refineCentroid(base, drift, confidence = 0.90f)
        assertNotNull(refined)
        val norm = sqrt(refined!!.sumOf { (it * it).toDouble() })
        assertEquals(1.0, norm, 1e-4)
        assertTrue(refined[1] > 0f)
    }

    @Test
    fun voiceIdVerifier_matchesCloseAndRejectsOrthogonal() {
        val owner = VoiceProfile(
            id = "owner_1",
            displayName = "Boss",
            role = VoiceRole.OWNER,
            embeddingVectors = listOf(floatArrayOf(1f, 0f, 0f, 0f)),
            similarityThreshold = 0.72f
        )
        val ok = VoiceIdVerifier.verify(floatArrayOf(0.95f, 0.31f, 0f, 0f), listOf(owner), voiceIdEnabled = true)
        assertTrue(ok is VoiceVerificationResult.Matched)

        val bad = VoiceIdVerifier.verify(floatArrayOf(0f, 1f, 0f, 0f), listOf(owner), voiceIdEnabled = true)
        assertTrue(bad is VoiceVerificationResult.Rejected)
    }
}
