package com.jarvis.assistant.security.sentry

/**
 * State machine and data models for F.R.I.D.A.Y. Natural-Language Intruder / Anti-Touch Sentry Guard.
 */
enum class SentryState {
    DISARMED,
    ARMING_GRACE,
    ARMED,
    TRIGGERED
}

enum class TriggerReason(val label: String) {
    MOTION("MOTION"),
    UNPLUGGED("UNPLUGGED"),
    TOUCH("TOUCH"),
    MANUAL_TEST("TEST")
}

enum class SentrySensitivity(val label: String, val deltaThresholdMs2: Float, val sliderPos: Float) {
    LOW("Low", 3.6f, 0f),
    MEDIUM("Medium", 2.2f, 0.5f),
    HIGH("High", 1.3f, 1f);

    companion object {
        fun fromSlider(pos: Float): SentrySensitivity = when {
            pos < 0.25f -> LOW
            pos > 0.75f -> HIGH
            else -> MEDIUM
        }
    }
}

data class SentryConfig(
    val motionEnabled: Boolean = true,
    val unplugEnabled: Boolean = true,
    val touchEnabled: Boolean = true,
    val silentCaptureOnly: Boolean = false,
    val voiceWarningEnabled: Boolean = true,
    val doubleShotEnabled: Boolean = true,
    val captureBackCamera: Boolean = true,
    val sensitivity: SentrySensitivity = SentrySensitivity.MEDIUM,
    val alarmVolumePct: Int = 90,
    val graceSeconds: Int = 8,
    val volumeDownEmergencyDisarm: Boolean = true
)

data class IntruderEventEntity(
    val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val reason: String,
    val photoPath: String? = null,
    val secondaryPhotoPath: String? = null,
    val dismissedAt: Long? = null
)

data class SentrySnapshot(
    val state: SentryState = SentryState.DISARMED,
    val graceRemainingSec: Int = 0,
    val lastTriggerReason: TriggerReason? = null,
    val liveAccelDelta: Float = 0f,
    val eventsSinceArm: Int = 0,
    val returnSummary: String? = null,
    val voiceCacheStatus: String = "",
    val isChargingAtArm: Boolean = false,
    val config: SentryConfig = SentryConfig()
)
