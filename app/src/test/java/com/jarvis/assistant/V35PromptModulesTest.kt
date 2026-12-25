package com.jarvis.assistant

import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.tools.CyberGuardianHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V35PromptModulesTest {

    @Test
    fun cyberGuardianDetectsPhishingAndFakeStockTips() {
        val high = CyberGuardianHelper.evaluate(
            "Join Telegram VIP sure shot jackpot call! Guaranteed return https://bit.ly/fake"
        )
        assertEquals("high", high.riskLevel)
        assertTrue(high.flags.isNotEmpty())

        val apk = CyberGuardianHelper.evaluate("Download urgent KYC update app.apk from https://evil.xyz/a")
        assertEquals("high", apk.riskLevel)

        val safe = CyberGuardianHelper.evaluate("Meet me at college library at 4 pm")
        assertEquals("low", safe.riskLevel)
    }

    @Test
    fun watchlistMemoryCategoryResolvesCleanly() {
        assertEquals(
            JarvisMemoryStore.MemoryCategory.WATCHLIST,
            JarvisMemoryStore.MemoryCategory.fromRaw("watchlist")
        )
    }
}
