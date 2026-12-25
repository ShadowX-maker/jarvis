package com.jarvis.assistant

import com.jarvis.assistant.data.AutoMemoryExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMemoryExtractorTest {

    @Test
    fun looksLikeExplicitRememberCommand_detectsHinglishAndEnglish() {
        assertTrue(AutoMemoryExtractor.looksLikeExplicitRememberCommand("Friday ye yaad rakhna ki meri exam Monday ko hai"))
        assertTrue(AutoMemoryExtractor.looksLikeExplicitRememberCommand("Please remember my bike number is GJ01AB1234"))
        assertTrue(AutoMemoryExtractor.looksLikeExplicitRememberCommand("Bhulna mat kal gym jaana hai"))
        assertTrue(AutoMemoryExtractor.looksLikeExplicitRememberCommand("Note kar lo client call 4 baje hai"))
        assertFalse(AutoMemoryExtractor.looksLikeExplicitRememberCommand("Abhi kitne baje hain?"))
        assertFalse(AutoMemoryExtractor.looksLikeExplicitRememberCommand("Aaj mausam kaisa hai?"))
    }

    @Test
    fun cleanExplicitFact_stripsTriggerPhrasesCleanly() {
        assertEquals(
            "meri exam Monday ko hai",
            AutoMemoryExtractor.cleanExplicitFact("Friday, yaad rakhna ki meri exam Monday ko hai.")
        )
        assertEquals(
            "I prefer dark mode always",
            AutoMemoryExtractor.cleanExplicitFact("Please remember that I prefer dark mode always.")
        )
    }

    @Test
    fun containsSensitiveSecret_blocksOtpPinsPasswordsAndCards() {
        assertTrue(AutoMemoryExtractor.containsSensitiveSecret("Mera OTP 482910 hai"))
        assertTrue(AutoMemoryExtractor.containsSensitiveSecret("password is supersecret"))
        assertTrue(AutoMemoryExtractor.containsSensitiveSecret("card 4111 1111 1111 1111"))
        assertFalse(AutoMemoryExtractor.containsSensitiveSecret("Boss likes black coffee before coding"))
    }

    @Test
    fun parseExtractedJson_handlesMarkdownFencesAndInvalidCategories() {
        val raw = """
            ```json
            [
              {"fact": "Boss tracks TCS and INFY for long-term swing", "category": "watchlist"},
              {"fact": "Boss prefers waking up at 6:30 AM", "category": "unknown_cat"},
              {"fact": "Mera OTP 123456 hai", "category": "general"}
            ]
            ```
        """.trimIndent()
        val parsed = AutoMemoryExtractor.parseExtractedJson(raw)
        assertEquals(2, parsed.size)
        assertEquals("watchlist", parsed[0].category)
        assertEquals("Boss tracks TCS and INFY for long-term swing", parsed[0].fact)
        assertEquals("preference", parsed[1].category)
    }

    @Test
    fun extractHeuristicFacts_capturesPersonalPreferencesAndSkipsSecrets() {
        val facts = AutoMemoryExtractor.extractHeuristicFacts(
            listOf(
                "Mera naam Rahul hai",
                "Mujhe Gujarati khana pasand hai",
                "Mera OTP 998877 hai",
                "Hi kaise ho?"
            )
        )
        assertEquals(2, facts.size)
        assertEquals("preference", facts[1].category)
    }

    @Test
    fun mergeTranscriptChunk_mergesIncrementalAndCumulativeChunks() {
        assertEquals("hello world", AutoMemoryExtractor.mergeTranscriptChunk("hello", "world"))
        assertEquals("hello world", AutoMemoryExtractor.mergeTranscriptChunk("hello", "hello world"))
        assertEquals("hello, world!", AutoMemoryExtractor.mergeTranscriptChunk("hello", ", world!"))
    }
}
