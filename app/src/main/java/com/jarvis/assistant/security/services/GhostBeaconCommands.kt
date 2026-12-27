package com.jarvis.assistant.security.services

import java.util.Locale

/**
 * Pure-Kotlin command parser & rich forensic SMS/Telegram formatter for Ghost Beacon v2.
 * All commands remain strictly gated behind the active VIP whitelist + SHA-256 secret trigger phrase.
 */
object GhostBeaconCommands {

    enum class BeaconCommand(val code: String, val hint: String) {
        LOCATE("LOCATE", "GPS + accuracy + Wi-Fi + battery"),
        PHOTO("PHOTO", "FRONT + BACK photos to Telegram"),
        RING("RING", "Max-vol siren + Friday voice"),
        LOCK("LOCK", "Remote screen lock"),
        LISTEN("LISTEN", "10s silent mic clip to Telegram"),
        TRACK("TRACK", "Live trail every 3 min"),
        STOP("STOP", "Stop active live trail"),
        SIM_ALERT("SIM_ALERT", "Unexpected SIM swap alert"),
        LAST_GASP("LAST_GASP", "Low-battery auto-beacon")
    }

    /**
     * Extracts an optional Ghost Beacon sub-command from an authenticated VIP SMS message body.
     * Defaults to LOCATE for backwards compatibility when only the secret trigger phrase is sent.
     */
    fun parseCommand(messageBody: String): BeaconCommand {
        val lower = messageBody.lowercase(Locale.US)
        return when {
            lower.contains("#stop") || lower.contains("stop_track") -> BeaconCommand.STOP
            lower.contains("#track") || lower.contains("live_track") -> BeaconCommand.TRACK
            lower.contains("#ring") || lower.contains("siren") -> BeaconCommand.RING
            lower.contains("#lock") -> BeaconCommand.LOCK
            lower.contains("#listen") || lower.contains("#audio") || lower.contains("#mic") -> BeaconCommand.LISTEN
            lower.contains("#photo") || lower.contains("#cam") || lower.contains("#pic") -> BeaconCommand.PHOTO
            else -> BeaconCommand.LOCATE
        }
    }

    fun fromCode(code: String?): BeaconCommand =
        BeaconCommand.entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: BeaconCommand.LOCATE

    /** Formats a human-readable fix age ("live", "45s ago", "12m ago", "2h ago"). */
    fun formatFixAge(fixTimeMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffSec = ((nowMs - fixTimeMs) / 1_000L).coerceAtLeast(0L)
        return when {
            diffSec <= 20L -> "live"
            diffSec < 60L -> "${diffSec}s ago"
            diffSec < 3_600L -> "${diffSec / 60L}m ago"
            else -> "${diffSec / 3_600L}h ago"
        }
    }

    /**
     * Formats the rich Ghost Beacon message containing battery, charging state, GPS link,
     * accuracy, fix age, indoor Wi-Fi SSID, and active network type.
     */
    fun formatBeaconMessage(
        command: BeaconCommand,
        batteryPct: Int,
        isCharging: Boolean,
        mapsLink: String,
        accuracyMeters: Float?,
        fixAge: String?,
        wifiSsid: String?,
        networkType: String,
        timeText: String
    ): String {
        val chargeStr = if (isCharging) "Charging" else "Battery"
        val accPart = accuracyMeters?.let { " (±${it.toInt()}m${if (!fixAge.isNullOrBlank()) ", $fixAge" else ""})" }.orEmpty()
        val wifiPart = if (!wifiSsid.isNullOrBlank()) " | WiFi: $wifiSsid" else ""
        val header = when (command) {
            BeaconCommand.SIM_ALERT -> "FRIDAY SIM ALERT"
            BeaconCommand.LAST_GASP -> "FRIDAY LAST GASP"
            BeaconCommand.TRACK -> "FRIDAY TRAIL"
            else -> "FRIDAY BEACON"
        }
        return "$header | $chargeStr: $batteryPct% | Net: $networkType$wifiPart | Maps: $mapsLink$accPart | $timeText"
    }
}
