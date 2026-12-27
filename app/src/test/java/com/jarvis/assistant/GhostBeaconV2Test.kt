package com.jarvis.assistant

import com.jarvis.assistant.security.services.GhostBeaconCommands
import com.jarvis.assistant.security.services.GhostBeaconCommands.BeaconCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GhostBeaconV2Test {

    @Test
    fun parseCommand_recognizesAllRemoteCommandsAndDefaultsToLocate() {
        assertEquals(BeaconCommand.LOCATE, GhostBeaconCommands.parseCommand("#FRIDAY_LOCATE"))
        assertEquals(BeaconCommand.PHOTO, GhostBeaconCommands.parseCommand("#FRIDAY_LOCATE #PHOTO"))
        assertEquals(BeaconCommand.RING, GhostBeaconCommands.parseCommand("#FRIDAY_LOCATE #RING"))
        assertEquals(BeaconCommand.LOCK, GhostBeaconCommands.parseCommand("#FRIDAY_LOCATE #LOCK"))
        assertEquals(BeaconCommand.LISTEN, GhostBeaconCommands.parseCommand("#FRIDAY_LOCATE #LISTEN"))
        assertEquals(BeaconCommand.TRACK, GhostBeaconCommands.parseCommand("#FRIDAY_LOCATE #TRACK"))
        assertEquals(BeaconCommand.STOP, GhostBeaconCommands.parseCommand("#FRIDAY_LOCATE #STOP"))
    }

    @Test
    fun formatFixAge_formatsLiveSecondsMinutesAndHours() {
        val now = 10_000_000L
        assertEquals("live", GhostBeaconCommands.formatFixAge(now - 5_000L, now))
        assertEquals("45s ago", GhostBeaconCommands.formatFixAge(now - 45_000L, now))
        assertEquals("12m ago", GhostBeaconCommands.formatFixAge(now - 12 * 60_000L, now))
        assertEquals("2h ago", GhostBeaconCommands.formatFixAge(now - 2 * 3_600_000L, now))
    }

    @Test
    fun formatBeaconMessage_includesForensicMetadata() {
        val msg = GhostBeaconCommands.formatBeaconMessage(
            command = BeaconCommand.SIM_ALERT,
            batteryPct = 24,
            isCharging = false,
            mapsLink = "https://maps.google.com/?q=23.0,72.5",
            accuracyMeters = 8.4f,
            fixAge = "live",
            wifiSsid = "HomeFiber_5G",
            networkType = "Wi-Fi",
            timeText = "2026-12-27 20:00:00"
        )
        assertTrue(msg.startsWith("FRIDAY SIM ALERT"))
        assertTrue(msg.contains("Battery: 24%"))
        assertTrue(msg.contains("Net: Wi-Fi"))
        assertTrue(msg.contains("WiFi: HomeFiber_5G"))
        assertTrue(msg.contains("±8m, live"))
    }
}
