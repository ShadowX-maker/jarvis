package com.jarvis.assistant

import com.jarvis.assistant.core.governor.adapters.OpenAiCompatibleAdapter
import com.jarvis.assistant.core.governor.engine.ContextSlidingWindow
import com.jarvis.assistant.core.governor.engine.DynamicProviderSelector
import com.jarvis.assistant.core.governor.engine.LocalIntentRouter
import com.jarvis.assistant.core.governor.engine.SmartResponseCache
import com.jarvis.assistant.core.governor.engine.ToolSchemaPruner
import com.jarvis.assistant.core.governor.registry.AdapterType
import com.jarvis.assistant.core.governor.registry.ApiProviderConfig
import com.jarvis.assistant.core.governor.registry.CacheDomain
import com.jarvis.assistant.core.governor.registry.CostTier
import com.jarvis.assistant.core.governor.registry.ProviderCapability
import com.jarvis.assistant.core.governor.registry.ProviderUsageStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiGovernorTest {

    @Test
    fun dynamicSelector_ranksByCostTierThenQuotaThenPriority_andSkipsCooldownOrExhausted() {
        val now = 1_000_000L
        val freeBusy = ApiProviderConfig(
            id = "groq", displayName = "Groq", adapterType = AdapterType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.groq.com/openai", modelName = "m1", apiKeyAlias = "k1",
            capabilities = setOf(ProviderCapability.GENERAL_CHAT),
            costTier = CostTier.FREE_CLOUD, priority = 10, dailySoftLimitRequests = 100
        )
        val freeFresh = freeBusy.copy(id = "nvidia_nim", displayName = "NVIDIA NIM", priority = 20)
        val lowCost = freeBusy.copy(id = "deepseek", displayName = "DeepSeek", costTier = CostTier.LOW_COST, priority = 1)
        val cooling = freeBusy.copy(id = "openrouter", displayName = "OpenRouter", priority = 5)
        val exhausted = freeBusy.copy(id = "together", displayName = "Together", priority = 2)

        val stats = mapOf(
            "groq" to ProviderUsageStats("groq", "d", todayRequests = 85), // 85% -> WARN_80
            "nvidia_nim" to ProviderUsageStats("nvidia_nim", "d", todayRequests = 10), // 90% remaining!
            "deepseek" to ProviderUsageStats("deepseek", "d", todayRequests = 0),
            "openrouter" to ProviderUsageStats("openrouter", "d", todayRequests = 0, cooldownUntilMs = now + 30_000L),
            "together" to ProviderUsageStats("together", "d", todayRequests = 100)
        )

        val ranked = DynamicProviderSelector.selectCandidates(
            providers = listOf(freeBusy, freeFresh, lowCost, cooling, exhausted),
            usageById = stats,
            requiredCapability = ProviderCapability.GENERAL_CHAT,
            requestedMaxTokens = 700,
            nowMs = now
        )

        assertEquals(listOf("nvidia_nim", "groq", "deepseek"), ranked.map { it.config.id })
        val groqRank = ranked.first { it.config.id == "groq" }
        assertTrue(groqRank.highQuotaGuardActive)
        assertTrue(groqRank.effectiveMaxOutputTokens < 700)
    }

    @Test
    fun smartCache_normalizesKeysAndDoublesTtlOnHighQuota() {
        val k1 = SmartResponseCache.buildCacheKey("Weather in Vadodara?!", CacheDomain.WEATHER)
        val k2 = SmartResponseCache.buildCacheKey("  weather in vadodara ", CacheDomain.WEATHER)
        assertEquals(k1, k2)
        assertEquals(20 * 60_000L, SmartResponseCache.computeEffectiveTtlMs(CacheDomain.WEATHER, false))
        assertEquals(40 * 60_000L, SmartResponseCache.computeEffectiveTtlMs(CacheDomain.WEATHER, true))
        assertEquals(CacheDomain.STOCKS, SmartResponseCache.inferDomain("NIFTY 50 stock price today"))
        assertEquals(CacheDomain.NEWS, SmartResponseCache.inferDomain("latest tech news"))
    }

    @Test
    fun toolSchemaPruner_andSlidingWindow_reduceTokens() {
        val tools = ToolSchemaPruner.prune("Find my OSINT PDF and send on WhatsApp")
        assertTrue(tools.size in 3..6)
        assertTrue(tools.contains("find_local_file"))
        assertTrue(tools.contains("find_and_send_whatsapp"))

        val turns = (1..12).map { "User: message $it" }
        val win = ContextSlidingWindow.slice(turns, maxTurns = 5)
        assertEquals(5, win.activeTurns.size)
        assertEquals(7, win.droppedTurnCount)
        assertTrue(win.olderContextAvailable)
    }

    @Test
    fun localIntentRouter_classifiesTier0Commands() {
        assertEquals(LocalIntentRouter.LocalKind.LOCK_PHONE, LocalIntentRouter.classify("Friday phone lock kar do"))
        assertEquals(LocalIntentRouter.LocalKind.BATTERY, LocalIntentRouter.classify("battery kitni hai"))
        assertEquals(LocalIntentRouter.LocalKind.TIME_DATE, LocalIntentRouter.classify("kitne baje hain"))
        assertEquals(LocalIntentRouter.LocalKind.MUSIC_CONTROL, LocalIntentRouter.classify("sportify dedh minute pe le lo"))
        assertEquals(LocalIntentRouter.LocalKind.FILE_SEARCH, LocalIntentRouter.classify("find my resume pdf"))
        assertEquals(LocalIntentRouter.LocalKind.RIDE_PREP, LocalIntentRouter.classify("book rapido to SVGU"))
        assertEquals(LocalIntentRouter.LocalKind.NONE, LocalIntentRouter.classify("explain quantum entanglement"))
    }

    @Test
    fun openAiCompatibleAdapter_buildsCorrectEndpoints() {
        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            OpenAiCompatibleAdapter.buildChatCompletionsUrl("https://api.groq.com/openai")
        )
        assertEquals(
            "https://integrate.api.nvidia.com/v1/chat/completions",
            OpenAiCompatibleAdapter.buildChatCompletionsUrl("https://integrate.api.nvidia.com")
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            OpenAiCompatibleAdapter.buildChatCompletionsUrl("https://api.deepseek.com/v1")
        )
        assertFalse(OpenAiCompatibleAdapter.buildChatCompletionsUrl("https://api.example.com/v1/chat/completions").contains("/v1/v1"))
    }
}
