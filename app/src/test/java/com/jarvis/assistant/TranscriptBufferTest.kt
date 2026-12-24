package com.jarvis.assistant

import com.jarvis.assistant.data.TranscriptBuffer
import com.jarvis.assistant.data.TranscriptBuffer.Speaker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptBufferTest {

    @Test
    fun mergesStreamingChunksWithinSameTurn() {
        val buffer = TranscriptBuffer(maxEntries = 10)
        buffer.appendChunk(Speaker.USER, "hello")
        val after = buffer.appendChunk(Speaker.USER, "jarvis")

        assertEquals(1, after.size)
        assertEquals(Speaker.USER, after.first().speaker)
        assertEquals("hello jarvis", after.first().text)
    }

    @Test
    fun closesTurnAndSeparatesNextSpeaker() {
        val buffer = TranscriptBuffer(maxEntries = 10)
        buffer.appendChunk(Speaker.USER, "battery kitni hai")
        buffer.closeTurn()
        val after = buffer.appendChunk(Speaker.JARVIS, "82 percent hai.")

        assertEquals(2, after.size)
        assertEquals(Speaker.JARVIS, after[0].speaker)
        assertEquals(Speaker.USER, after[1].speaker)
    }

    @Test
    fun capsEntriesAtMaxLimit() {
        val buffer = TranscriptBuffer(maxEntries = 3)
        repeat(5) { idx ->
            buffer.appendChunk(Speaker.USER, "turn $idx")
            buffer.closeTurn()
        }
        val snap = buffer.snapshot()
        assertEquals(3, snap.size)
        assertEquals("turn 4", snap.first().text)
    }

    @Test
    fun clearRemovesAllEntries() {
        val buffer = TranscriptBuffer()
        buffer.appendChunk(Speaker.USER, "hello")
        val cleared = buffer.clear()
        assertTrue(cleared.isEmpty())
        assertTrue(buffer.snapshot().isEmpty())
    }

    @Test
    fun formatsKnownAndUnknownToolLabels() {
        assertEquals("seeing screen", TranscriptBuffer.formatToolLabel("see_screen"))
        assertEquals("opening youtube", TranscriptBuffer.formatToolLabel("play_youtube"))
        assertEquals("custom action", TranscriptBuffer.formatToolLabel("custom_action"))
    }
}
