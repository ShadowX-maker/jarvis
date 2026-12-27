package com.jarvis.assistant

import com.jarvis.assistant.tools.LensVisionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LensVisionHelperTest {

    @Test
    fun buildLensPrompt_adaptsToModesAndQuestion() {
        val inspect = LensVisionHelper.buildLensPrompt("Inspect", null)
        assertTrue(inspect.contains("Inspect this image"))

        val schematic = LensVisionHelper.buildLensPrompt("Schematic", "which pin is GND?")
        assertTrue(schematic.contains("circuit board"))
        assertTrue(schematic.contains("which pin is GND?"))

        val ocr = LensVisionHelper.buildLensPrompt("Read Text", null)
        assertTrue(ocr.contains("Extract and clearly organize"))
    }

    @Test
    fun parseGeminiVisionResponse_extractsJoinedPartText() {
        val raw = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    {"text": "This looks like an ESP32 dev board."},
                    {"text": "USB-C port is at the bottom."}
                  ]
                }
              }]
            }
        """.trimIndent()
        assertEquals(
            "This looks like an ESP32 dev board.\nUSB-C port is at the bottom.",
            LensVisionHelper.parseGeminiVisionResponse(raw)
        )
        assertNull(LensVisionHelper.parseGeminiVisionResponse("{}"))
    }

    @Test
    fun parseApiErrorMessage_handles429AndApiMessage() {
        assertTrue(LensVisionHelper.parseApiErrorMessage("", 429).contains("429"))
        assertTrue(
            LensVisionHelper.parseApiErrorMessage(
                """{"error":{"message":"API key invalid"}}""",
                400
            ).contains("API key invalid")
        )
    }

    @Test
    fun buildVisionRequestBody_disablesThinkingOnGemini25AndSkipsThoughtParts() {
        val req25 = LensVisionHelper.buildVisionRequestBody("gemini-2.5-flash", "describe", "AAAA")
        val genCfg25 = req25.getAsJsonObject("generationConfig")
        assertEquals(0, genCfg25.getAsJsonObject("thinkingConfig").get("thinkingBudget").asInt)
        assertEquals(1024, genCfg25.get("maxOutputTokens").asInt)

        val req20 = LensVisionHelper.buildVisionRequestBody("gemini-2.0-flash", "describe", "AAAA")
        assertNull(req20.getAsJsonObject("generationConfig").get("thinkingConfig"))

        val withThought = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    {"text": "internal reasoning...", "thought": true},
                    {"text": "This is a mechanical keyboard."}
                  ]
                }
              }]
            }
        """.trimIndent()
        assertEquals("This is a mechanical keyboard.", LensVisionHelper.parseGeminiVisionResponse(withThought))

        assertTrue(LensVisionHelper.shouldFallbackToNextModel(404, ""))
        assertTrue(LensVisionHelper.shouldFallbackToNextModel(429, ""))
        assertTrue(!LensVisionHelper.shouldFallbackToNextModel(400, """{"error":{"status":"API_KEY_INVALID"}}"""))
    }
}
