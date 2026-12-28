package com.jarvis.assistant.security.agi

import java.util.Locale
import java.util.UUID

/**
 * Autonomous multi-signal kill-chain correlator (0 tokens, offline, zero root).
 * Observes security events across a sliding 30-minute window and correlates weak
 * individual signals into high-confidence attack narratives.
 */
object ThreatCorrelationAgent {

    const val WINDOW_MS = 30 * 60_000L

    data class SignalEvent(
        val id: String = UUID.randomUUID().toString().take(8),
        val type: String,
        val detail: String = "",
        val severity: String = "INFO",
        val timestampMs: Long = System.currentTimeMillis()
    )

    data class CorrelatedIncident(
        val id: String,
        val severity: String, // "HIGH" | "CRITICAL"
        val title: String,
        val linkedEventIds: List<String>,
        val explanation: String,
        val recommendedActions: List<String>,
        val detectedAtMs: Long = System.currentTimeMillis()
    )

    /**
     * Correlates events within the trailing [windowMs] sliding window and deduplicates
     * by incident title. Pure-Kotlin and safe for JVM unit tests.
     */
    fun correlate(
        events: List<SignalEvent>,
        nowMs: Long = System.currentTimeMillis(),
        windowMs: Long = WINDOW_MS
    ): List<CorrelatedIncident> {
        val recent = events.filter { nowMs - it.timestampMs in 0..windowMs }
        if (recent.size < 2) return emptyList()

        val incidents = mutableListOf<CorrelatedIncident>()

        // 1. Spyware Installation Chain (CRITICAL)
        val apkHits = recent.filter { matchesAny(it, "apk", "sideload", "double_ext", "double-ext") }
        val accessHits = recent.filter { matchesAny(it, "accessibility", "device_admin", "admin_granted", "overlay") }
        val uploadHits = recent.filter { matchesAny(it, "upload_spike", "background_upload", "exfil", "screen_off_upload") }
        if (apkHits.isNotEmpty() && accessHits.isNotEmpty() && uploadHits.isNotEmpty()) {
            val linked = (apkHits + accessHits + uploadHits).map { it.id }.distinct()
            incidents.add(
                CorrelatedIncident(
                    id = "chain_spyware_${linked.hashCode().toUInt()}",
                    severity = "CRITICAL",
                    title = "Likely Spyware Installation Chain",
                    linkedEventIds = linked,
                    explanation = "Sideloaded APK + Accessibility/Admin grant + background upload spike detected within 30 minutes.",
                    recommendedActions = listOf(
                        "Open app settings and revoke Accessibility/Admin access",
                        "Raise session posture to STRICT LOCKDOWN",
                        "Export forensic snapshot before uninstalling"
                    ),
                    detectedAtMs = nowMs
                )
            )
        }

        // 2. Evil-Twin / Session Hijack Chain (HIGH)
        val bssidHits = recent.filter { matchesAny(it, "bssid", "evil_twin", "unknown_bssid", "rogue_ap") }
        val dnsHits = recent.filter { matchesAny(it, "captive_portal", "dns_anomaly", "ssl_mismatch", "mitm") }
        if (bssidHits.isNotEmpty() && dnsHits.isNotEmpty()) {
            val linked = (bssidHits + dnsHits).map { it.id }.distinct()
            incidents.add(
                CorrelatedIncident(
                    id = "chain_eviltwin_${linked.hashCode().toUInt()}",
                    severity = "HIGH",
                    title = "Possible Wi-Fi Evil-Twin Interception",
                    linkedEventIds = linked,
                    explanation = "Unknown BSSID on a trusted Wi-Fi name combined with captive portal or DNS/SSL anomaly.",
                    recommendedActions = listOf(
                        "Disconnect and forget the suspicious Wi-Fi network",
                        "Wipe clipboard secrets immediately",
                        "Switch to mobile data before sensitive logins"
                    ),
                    detectedAtMs = nowMs
                )
            )
        }

        // 3. Physical Tamper Chain (CRITICAL)
        val usbHits = recent.filter { matchesAny(it, "usb_data", "adb", "usb_debug", "mtp") }
        val wakeHits = recent.filter { matchesAny(it, "screen_wake", "unexpected_wake", "honeytoken", "sentry_trigger", "motion") }
        if (usbHits.isNotEmpty() && wakeHits.isNotEmpty()) {
            val linked = (usbHits + wakeHits).map { it.id }.distinct()
            incidents.add(
                CorrelatedIncident(
                    id = "chain_tamper_${linked.hashCode().toUInt()}",
                    severity = "CRITICAL",
                    title = "Possible Physical Device Tampering",
                    linkedEventIds = linked,
                    explanation = "USB data/ADB activity occurred alongside unexpected wake, Sentry motion, or sensitive file access.",
                    recommendedActions = listOf(
                        "Arm Sentry Guard immediately",
                        "Wipe clipboard secrets and lock device",
                        "Disconnect USB cable and review Sentry photo log"
                    ),
                    detectedAtMs = nowMs
                )
            )
        }

        return incidents.distinctBy { it.title }
    }

    private fun matchesAny(ev: SignalEvent, vararg tokens: String): Boolean {
        val hay = "${ev.type} ${ev.detail}".lowercase(Locale.US)
        return tokens.any { hay.contains(it) }
    }
}
