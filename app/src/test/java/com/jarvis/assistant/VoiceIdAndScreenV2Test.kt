package com.jarvis.assistant

import com.jarvis.assistant.accessibility.action.NodeMatcher
import com.jarvis.assistant.accessibility.perception.ScreenDiffEngine
import com.jarvis.assistant.accessibility.perception.VisionGate
import com.jarvis.assistant.core.governor.engine.LocalIntentRouter
import com.jarvis.assistant.security.voiceid.data.VoicePermission
import com.jarvis.assistant.security.voiceid.data.VoiceProfile
import com.jarvis.assistant.security.voiceid.data.VoiceRole
import com.jarvis.assistant.security.voiceid.data.VoiceVerificationResult
import com.jarvis.assistant.security.voiceid.ml.SpeakerEmbeddingEngine
import com.jarvis.assistant.security.voiceid.ml.VoiceIdVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class VoiceIdAndScreenV2Test {

    @Test
    fun speakerEmbeddingAndVerifier_matchSameToneAndEnforceRolePermissions() {
        val sr = SpeakerEmbeddingEngine.SAMPLE_RATE_HZ
        val ownerTone = ShortArray(sr) { i -> (sin(2.0 * PI * 140.0 * i / sr) * 14_000).toInt().toShort() }
        val otherTone = ShortArray(sr) { i -> (sin(2.0 * PI * 380.0 * i / sr) * 14_000).toInt().toShort() }

        val ownerEmb = SpeakerEmbeddingEngine.extractEmbedding(ownerTone)
        val otherEmb = SpeakerEmbeddingEngine.extractEmbedding(otherTone)
        val centroid = SpeakerEmbeddingEngine.computeCentroid(listOf(ownerEmb, ownerEmb))

        val owner = VoiceProfile("owner", "Boss", VoiceRole.OWNER, listOf(centroid))
        val family = VoiceProfile("fam", "Mummy", VoiceRole.FAMILY, listOf(otherEmb))

        val hit = VoiceIdVerifier.verify(ownerEmb, listOf(owner, family), voiceIdEnabled = true, globalThreshold = 0.72f)
        assertTrue(hit is VoiceVerificationResult.Matched)
        assertEquals("Boss", (hit as VoiceVerificationResult.Matched).profile.displayName)
        assertTrue(VoiceIdVerifier.isPermissionAllowed(owner, VoicePermission.DEVICE_LOCK_UNLOCK))
        assertFalse(VoiceIdVerifier.isPermissionAllowed(family, VoicePermission.DEVICE_LOCK_UNLOCK))
        assertTrue(VoiceIdVerifier.isPermissionAllowed(family, VoicePermission.MUSIC_MEDIA_CONTROL))
        assertEquals(
            VoicePermission.DEVICE_LOCK_UNLOCK,
            LocalIntentRouter.requiredVoicePermission(LocalIntentRouter.LocalKind.LOCK_PHONE)
        )
    }

    @Test
    fun screenDiffEngine_emitsUnchangedDeltaAndFull() {
        val a = ScreenDiffEngine.CompactElement(1, "BTN", "Home", "bottom-left", "click")
        val b = ScreenDiffEngine.CompactElement(2, "INPUT", "Search", "top-center", "edit")
        val c = ScreenDiffEngine.CompactElement(3, "TEXT", "Inbox", "top-left", "")
        val d = ScreenDiffEngine.CompactElement(4, "BTN", "New", "bottom-right", "click")
        val prev = listOf(a, b, c, d)

        val unchanged = ScreenDiffEngine.computeDiff("pkg", "sig1", prev, "pkg", "sig1", prev)
        assertEquals("UNCHANGED", unchanged.mode)
        assertEquals("SCREEN_UNCHANGED", unchanged.text)

        val e = ScreenDiffEngine.CompactElement(5, "TEXT", "1 unread", "center", "")
        val delta = ScreenDiffEngine.computeDiff("pkg", "sig1", prev, "pkg", "sig2", prev + e)
        assertEquals("DELTA", delta.mode)
        assertTrue(delta.text.contains("+ADD:"))

        val full = ScreenDiffEngine.computeDiff("pkg1", "sig1", prev, "pkg2", "sig3", listOf(a))
        assertEquals("FULL", full.mode)
    }

    @Test
    fun visionGate_blocksRedundantCallsAndEscalatesWhenNeeded() {
        assertFalse(VisionGate.evaluate(10, 0, "tap send").allowVision)
        val visual = VisionGate.evaluate(12, 0, "describe the chart image")
        assertTrue(visual.allowVision)
        assertEquals(1024, visual.maxDimensionPx)
        val sparse = VisionGate.evaluate(1, 0, "what is here")
        assertTrue(sparse.allowVision)
        assertEquals(768, sparse.maxDimensionPx)
    }

    @Test
    fun nodeMatcher_relocatesShiftedElementByFuzzyLabelAndRole() {
        val candidates = listOf(
            NodeMatcher.MatchCandidate(2, "Cancel", "button"),
            NodeMatcher.MatchCandidate(5, "Send Message", "button")
        )
        val match = NodeMatcher.findBest(expectedIndex = 4, expectedLabel = "Send Mesage", expectedRole = "button", candidates = candidates)
        assertNotNull(match.candidate)
        assertEquals(5, match.candidate?.index)
    }
}
