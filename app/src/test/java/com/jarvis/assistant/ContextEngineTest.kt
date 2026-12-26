package com.jarvis.assistant

import com.jarvis.assistant.context.data.local.ContextModes
import com.jarvis.assistant.context.engine.ContextOrchestrator
import com.jarvis.assistant.context.engine.GeofenceManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextEngineTest {

    @Test
    fun haversineDistanceIsAccurate() {
        // Same point -> ~0m
        val zero = GeofenceManager.distanceMeters(22.3072, 73.1812, 22.3072, 73.1812)
        assertTrue(zero < 1.0)

        // ~111 meters per 0.001 degree latitude
        val hundred = GeofenceManager.distanceMeters(22.3070, 73.1810, 22.3080, 73.1810)
        assertTrue(hundred in 105.0..118.0)
    }

    @Test
    fun cooldownPreventsZoneFlapping() {
        val now = 10_000_000L
        // Never triggered -> not in cooldown
        assertFalse(ContextOrchestrator.isWithinCooldown(0L, 30, now))
        // Triggered 5 min ago with 30m cooldown -> skip!
        assertTrue(ContextOrchestrator.isWithinCooldown(now - 5 * 60_000L, 30, now))
        // Triggered 31 min ago with 30m cooldown -> allow!
        assertFalse(ContextOrchestrator.isWithinCooldown(now - 31 * 60_000L, 30, now))
    }

    @Test
    fun contextModeListsContainExpectedValues() {
        assertTrue(ContextModes.STUDY in ContextModes.GEO_MODES)
        assertTrue(ContextModes.DRIVING in ContextModes.GEO_MODES)
        assertTrue(ContextModes.DRIVING in ContextModes.BT_MODES)
        assertTrue(ContextModes.FOCUS in ContextModes.BT_MODES)
    }
}
