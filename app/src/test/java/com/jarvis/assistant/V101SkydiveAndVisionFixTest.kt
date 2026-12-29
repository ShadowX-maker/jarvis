package com.jarvis.assistant

import com.jarvis.assistant.accessibility.action.SpeculativeActionRunner
import com.jarvis.assistant.accessibility.perception.DiffStallEscalator
import com.jarvis.assistant.core.agentic.CrossAppTaskState
import com.jarvis.assistant.live.LiveSessionPersistence
import com.jarvis.assistant.tools.LensVisionHelper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V101SkydiveAndVisionFixTest {

    @Test
    fun diffStallEscalatorEscalatesAfterTwoStallsAndCapsAtThree() {
        val esc = DiffStallEscalator(stallThreshold = 2, maxVisionEscalations = 3)
        assertEquals(DiffStallEscalator.StallDecision.CONTINUE_LOCAL, esc.recordOutcome(unchanged = true))
        assertEquals(DiffStallEscalator.StallDecision.ESCALATE_VISION, esc.recordOutcome(unchanged = true))
        assertEquals(1, esc.visionEscalationsUsed)

        // Reset streak when UI moves
        assertEquals(DiffStallEscalator.StallDecision.CONTINUE_LOCAL, esc.recordOutcome(unchanged = false))
        assertEquals(0, esc.consecutiveStalls)

        esc.recordOutcome(true)
        assertEquals(DiffStallEscalator.StallDecision.ESCALATE_VISION, esc.recordOutcome(true))
        esc.recordOutcome(true)
        assertEquals(DiffStallEscalator.StallDecision.ESCALATE_VISION, esc.recordOutcome(true))
        esc.recordOutcome(true)
        assertEquals(DiffStallEscalator.StallDecision.ABORT_CAP_REACHED, esc.recordOutcome(true))
    }

    @Test
    fun speculativeActionRunnerChainsStepsBlocksDestructiveAndEscalatesOnStall() = runBlocking {
        val blocked = SpeculativeActionRunner.runChain(
            goal = "Delete chat",
            steps = listOf(
                SpeculativeActionRunner.ChainStep("tap", "Menu"),
                SpeculativeActionRunner.ChainStep("tap", "Delete")
            ),
            stepExecutor = { true }
        )
        assertFalse(blocked.completed)
        assertTrue(blocked.blockedBySafety)

        val stalled = SpeculativeActionRunner.runChain(
            goal = "Open search",
            steps = listOf(
                SpeculativeActionRunner.ChainStep("tap", "Search"),
                SpeculativeActionRunner.ChainStep("tap", "Input"),
                SpeculativeActionRunner.ChainStep("type", "LoFi")
            ),
            stepExecutor = { true },
            screenUnchangedCheck = { true }
        )
        assertFalse(stalled.completed)
        assertTrue(stalled.needsVisionEscalation)

        val ok = SpeculativeActionRunner.runChain(
            goal = "Open Spotify",
            steps = listOf(
                SpeculativeActionRunner.ChainStep("launch", "Spotify"),
                SpeculativeActionRunner.ChainStep("tap", "Search")
            ),
            stepExecutor = { true },
            screenUnchangedCheck = { false }
        )
        assertTrue(ok.completed)
        assertEquals(2, ok.executedSteps)
    }

    @Test
    fun crossAppTaskStateCapsRingBufferAtEight() {
        var st = CrossAppTaskState(goalId = "g1", currentPackage = "com.chrome")
        repeat(12) { i ->
            st = st.withStep("step_$i")
        }
        assertEquals(8, st.stepHistory.size)
        assertEquals("step_11", st.stepHistory.last())
    }

    @Test
    fun liveSessionPersistencePausesFrameCaptureWhenScreenOff() {
        LiveSessionPersistence.setVoiceSessionActive(true)
        LiveSessionPersistence.onScreenStateChanged(screenOn = true)
        assertTrue(LiveSessionPersistence.canCaptureFrames())

        LiveSessionPersistence.onScreenStateChanged(screenOn = false)
        assertFalse(LiveSessionPersistence.canCaptureFrames())
    }

    @Test
    fun lensVisionHelperUsesCamelCaseInlineDataAndHandlesSafetyFinishReason() {
        val body = LensVisionHelper.buildVisionRequestBody(
            model = "gemini-2.5-flash",
            prompt = "Inspect",
            jpegBase64 = "AAAA",
            includeThinkingConfig = true
        )
        val part = body.getAsJsonArray("contents")[0].asJsonObject
            .getAsJsonArray("parts")[1].asJsonObject
        assertTrue(part.has("inlineData"))
        assertEquals("image/jpeg", part.getAsJsonObject("inlineData").get("mimeType").asString)

        val bodyNoThink = LensVisionHelper.buildVisionRequestBody(
            model = "gemini-2.5-flash",
            prompt = "Inspect",
            jpegBase64 = "AAAA",
            includeThinkingConfig = false
        )
        assertFalse(bodyNoThink.getAsJsonObject("generationConfig").has("thinkingConfig"))

        val safetyJson = """{"candidates":[{"finishReason":"SAFETY","content":{"parts":[]}}]}"""
        val msg = LensVisionHelper.parseGeminiVisionResponse(safetyJson)
        assertNotNull(msg)
        assertTrue(msg!!.contains("SAFETY"))
        assertFalse(LensVisionHelper.VISION_MODELS.contains("gemini-1.5-flash"))
    }
}
