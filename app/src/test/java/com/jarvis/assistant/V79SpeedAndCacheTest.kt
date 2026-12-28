package com.jarvis.assistant

import com.jarvis.assistant.core.governor.engine.ContextSlidingWindow
import com.jarvis.assistant.core.governor.engine.SmartResponseCache
import com.jarvis.assistant.core.governor.engine.ToolSchemaPruner
import com.jarvis.assistant.core.governor.registry.CacheDomain
import com.jarvis.assistant.live.LiveVoiceSession
import com.jarvis.assistant.live.ToolDeclarations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V79SpeedAndCacheTest {

    @Test
    fun toolDeclarations_prunesAndCompactsDescriptions() {
        val full = ToolDeclarations.buildFunctionDeclarations()
        val pruned = ToolDeclarations.buildFunctionDeclarations(setOf("get_current_time", "lock_phone"))
        assertEquals(2, pruned.size())
        assertTrue(full.size() >= 100)

        val longDesc = "This is the first concise sentence. Here is a very long extra filler sentence that wastes precious setup tokens on every call."
        val compact = ToolDeclarations.compactDescription(longDesc, 60)
        assertEquals("This is the first concise sentence.", compact)
    }

    @Test
    fun contextSlidingWindow_capsTurnsAndFlagsOlderContext() {
        val turns = (1..10).map { "User: turn $it " + "x".repeat(400) }
        val win = ContextSlidingWindow.slice(turns, maxTurns = 6, maxCharsPerTurn = 320)
        assertEquals(6, win.activeTurns.size)
        assertEquals(4, win.droppedTurnCount)
        assertTrue(win.olderContextAvailable)
        assertTrue(win.activeTurns.all { it.length <= 320 })
        assertTrue(win.activeTurns.last().startsWith("User: turn 10"))
    }

    @Test
    fun liveVoiceSession_exponentialBackoffIncreasesSafely() {
        assertEquals(400L, LiveVoiceSession.computeReconnectBackoffMs(1))
        assertEquals(1_000L, LiveVoiceSession.computeReconnectBackoffMs(2))
        assertEquals(2_000L, LiveVoiceSession.computeReconnectBackoffMs(3))
        assertEquals(2_000L, LiveVoiceSession.computeReconnectBackoffMs(9))
    }

    @Test
    fun smartResponseCache_normalizesKeysAndInfersDomains() {
        val k1 = SmartResponseCache.buildCacheKey("What's NIFTY 50 price?", CacheDomain.STOCKS)
        val k2 = SmartResponseCache.buildCacheKey("whats  nifty 50 price", CacheDomain.STOCKS)
        assertEquals(k1, k2)
        assertEquals(CacheDomain.WEATHER, SmartResponseCache.inferDomain("Aaj ka mausam kaisa hai"))
        assertEquals(CacheDomain.STOCKS, SmartResponseCache.inferDomain("Nifty 50 stock price"))
        assertEquals(CacheDomain.NEWS, SmartResponseCache.inferDomain("Latest cyber security news"))
    }

    @Test
    fun toolSchemaPruner_selectsRelevantDomainToolsWithinCap() {
        val tools = ToolSchemaPruner.prune("Spotify song thoda aage karo", maxTools = 4)
        assertTrue(tools.size in 1..4)
        assertTrue(tools.contains("control_music"))
        assertFalse(tools.contains("prepare_ride"))
    }
}
