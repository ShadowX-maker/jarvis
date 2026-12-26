package com.jarvis.assistant

import com.jarvis.assistant.tools.DocBrainIndexer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocBrainIndexerTest {

    @Test
    fun ranksMatchingSnippetHighest() {
        val chunks = listOf(
            DocBrainIndexer.DocChunk("notes.txt", "grocery list apples milk bread", 0),
            DocBrainIndexer.DocChunk("exam_schedule.txt", "Physics exam date is 14 May at 9 AM room 204", 0),
            DocBrainIndexer.DocChunk("travel.txt", "train booking confirmed", 0)
        )
        val ranked = DocBrainIndexer.scoreAndRank(chunks, "physics exam date", 3)
        assertTrue(ranked.isNotEmpty())
        assertEquals("exam_schedule.txt", ranked.first().first.fileName)
    }

    @Test
    fun chunksLongDocumentWithOverlap() {
        val longText = "alpha beta gamma ".repeat(60)
        val chunks = DocBrainIndexer.chunkText("study.md", longText)
        assertTrue(chunks.size >= 2)
        assertEquals("study.md", chunks.first().fileName)
    }

    @Test
    fun extractsReadablePdfTextRuns() {
        val fakePdf = "%PDF-1.4 stream (Hello Exam Schedule 2026) Tj (Submit report Monday) Tj endstream".toByteArray(Charsets.ISO_8859_1)
        val text = DocBrainIndexer.extractReadablePdfRuns(fakePdf)
        assertTrue(text.contains("Hello Exam Schedule 2026"))
        assertTrue(text.contains("Submit report Monday"))
    }
}
