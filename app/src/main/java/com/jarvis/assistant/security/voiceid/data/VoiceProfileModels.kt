package com.jarvis.assistant.security.voiceid.data

/**
 * Role-based models for F.R.I.D.A.Y.'s offline On-Device Speaker Verification (Voice ID).
 */
enum class VoiceRole(val label: String) {
    OWNER("OWNER"),
    FAMILY("FAMILY"),
    GUEST_TEMPORARY("GUEST")
}

enum class VoicePermission(val label: String, val ownerOnlyByDefault: Boolean) {
    DEVICE_LOCK_UNLOCK("Lock / Unlock Phone", true),
    WHATSAPP_GMAIL_READ_SEND("WhatsApp & Gmail", true),
    DRIVE_FILES_ACCESS("Drive & Local Files", true),
    RIDE_BOOKING("Ride Booking", true),
    MUSIC_MEDIA_CONTROL("Music & Media", false),
    ALARM_TIMER_TIME_BATTERY("Alarms, Timer & Time", false),
    GROUP_CAMERA_CAPTURE("Camera Capture", false),
    MAKE_PHONE_CALLS("Make Phone Calls", true);

    companion object {
        fun defaultForRole(role: VoiceRole): Set<VoicePermission> = when (role) {
            VoiceRole.OWNER -> entries.toSet()
            VoiceRole.FAMILY -> setOf(
                MUSIC_MEDIA_CONTROL,
                ALARM_TIMER_TIME_BATTERY,
                GROUP_CAMERA_CAPTURE
            )
            VoiceRole.GUEST_TEMPORARY -> setOf(
                MUSIC_MEDIA_CONTROL,
                ALARM_TIMER_TIME_BATTERY
            )
        }
    }
}

data class VoiceProfile(
    val id: String,
    val displayName: String,
    val role: VoiceRole,
    val embeddingVectors: List<FloatArray>,
    val allowedPermissions: Set<VoicePermission> = VoicePermission.defaultForRole(role),
    val similarityThreshold: Float = 0.72f,
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

sealed class VoiceVerificationResult {
    data class Matched(
        val profile: VoiceProfile,
        val score: Float,
        val marginOverRunnerUp: Float = 1f
    ) : VoiceVerificationResult()

    data class Rejected(
        val bestScore: Float,
        val closestName: String = ""
    ) : VoiceVerificationResult()

    data object Bypassed : VoiceVerificationResult()
}
