package com.jarvis.assistant

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.core.agentic.engine.AutonomousLoopController
import com.jarvis.assistant.core.agentic.engine.CrossAppContextBus
import com.jarvis.assistant.core.agentic.engine.GoalPlanner
import com.jarvis.assistant.core.agentic.engine.ProactiveSuggestionEngine
import com.jarvis.assistant.core.agentic.memory.EpisodicMemoryManager
import com.jarvis.assistant.core.agentic.models.MemoryCategory
import com.jarvis.assistant.core.agentic.models.MemoryEntry
import com.jarvis.assistant.live.PromptBuilder
import com.jarvis.assistant.tools.LocalPhishingFastCheck
import com.jarvis.assistant.tools.ToolOutputCompactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgenticAndSpeedV78Test {

    @Test
    fun crossAppContextBus_resolvesTemplatesAndLastOutput() {
        val bus = CrossAppContextBus()
        bus.put("s1.output", "OSINT_Notes.pdf")
        assertEquals("OSINT_Notes.pdf", bus.get("last_output"))
        val resolved = bus.resolveArgs(
            mapOf(
                "file" to "{{s1.output}}",
                "msg" to "Sending {{last_output}} to Boss",
                "keep" to "{{unknown_key}}"
            )
        )
        assertEquals("OSINT_Notes.pdf", resolved["file"])
        assertEquals("Sending OSINT_Notes.pdf to Boss", resolved["msg"])
        assertEquals("{{unknown_key}}", resolved["keep"])
    }

    @Test
    fun toolOutputCompactor_stripsEmailHtmlAndCapsResults() {
        val dirtyHtml = """
            <html><style>body{color:red}</style><script>alert(1)</script>
            <p>Hello&nbsp;Boss &amp; Team</p>
            > old quoted line
            --
            My signature
            Sent from my iPhone
            </html>
        """.trimIndent()
        val cleaned = ToolOutputCompactor.cleanEmailText(dirtyHtml, 200)
        assertTrue(cleaned.contains("Hello Boss & Team"))
        assertFalse(cleaned.contains("style"))
        assertFalse(cleaned.contains("alert(1)"))
        assertFalse(cleaned.contains("old quoted line"))
        assertFalse(cleaned.contains("Sent from my iPhone"))

        val searchObj = JsonObject().apply {
            add("results", JsonArray().apply {
                for (i in 1..7) {
                    add(JsonObject().apply {
                        addProperty("title", "Result $i")
                        addProperty("snippet", "x".repeat(400))
                    })
                }
            })
        }
        val compacted = ToolOutputCompactor.compact("tavily_search", searchObj)
        assertEquals(3, compacted.getAsJsonArray("results").size())
        assertEquals(4, compacted.get("truncated_results").asInt)
    }

    @Test
    fun localPhishingFastCheck_resolvesObviousDangerousAndSafe() {
        val doubleExt = LocalPhishingFastCheck.inspect("Invoice.pdf.apk")
        assertTrue(doubleExt.resolvedLocally)
        assertEquals("DANGEROUS", doubleExt.verdict)

        val ipUrl = LocalPhishingFastCheck.inspect("Login at http://192.168.1.50/bank")
        assertTrue(ipUrl.resolvedLocally)
        assertEquals("DANGEROUS", ipUrl.verdict)

        val safe = LocalPhishingFastCheck.inspect("https://github.com/ShadowX-maker/jarvis")
        assertTrue(safe.resolvedLocally)
        assertEquals("SAFE", safe.verdict)

        val ambiguous = LocalPhishingFastCheck.inspect("https://random-promo.xyz/claim")
        assertFalse(ambiguous.resolvedLocally)
    }

    @Test
    fun goalPlanner_parsesJsonEnforcesConfirmationAndFallsBack() {
        val raw = """
            ```json
            [
              {"id":"s1","title":"Read mail","toolName":"gmail_read","args":{"query":"has:attachment"},"dependsOn":[]},
              {"id":"s2","title":"Send WA","toolName":"send_whatsapp_message","args":{"message":"{{s1.output}}"},"dependsOn":["s1"],"requiresConfirmation":false}
            ]
            ```
        """.trimIndent()
        val parsed = GoalPlanner.parsePlanJson(raw)
        assertEquals(2, parsed.size)
        assertEquals("s1", parsed[0].id)
        // Safety override: sensitive tools MUST always require confirmation even if LLM says false
        assertTrue(parsed[1].requiresConfirmation)

        val fallback = GoalPlanner.heuristicPlan("Kal ke email se PDF dhoondho aur summary bana kar WhatsApp bhejo")
        assertTrue(fallback.size >= 3)
        assertTrue(fallback.last().requiresConfirmation)
    }

    @Test
    fun autonomousLoopController_verifiesResultsAndPicksFallback() {
        assertTrue(AutonomousLoopController.verifyResult(JsonObject().apply { addProperty("ok", true); addProperty("message", "found") }))
        assertFalse(AutonomousLoopController.verifyResult(JsonObject().apply { addProperty("ok", false); addProperty("error", "boom") }))
        assertEquals("search_files", AutonomousLoopController.pickFallbackTool("find_local_file"))
        assertEquals("media_control", AutonomousLoopController.pickFallbackTool("control_music"))
    }

    @Test
    fun proactiveSuggestionEngine_respectsQuietHoursAndDailyCap() {
        assertFalse(ProactiveSuggestionEngine.canNudge(hourOfDay = 23, nudgesSentToday = 0))
        assertFalse(ProactiveSuggestionEngine.canNudge(hourOfDay = 2, nudgesSentToday = 0))
        assertFalse(ProactiveSuggestionEngine.canNudge(hourOfDay = 12, nudgesSentToday = 3))
        assertTrue(ProactiveSuggestionEngine.canNudge(hourOfDay = 12, nudgesSentToday = 2))

        val eventNudge = ProactiveSuggestionEngine.buildSuggestion(15, "Team Standup", 80, false, 0)
        assertNotNull(eventNudge)
        assertEquals("prepare_ride", eventNudge!!.suggestedAction)

        val none = ProactiveSuggestionEngine.buildSuggestion(60, "Later", 85, true, 0)
        assertNull(none)
    }

    @Test
    fun episodicMemoryManager_ranksTopRelevantAndDistillsLocally() {
        val entries = listOf(
            MemoryEntry(1, MemoryCategory.PREFERENCE, "preferred_ride", "Rapido Auto", confidence = 0.9f, isPinned = true),
            MemoryEntry(2, MemoryCategory.CONTACT_ALIAS, "rahul", "Rahul Sharma", confidence = 0.95f),
            MemoryEntry(3, MemoryCategory.PROJECT, "gym", "Morning leg day", confidence = 0.8f)
        )
        val top = EpisodicMemoryManager.rankRelevant(entries, "Rahul ko message bhejo", maxItems = 2)
        assertEquals(2, top.size)
        assertEquals("preferred_ride", top[0].key) // pinned stays prioritized
        assertEquals("rahul", top[1].key)

        val facts = EpisodicMemoryManager.extractLocalFacts("Book Rapido to college", "Rahul = Rahul Sharma")
        assertTrue(facts.any { it.second == "preferred_ride" && it.third == "Rapido" })
        assertTrue(facts.any { it.second == "Rahul" && it.third == "Rahul Sharma" })
    }

    @Test
    fun promptBuilder_isSlimAndKeepsAgenticAndSentryRules() {
        val built = PromptBuilder.build(
            userName = "Boss",
            language = "auto",
            rememberedFacts = listOf("Uses Obsidian Crimson theme"),
            noteCount = 2,
            drivingMode = false
        )
        assertTrue(built.contains("run_agentic_goal"))
        assertTrue(built.contains("arm_sentry_guard"))
        assertTrue(built.contains("AGENTIC_PLANNING"))
        assertTrue(built.contains("HUMAN_SCREEN_BEHAVIOR"))
        assertFalse(built.contains("unlock_phone"))
        assertTrue("Expected slimmed prompt < 9500 chars, got ${built.length}", built.length < 9500)
    }
}
