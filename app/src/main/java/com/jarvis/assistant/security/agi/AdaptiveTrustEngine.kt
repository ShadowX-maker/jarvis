package com.jarvis.assistant.security.agi

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Dynamic real-time Zero-Trust Session Shield (0–100 score -> 3 live postures).
 * Maps session context signals to adaptive clipboard auto-wipe TTLs and confirmation strictness.
 */
object AdaptiveTrustEngine {

    enum class TrustPosture(val label: String, val clipboardWipeSec: Int) {
        HIGH_TRUST("HIGH TRUST", 30),
        ELEVATED_CAUTION("ELEVATED CAUTION", 15),
        STRICT_LOCKDOWN("STRICT LOCKDOWN", 10)
    }

    data class TrustSnapshot(
        val score: Int = 80,
        val posture: TrustPosture = TrustPosture.HIGH_TRUST,
        val factors: List<String> = emptyList(),
        val forcedStrict: Boolean = false
    )

    private val _state = MutableStateFlow(TrustSnapshot())
    val state: StateFlow<TrustSnapshot> = _state.asStateFlow()

    fun evaluate(
        trustedWifi: Boolean = true,
        voiceIdVerified: Boolean = true,
        deviceLockSecure: Boolean = true,
        noSuspiciousUsbOrCapture: Boolean = true,
        cleanRecentTimeline: Boolean = true,
        forcedStrict: Boolean = _state.value.forcedStrict
    ): TrustSnapshot {
        val snap = compute(
            trustedWifi = trustedWifi,
            voiceIdVerified = voiceIdVerified,
            deviceLockSecure = deviceLockSecure,
            noSuspiciousUsbOrCapture = noSuspiciousUsbOrCapture,
            cleanRecentTimeline = cleanRecentTimeline,
            forcedStrict = forcedStrict
        )
        _state.value = snap
        return snap
    }

    fun forceStrict(reason: String = "Containment escalated") {
        val cur = _state.value
        _state.value = cur.copy(
            score = minOf(cur.score, 35),
            posture = TrustPosture.STRICT_LOCKDOWN,
            factors = (cur.factors + reason).distinct().takeLast(5),
            forcedStrict = true
        )
    }

    fun clearForcedStrict() {
        _state.value = _state.value.copy(forcedStrict = false)
    }

    /** Pure-Kotlin trust score formula safe for JVM unit tests. */
    fun compute(
        trustedWifi: Boolean,
        voiceIdVerified: Boolean,
        deviceLockSecure: Boolean,
        noSuspiciousUsbOrCapture: Boolean,
        cleanRecentTimeline: Boolean,
        forcedStrict: Boolean = false
    ): TrustSnapshot {
        if (forcedStrict) {
            return TrustSnapshot(
                score = 25,
                posture = TrustPosture.STRICT_LOCKDOWN,
                factors = listOf("Forced STRICT containment active"),
                forcedStrict = true
            )
        }
        var score = 0
        val factors = mutableListOf<String>()
        if (trustedWifi) { score += 25; factors.add("+25 Trusted Wi-Fi/BSSID") } else factors.add("Untrusted network")
        if (voiceIdVerified) { score += 25; factors.add("+25 Voice ID verified") } else factors.add("Voice ID unverified")
        if (deviceLockSecure) { score += 20; factors.add("+20 Secure device lock") } else factors.add("Weak/missing lock")
        if (noSuspiciousUsbOrCapture) { score += 20; factors.add("+20 No USB/capture flags") } else factors.add("USB/capture warning")
        if (cleanRecentTimeline) { score += 10; factors.add("+10 Clean recent timeline") } else factors.add("Recent security alerts")

        val posture = when {
            score >= 75 -> TrustPosture.HIGH_TRUST
            score >= 45 -> TrustPosture.ELEVATED_CAUTION
            else -> TrustPosture.STRICT_LOCKDOWN
        }
        return TrustSnapshot(score, posture, factors, forcedStrict = false)
    }
}
