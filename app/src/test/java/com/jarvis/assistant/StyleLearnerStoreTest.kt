package com.jarvis.assistant

import com.jarvis.assistant.data.StyleLearnerStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StyleLearnerStoreTest {

    @Test
    fun analyzeTurn_detectsHinglishHindiGujaratiAndEnglish() {
        assertEquals("Hinglish", StyleLearnerStore.analyzeTurn("Bhai aaj market kaisa chal raha hai").language)
        assertEquals("Hindi", StyleLearnerStore.analyzeTurn("आज मौसम कैसा है").language)
        assertEquals("Gujarati", StyleLearnerStore.analyzeTurn("કેમ છો ફ્રાઈડે").language)
        assertEquals("English", StyleLearnerStore.analyzeTurn("Schedule a dentist appointment tomorrow").language)
    }

    @Test
    fun analyzeTurn_detectsToneAndExplicitBrevity() {
        val urgent = StyleLearnerStore.analyzeTurn("Jaldi short mein batao battery kitni hai")
        assertEquals("direct", urgent.tone)
        assertEquals("ultra-short (1 crisp line)", urgent.explicitBrevity)

        val casual = StyleLearnerStore.analyzeTurn("Yaar mast idea hai ye feature")
        assertEquals("casual", casual.tone)

        val deep = StyleLearnerStore.analyzeTurn("Please explain transformers in detail step by step")
        assertEquals("formal", deep.tone)
        assertEquals("detailed when asked", deep.explicitBrevity)
    }

    @Test
    fun buildStyleSummary_formatsLanguageToneBrevityAndCustomNote() {
        val summary = StyleLearnerStore.buildStyleSummary(
            totalTurns = 10,
            langCounts = mapOf("Hinglish" to 8, "English" to 2, "Hindi" to 0, "Gujarati" to 0),
            toneCounts = mapOf("casual" to 4, "direct" to 1, "formal" to 0, "balanced" to 5),
            totalWords = 52,
            explicitBrevity = null,
            topPhrases = listOf("nifty", "alarm"),
            customNote = "keep teasing light during coding"
        )
        assertTrue(summary.contains("primary Hinglish (80%)"))
        assertTrue(summary.contains("casual vibe"))
        assertTrue(summary.contains("ultra-short punchy replies"))
        assertTrue(summary.contains("nifty, alarm"))
        assertTrue(summary.contains("keep teasing light during coding"))
    }
}
