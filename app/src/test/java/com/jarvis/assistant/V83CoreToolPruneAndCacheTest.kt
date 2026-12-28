package com.jarvis.assistant

import com.jarvis.assistant.core.governor.engine.SmartResponseCache
import com.jarvis.assistant.core.governor.engine.ToolSchemaPruner
import com.jarvis.assistant.core.governor.registry.CacheDomain
import com.jarvis.assistant.live.ToolDeclarations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V83CoreToolPruneAndCacheTest {

    @Test
    fun coreLiveTools_containsDrivingSetAndAllCoreCapabilities() {
        assertTrue(ToolSchemaPruner.CORE_LIVE_TOOLS.containsAll(ToolSchemaPruner.DRIVING_SAFE_TOOLS))
        val required = listOf(
            "run_agentic_goal", "run_swarm", "gmail_read", "drive_search",
            "find_local_file", "find_and_send_whatsapp", "tavily_search",
            "create_document", "lock_phone", "arm_sentry_guard", "control_music",
            "prepare_ride", "get_weather", "get_current_time", "scan_phishing_url",
            "inspect_screen", "see_screen", "task_done"
        )
        for (name in required) {
            assertTrue("CORE_LIVE_TOOLS missing $name", name in ToolSchemaPruner.CORE_LIVE_TOOLS)
        }
    }

    @Test
    fun coreLiveTools_matchesDeclaredToolsAndReducesPayloadSize() {
        val full = ToolDeclarations.buildFunctionDeclarations(null)
        val pruned = ToolDeclarations.buildFunctionDeclarations(ToolSchemaPruner.CORE_LIVE_TOOLS)
        val declaredNames = (0 until full.size()).map { full[it].asJsonObject.get("name").asString }.toSet()

        // Every tool in CORE_LIVE_TOOLS must exist in ToolDeclarations
        val missing = ToolSchemaPruner.CORE_LIVE_TOOLS.filter { it !in declaredNames }
        assertTrue("Unknown tools in CORE_LIVE_TOOLS: $missing", missing.isEmpty())

        val fullBytes = full.toString().length
        val prunedBytes = pruned.toString().length
        assertTrue(
            "Expected CORE_LIVE_TOOLS payload < 76% of full ($prunedBytes vs $fullBytes)",
            prunedBytes * 100 < fullBytes * 76
        )
    }

    @Test
    fun smartResponseCache_infersAccurateDomainAndTtl() {
        assertEquals(CacheDomain.WEATHER, SmartResponseCache.inferDomain("weather in Ahmedabad"))
        assertEquals(CacheDomain.STOCKS, SmartResponseCache.inferDomain("nifty 50 stock price"))
        assertEquals(CacheDomain.NEWS, SmartResponseCache.inferDomain("latest tech news"))
        assertEquals(CacheDomain.STATIC_FACT, SmartResponseCache.inferDomain("What is quantum computing?"))
        assertEquals(
            CacheDomain.WEATHER.defaultTtlMs * 2L,
            SmartResponseCache.computeEffectiveTtlMs(CacheDomain.WEATHER, doubleTtl = true)
        )
    }
}
