package com.jarvis.assistant

import com.google.gson.JsonObject
import com.jarvis.assistant.tools.GoalChainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalChainerTest {

    @Test
    fun blocksSensitiveToolsInsideChain() {
        val steps = listOf(
            GoalChainer.ChainStep("get_current_time", JsonObject()),
            GoalChainer.ChainStep("call_contact", JsonObject()),
            GoalChainer.ChainStep("send_whatsapp_message", JsonObject())
        )
        val res = GoalChainer.runChain("test", steps) { tool, _ ->
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "ran $tool")
            }
        }
        assertTrue(res.get("ok").asBoolean)
        assertEquals(1, res.get("succeeded").asInt)
        assertEquals(2, res.get("blocked_for_confirmation").asInt)
    }

    @Test
    fun presetStudySetupExists() {
        val steps = GoalChainer.presetSteps("study setup")
        assertTrue(!steps.isNullOrEmpty())
        assertEquals("start_focus_mode", steps!!.first().tool)
    }

    @Test
    fun unknownPresetFailsGracefully() {
        val res = GoalChainer.runChain("fly_to_mars", null) { _, _ -> JsonObject() }
        assertFalse(res.get("ok").asBoolean)
        assertEquals("unknown_goal_preset", res.get("error").asString)
    }
}
