package com.jarvis.assistant

import com.jarvis.assistant.security.lock.LockGridResolver
import com.jarvis.assistant.security.lock.PatternUnlockEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternUnlockFixTest {

    @Test
    fun pointsFromRect_computesExact3x3Centers() {
        val pts = LockGridResolver.pointsFromRect(left = 100f, top = 1200f, right = 1000f, bottom = 2100f)
        assertEquals(9, pts.size)
        assertEquals(250f, pts[0].x, 0.01f)
        assertEquals(1350f, pts[0].y, 0.01f)
        assertEquals(550f, pts[4].x, 0.01f)
        assertEquals(1650f, pts[4].y, 0.01f)
        assertEquals(850f, pts[8].x, 0.01f)
        assertEquals(1950f, pts[8].y, 0.01f)
    }

    @Test
    fun presetForManufacturer_returnsTailoredOemDefaults() {
        val xiaomi = LockGridResolver.presetForManufacturer("Xiaomi")
        val samsung = LockGridResolver.presetForManufacturer("Samsung")
        val oneplus = LockGridResolver.presetForManufacturer("OnePlus")
        val vivo = LockGridResolver.presetForManufacturer("vivo")
        val pixel = LockGridResolver.presetForManufacturer("Google")
        val unknown = LockGridResolver.presetForManufacturer("CustomBrand")

        assertTrue(xiaomi.label.contains("Xiaomi"))
        assertTrue(samsung.label.contains("Samsung"))
        assertTrue(oneplus.label.contains("OnePlus"))
        assertTrue(vivo.label.contains("Vivo"))
        assertTrue(pixel.label.contains("Pixel"))
        assertEquals("Android Standard", unknown.label)
        assertTrue(xiaomi.verticalOffsetFraction in 0.65f..0.78f)
    }

    @Test
    fun midpointDot_detectsSkippedMiddleDotsAccurately() {
        assertEquals(1, LockGridResolver.midpointDot(0, 2))
        assertEquals(4, LockGridResolver.midpointDot(0, 8))
        assertEquals(4, LockGridResolver.midpointDot(2, 6))
        assertEquals(7, LockGridResolver.midpointDot(6, 8))
        assertEquals(3, LockGridResolver.midpointDot(0, 6))
        assertNull(LockGridResolver.midpointDot(5, 8))
        assertNull(LockGridResolver.midpointDot(8, 7))
        assertNull(LockGridResolver.midpointDot(7, 4))
    }

    @Test
    fun interpolateSegmentHits_capturesFastDragWithoutSkipping() {
        val w = 300f
        val h = 300f
        val bottomHits = LockGridResolver.interpolateSegmentHits(
            fromX = 250f, fromY = 250f, toX = 50f, toY = 250f, width = w, height = h
        )
        assertEquals(listOf(8, 7, 6), bottomHits)

        val rightHits = LockGridResolver.interpolateSegmentHits(
            fromX = 250f, fromY = 150f, toX = 250f, toY = 250f, width = w, height = h
        )
        assertEquals(listOf(5, 8), rightHits)
    }

    @Test
    fun formatHumanSequence_convertsZeroBasedToOneToNine() {
        assertEquals("6 → 9 → 8 → 5 → 4 → 7", LockGridResolver.formatHumanSequence(listOf(5, 8, 7, 4, 3, 6)))
    }

    @Test
    fun buildStrokeSchedule_addsInitialAndCornerDwells() {
        val pts = PatternUnlockEngine.computePatternPoints(1080, 2400, 0.70f, 0.74f)
        // User example: 6 -> 9 -> 8 -> 5 -> 4 -> 7 (0-indexed: 5, 8, 7, 4, 3, 6)
        val seq = listOf(5, 8, 7, 4, 3, 6)
        val schedule = LockGridResolver.buildStrokeSchedule(
            points = pts,
            sequence = seq,
            segmentDurationMs = 210L
        )
        // 1 initial dwell + 5 moves + 5 corner/end dwells = 11 steps
        assertEquals(11, schedule.size)
        assertTrue(schedule.first().isDwell)
        assertEquals(pts[5], schedule.first().start)

        val moves = schedule.filter { !it.isDwell }
        assertEquals(5, moves.size)
        assertEquals(pts[5], moves[0].start)
        assertEquals(pts[8], moves[0].end)
        assertEquals(pts[8], moves[1].start)
        assertEquals(pts[7], moves[1].end)
        assertEquals(pts[7], moves[2].start)
        assertEquals(pts[4], moves[2].end)
        assertEquals(pts[4], moves[3].start)
        assertEquals(pts[3], moves[3].end)
        assertEquals(pts[3], moves[4].start)
        assertEquals(pts[6], moves[4].end)
        assertFalse(schedule[1].isDwell)
        assertTrue(schedule.last().isDwell)
        assertEquals(pts[6], schedule.last().end)
    }
}
