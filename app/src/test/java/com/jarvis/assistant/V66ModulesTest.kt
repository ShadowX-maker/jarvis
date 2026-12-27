package com.jarvis.assistant

import com.jarvis.assistant.agents.swarm.SwarmAgentType
import com.jarvis.assistant.agents.swarm.SwarmTask
import com.jarvis.assistant.agents.swarm.SwarmTaskPlanner
import com.jarvis.assistant.files.FileCategory
import com.jarvis.assistant.files.SmartFileFinder
import com.jarvis.assistant.live.PromptBuilder
import com.jarvis.assistant.rides.RideFareComparisonHelper
import com.jarvis.assistant.rides.RideProvider
import com.jarvis.assistant.security.lock.PatternUnlockEngine
import com.jarvis.assistant.voice.accuracy.CommandIntentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V66ModulesTest {

    @Test
    fun commandIntentParser_fixesPhoneticMistakesAndDurations() {
        assertEquals("spotify", CommandIntentParser.normalize("sportify").lowercase())
        assertEquals("spotify", CommandIntentParser.normalize("spot a pie").lowercase())
        assertEquals("rapido", CommandIntentParser.normalize("repido").lowercase())
        assertEquals("pattern", CommandIntentParser.normalize("patton").lowercase())
        assertEquals("unlock", CommandIntentParser.normalize("unlok").lowercase())

        assertEquals(90_000L, CommandIntentParser.parseDurationMs("dedh minute"))
        assertEquals(90_000L, CommandIntentParser.parseDurationMs("1.5 minute"))
        assertEquals(60_000L, CommandIntentParser.parseDurationMs("ek minute"))
        assertEquals(-15_000L, CommandIntentParser.parseRelativeSeekMs("thoda peeche"))
        assertEquals(15_000L, CommandIntentParser.parseRelativeSeekMs("thoda aage"))
        assertEquals(30_000L, CommandIntentParser.parseRelativeSeekMs("30 second aage"))

        val pause = CommandIntentParser.parse("band kar", musicCurrentlyPlaying = true)
        assertEquals("music_pause", pause.intent)
        assertFalse(pause.requiresConfirmation)

        val ambig = CommandIntentParser.parse("band kar", musicCurrentlyPlaying = false)
        assertEquals("ambiguous_stop", ambig.intent)
        assertTrue(ambig.requiresConfirmation)

        val seek = CommandIntentParser.parse("spotify dedh minute pe le lo")
        assertEquals("music_seek_to", seek.intent)
        assertEquals(90_000L, seek.positionMs)
        assertEquals("com.spotify.music", seek.targetApp)
    }

    @Test
    fun patternUnlockGeometry_returnsValidScreenCoordinates() {
        val pts = PatternUnlockEngine.computePatternPoints(1080, 2400, 0.62f, 0.68f)
        assertEquals(9, pts.size)
        assertTrue(pts[0].x < pts[2].x)
        assertTrue(pts[0].y < pts[6].y)
        pts.forEach { pt ->
            assertTrue(pt.x in 0f..1080f)
            assertTrue(pt.y in 0f..2400f)
        }
        val pin5 = PatternUnlockEngine.computePinDigitPoint('5', 1080, 2400, 0.62f, 0.68f)
        val pin0 = PatternUnlockEngine.computePinDigitPoint('0', 1080, 2400, 0.62f, 0.68f)
        assertNotNull(pin5)
        assertNotNull(pin0)
        assertTrue(pin5!!.y < pin0!!.y)
    }

    @Test
    fun swarmPlanner_validatesDagAndRejectsCycles() {
        val t1 = SwarmTask("t1", "Find PDF", SwarmAgentType.FILE_FINDER)
        val t2 = SwarmTask("t2", "Share WA", SwarmAgentType.WHATSAPP, dependsOn = listOf("t1"))
        val t3 = SwarmTask("t3", "Pause Music", SwarmAgentType.MEDIA)
        assertTrue(SwarmTaskPlanner.isAcyclic(listOf(t1, t2, t3)))

        val c1 = SwarmTask("a", "A", SwarmAgentType.SYSTEM, dependsOn = listOf("b"))
        val c2 = SwarmTask("b", "B", SwarmAgentType.SYSTEM, dependsOn = listOf("a"))
        assertFalse(SwarmTaskPlanner.isAcyclic(listOf(c1, c2)))
    }

    @Test
    fun rideFareExtractor_parsesVisibleInrFaresAndEtas() {
        val sampleLines = listOf(
            "Rapido Bike",
            "4 mins away",
            "₹42",
            "Rapido Auto",
            "6 mins away",
            "₹78"
        )
        val list = RideFareComparisonHelper.extractEstimatesFromTexts(
            RideProvider.RAPIDO,
            sampleLines,
            "rapido://open?drop_name=SVGU"
        )
        assertEquals(2, list.size)
        assertEquals(42, list[0].estimatedFareInr)
        assertEquals("Bike", list[0].vehicleType)
        assertEquals(4, list[0].etaMinutes)
        assertEquals(78, list[1].estimatedFareInr)
    }

    @Test
    fun smartFileFinder_ranksExactCategoryAndRecentHigher() {
        val now = 1_700_000_000_000L
        val exactRecentPdf = SmartFileFinder.scoreMatch(
            name = "OSINT_Notes.pdf",
            parentOrPath = "Documents/College",
            itemCategory = FileCategory.PDF,
            lastModified = now - 3_600_000L,
            query = "OSINT notes",
            requestedCategory = FileCategory.PDF,
            recencyHint = "aaj",
            nowMs = now
        )
        val oldMismatchTxt = SmartFileFinder.scoreMatch(
            name = "random_log.txt",
            parentOrPath = "Downloads",
            itemCategory = FileCategory.TEXT,
            lastModified = now - 20 * 86_400_000L,
            query = "OSINT notes",
            requestedCategory = FileCategory.PDF,
            recencyHint = "aaj",
            nowMs = now
        )
        assertTrue(exactRecentPdf > oldMismatchTxt)
    }

    @Test
    fun promptBuilder_preservesDynamicSlotsAndIncludesV66Tools() {
        val built = PromptBuilder.build(
            userName = "Boss",
            language = "auto",
            rememberedFacts = listOf("Likes dark Obsidian HUD"),
            noteCount = 3,
            persona = "default",
            drivingMode = true,
            recentConversation = listOf("Boss: check Gmail")
        )
        assertTrue(built.contains("Boss"))
        assertTrue(built.contains("Likes dark Obsidian HUD"))
        assertTrue(built.contains("Sarcasm OFF"))
        assertTrue(built.contains("control_music"))
        assertTrue(built.contains("run_swarm"))
        assertTrue(built.contains("prepare_ride"))
        assertTrue(built.contains("find_and_send_whatsapp"))
        assertTrue(built.contains("gmail_read"))
        assertTrue(built.contains("lock_phone"))
        assertTrue(built.contains("unlock_phone"))
        assertFalse(built.contains("{{DATE_TIME}}"))
        assertFalse(built.contains("{{MEMORY_BLOCK}}"))
    }
}
