package com.jarvis.assistant

import com.jarvis.assistant.data.RecentConversationStore
import com.jarvis.assistant.data.RecentConversationStore.ChatTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentConversationStoreTest {

    @Test
    fun formatRelativeAge_formatsSecondsMinutesHoursDays() {
        assertEquals("just now", RecentConversationStore.formatRelativeAge(25_000L))
        assertEquals("15m ago", RecentConversationStore.formatRelativeAge(15 * 60_000L))
        assertEquals("3h ago", RecentConversationStore.formatRelativeAge(3 * 3_600_000L))
        assertEquals("2d ago", RecentConversationStore.formatRelativeAge(49 * 3_600_000L))
    }

    @Test
    fun pruneTurns_dropsExpiredAndCapsCount() {
        val now = 100 * 3_600_000L
        val turns = listOf(
            ChatTurn("old turn", "reply", now - (49 * 3_600_000L)),
            ChatTurn("t1", "r1", now - (30 * 60_000L)),
            ChatTurn("t2", "r2", now - (15 * 60_000L)),
            ChatTurn("t3", "r3", now - (2 * 60_000L))
        )
        val pruned = RecentConversationStore.pruneTurns(turns, nowMs = now, maxTurns = 2)
        assertEquals(2, pruned.size)
        assertEquals("t2", pruned[0].userText)
        assertEquals("t3", pruned[1].userText)
    }

    @Test
    fun filterTurns_supportsMinutesAgoAndKeywordSearch() {
        val now = 10 * 3_600_000L
        val turns = listOf(
            ChatTurn("blue hoodie vs black jacket", "Black jacket looks sharper", now - (15 * 60_000L)),
            ChatTurn("cricket score", "India is batting", now - (120 * 60_000L)),
            ChatTurn("set alarm for 6 am", "Done", now - (5 * 60_000L))
        )
        val recent30 = RecentConversationStore.filterTurns(turns, now, maxMinutesAgo = 30)
        assertEquals(2, recent30.size)

        val hoodieMatch = RecentConversationStore.filterTurns(turns, now, query = "hoodie")
        assertEquals(1, hoodieMatch.size)
        assertTrue(hoodieMatch[0].assistantText.contains("Black jacket"))
    }

    @Test
    fun formatForPrompt_includesRelativeAgeAndBothSpeakers() {
        val now = 10 * 3_600_000L
        val turns = listOf(
            ChatTurn("blue hoodie vs black jacket", "Black jacket looks sharper", now - (15 * 60_000L))
        )
        val lines = RecentConversationStore.formatForPrompt(turns, now)
        assertEquals(
            "[15m ago] Boss: blue hoodie vs black jacket | Friday: Black jacket looks sharper",
            lines[0]
        )
    }
}
