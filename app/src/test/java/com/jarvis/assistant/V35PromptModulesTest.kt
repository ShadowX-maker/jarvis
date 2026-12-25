package com.jarvis.assistant

import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.data.VisualCardStore
import com.jarvis.assistant.tools.CyberGuardianHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V35PromptModulesTest {

    @Test
    fun visualCardSuppressesInDrivingModeAndSanitizesHtml() {
        val shownNormal = VisualCardStore.showCard(
            rawType = "market",
            rawTitle = "<b>NIFTY 50</b> Snapshot",
            rawSubtitle = "Live Index View",
            rawKeyPoints = listOf("Trend: <script>alert(1)</script>Sideways", "Check support zones"),
            rawSourceName = "nseindia.com",
            autoDismissSeconds = 12,
            drivingModeActive = false
        )
        assertTrue(shownNormal)
        val card = VisualCardStore.cardFlow.value
        assertNotNull(card)
        assertEquals("NIFTY 50 Snapshot", card?.title)
        assertFalse(card?.keyPoints?.first().orEmpty().contains("<script>"))

        val shownDriving = VisualCardStore.showCard(
            rawType = "fact",
            rawTitle = "Some Card",
            drivingModeActive = true
        )
        assertFalse(shownDriving)
        assertNull(VisualCardStore.cardFlow.value)
    }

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
