package com.jarvis.assistant

import com.jarvis.assistant.core.governor.engine.ToolSchemaPruner
import com.jarvis.assistant.live.LiveVoiceSession
import com.jarvis.assistant.live.ToolDeclarations
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V82FinalPolishTest {

    @Test
    fun toolSchemaPruner_supportsSentryAgenticWeatherAndDrivingSubset() {
        val sentry = ToolSchemaPruner.prune("phone ka dhyaan rakhna koi chhuye nahi sentry guard")
        assertTrue(sentry.contains("arm_sentry_guard"))
        assertTrue(sentry.contains("disarm_sentry_guard"))

        val weather = ToolSchemaPruner.prune("aaj ka mausam aur rain chance kya hai")
        assertTrue(weather.contains("get_weather"))

        val agentic = ToolSchemaPruner.prune("plan multi step aur phir execute karo")
        assertTrue(agentic.contains("run_agentic_goal"))

        // Compact Driving Mode toolset must stay lean (<= 30 tools) and exclude risky/noisy UI tools
        val driving = ToolSchemaPruner.DRIVING_SAFE_TOOLS
        assertTrue(driving.size <= 30)
        assertTrue(driving.contains("control_music"))
        assertTrue(driving.contains("open_maps_directions"))
        assertTrue(driving.contains("lock_phone"))
        assertFalse(driving.contains("tap"))
        assertFalse(driving.contains("type_text"))
        assertFalse(driving.contains("unlock_phone"))

        // Every driving-safe tool must exist in ToolDeclarations
        val declared = ToolDeclarations.buildFunctionDeclarations(driving)
        assertTrue(declared.size() == driving.size)
    }

    @Test
    fun liveVoiceSession_classifiesParallelSafeToolsProperly() {
        assertTrue(LiveVoiceSession.isParallelSafeTool("get_weather"))
        assertTrue(LiveVoiceSession.isParallelSafeTool("get_current_time"))
        assertTrue(LiveVoiceSession.isParallelSafeTool("tavily_search"))
        assertTrue(LiveVoiceSession.isParallelSafeTool("find_local_file"))
        assertTrue(LiveVoiceSession.isParallelSafeTool("gmail_read"))

        // UI automation and mutating actions must stay strictly sequential
        assertFalse(LiveVoiceSession.isParallelSafeTool("tap"))
        assertFalse(LiveVoiceSession.isParallelSafeTool("type_text"))
        assertFalse(LiveVoiceSession.isParallelSafeTool("send_whatsapp_message"))
        assertFalse(LiveVoiceSession.isParallelSafeTool("lock_phone"))
        assertFalse(LiveVoiceSession.isParallelSafeTool("delete_alarm"))
    }
}
