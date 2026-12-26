package com.jarvis.assistant

import com.jarvis.assistant.data.JarvisConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveModelFallbackTest {

    @Test
    fun resolveInitialLiveModel_handlesAutoAndExplicitModels() {
        assertEquals(JarvisConstants.GEMINI_MODEL, JarvisConstants.resolveInitialLiveModel("auto"))
        assertEquals(JarvisConstants.GEMINI_MODEL, JarvisConstants.resolveInitialLiveModel(null))
        assertEquals(
            JarvisConstants.GEMINI_MODEL_3_1_LIVE,
            JarvisConstants.resolveInitialLiveModel(JarvisConstants.GEMINI_MODEL_3_1_LIVE)
        )
        assertEquals(
            JarvisConstants.GEMINI_MODEL_2_5_NATIVE_AUDIO,
            JarvisConstants.resolveInitialLiveModel(JarvisConstants.GEMINI_MODEL_2_5_NATIVE_AUDIO)
        )
        assertEquals(JarvisConstants.GEMINI_MODEL, JarvisConstants.resolveInitialLiveModel("models/fake"))
    }

    @Test
    fun nextFallbackModel_followsPriorityChainAndStopsWhenExhausted() {
        val firstFallback = JarvisConstants.nextFallbackModel(
            currentModel = JarvisConstants.GEMINI_MODEL,
            exhaustedModels = emptySet(),
            autoFallbackEnabled = true
        )
        assertEquals(JarvisConstants.GEMINI_MODEL_4_LIVE, firstFallback)

        val secondFallback = JarvisConstants.nextFallbackModel(
            currentModel = JarvisConstants.GEMINI_MODEL_4_LIVE,
            exhaustedModels = setOf(JarvisConstants.GEMINI_MODEL),
            autoFallbackEnabled = true
        )
        assertEquals(JarvisConstants.GEMINI_MODEL_3_8_LIVE, secondFallback)

        val thirdFallback = JarvisConstants.nextFallbackModel(
            currentModel = JarvisConstants.GEMINI_MODEL_3_8_LIVE,
            exhaustedModels = setOf(JarvisConstants.GEMINI_MODEL, JarvisConstants.GEMINI_MODEL_4_LIVE),
            autoFallbackEnabled = true
        )
        assertEquals(JarvisConstants.GEMINI_MODEL_3_1_LIVE, thirdFallback)

        val fourthFallback = JarvisConstants.nextFallbackModel(
            currentModel = JarvisConstants.GEMINI_MODEL_3_1_LIVE,
            exhaustedModels = setOf(
                JarvisConstants.GEMINI_MODEL,
                JarvisConstants.GEMINI_MODEL_4_LIVE,
                JarvisConstants.GEMINI_MODEL_3_8_LIVE
            ),
            autoFallbackEnabled = true
        )
        assertEquals(JarvisConstants.GEMINI_MODEL_2_5_NATIVE_AUDIO, fourthFallback)

        val noneLeft = JarvisConstants.nextFallbackModel(
            currentModel = JarvisConstants.GEMINI_MODEL_2_5_NATIVE_AUDIO,
            exhaustedModels = setOf(
                JarvisConstants.GEMINI_MODEL,
                JarvisConstants.GEMINI_MODEL_4_LIVE,
                JarvisConstants.GEMINI_MODEL_3_8_LIVE,
                JarvisConstants.GEMINI_MODEL_3_1_LIVE
            ),
            autoFallbackEnabled = true
        )
        assertNull(noneLeft)
    }

    @Test
    fun nextFallbackModel_respectsDisabledFlagAndWrapsFromPinnedModel() {
        assertNull(
            JarvisConstants.nextFallbackModel(
                currentModel = JarvisConstants.GEMINI_MODEL,
                exhaustedModels = emptySet(),
                autoFallbackEnabled = false
            )
        )
        // If user pinned 2.5 Audio and it hits quota, wrap to Live 1 (first untried).
        assertEquals(
            JarvisConstants.GEMINI_MODEL,
            JarvisConstants.nextFallbackModel(
                currentModel = JarvisConstants.GEMINI_MODEL_2_5_NATIVE_AUDIO,
                exhaustedModels = emptySet(),
                autoFallbackEnabled = true
            )
        )
    }

    @Test
    fun shouldSwitchModelOnError_detectsQuotaAndModelErrors() {
        assertTrue(JarvisConstants.shouldSwitchModelOnError(1011, "Resource has been exhausted"))
        assertTrue(JarvisConstants.shouldSwitchModelOnError(1008, "Model not found"))
        assertTrue(JarvisConstants.shouldSwitchModelOnError(0, "http 429"))
        assertTrue(JarvisConstants.shouldSwitchModelOnError(1008, "Quota exceeded"))
        assertFalse(JarvisConstants.shouldSwitchModelOnError(1000, "session_end"))
        assertFalse(JarvisConstants.shouldSwitchModelOnError(1001, "going away"))
        assertFalse(JarvisConstants.shouldSwitchModelOnError(1006, "network drop"))

        assertTrue(JarvisConstants.isDefiniteQuotaOrMissingModel(1008, "Model not found"))
        assertTrue(JarvisConstants.isDefiniteQuotaOrMissingModel(0, "http 429"))
        assertFalse(JarvisConstants.isDefiniteQuotaOrMissingModel(1011, "Internal error encountered"))

        assertEquals("quota hit", JarvisConstants.formatModelSwitchReason(1011, "RESOURCE_EXHAUSTED"))
        assertEquals("not found", JarvisConstants.formatModelSwitchReason(1008, "models/foo is not found"))
        assertEquals("unsupported", JarvisConstants.formatModelSwitchReason(1008, "not supported for bidiGenerateContent"))
        assertEquals("ws 1011", JarvisConstants.formatModelSwitchReason(1011, ""))
    }
}
