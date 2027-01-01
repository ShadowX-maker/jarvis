package com.jarvis.assistant.security.voiceid.ml

import android.content.Context
import com.jarvis.assistant.security.voiceid.data.VoicePermission
import com.jarvis.assistant.security.voiceid.data.VoiceProfile
import com.jarvis.assistant.security.voiceid.data.VoiceProfileStore
import com.jarvis.assistant.security.voiceid.data.VoiceVerificationResult

/**
 * Runtime Voice ID permission gate wired directly into ToolDispatcher.
 * - Tracks the most recent verified speaker result within a short 25-second window.
 * - When Voice ID is enabled and profiles exist, blocks unauthorized family/unknown
 *   voices BEFORE sensitive tools run (0 extra LLM tokens).
 * - Safely bypasses when Voice ID is disabled or no profiles are enrolled.
 */
object ActiveSpeakerGate {

    data class GateDecision(
        val allowed: Boolean,
        val denialReason: String? = null
    )

    private const val SESSION_TTL_MS = 25_000L

    @Volatile
    private var lastResult: VoiceVerificationResult? = null

    @Volatile
    private var lastVerifiedAtMs: Long = 0L

    fun recordVerification(result: VoiceVerificationResult, nowMs: Long = System.currentTimeMillis()) {
        lastResult = result
        lastVerifiedAtMs = nowMs
    }

    fun clear() {
        lastResult = null
        lastVerifiedAtMs = 0L
    }

    /**
     * Verifies a captured 16 kHz mono PCM16 utterance against enrolled profiles,
     * records the result for ToolDispatcher + AdaptiveTrustEngine, and gently adapts
     * the OWNER centroid via EMA when confidence >= 0.84f.
     */
    fun verifyAndRecordPcm(
        context: Context,
        pcmSamples: ShortArray,
        nowMs: Long = System.currentTimeMillis()
    ): VoiceVerificationResult {
        val store = VoiceProfileStore.getInstance(context.applicationContext)
        if (!store.isVoiceIdEnabled()) {
            return VoiceVerificationResult.Bypassed.also { recordVerification(it, nowMs) }
        }
        val profiles = store.getProfiles()
        if (profiles.none { it.isEnabled && it.embeddingVectors.isNotEmpty() }) {
            return VoiceVerificationResult.Bypassed.also { recordVerification(it, nowMs) }
        }
        if (pcmSamples.size < 4_000) {
            return VoiceVerificationResult.Bypassed
        }
        val quality = SpeakerEmbeddingEngine.checkQuality(pcmSamples)
        if (!quality.ok) {
            return VoiceVerificationResult.Bypassed
        }
        val embedding = SpeakerEmbeddingEngine.extractEmbedding(pcmSamples)
        val result = VoiceIdVerifier.verify(
            incomingEmbedding = embedding,
            profiles = profiles,
            voiceIdEnabled = true,
            globalThreshold = store.getGlobalThreshold()
        )
        recordVerification(result, nowMs)

        // Adaptive Voice ID v2: refine OWNER centroid on high-confidence verified utterances
        if (result is VoiceVerificationResult.Matched &&
            result.profile.role == com.jarvis.assistant.security.voiceid.data.VoiceRole.OWNER &&
            result.score >= AdaptiveVoiceProfileRefiner.DEFAULT_MIN_CONFIDENCE &&
            result.profile.embeddingVectors.isNotEmpty()
        ) {
            val baseCentroid = result.profile.embeddingVectors.first()
            val refined = AdaptiveVoiceProfileRefiner.refineCentroid(
                currentCentroid = baseCentroid,
                newSample = embedding,
                confidence = result.score
            )
            if (refined != null) {
                val updatedVectors = listOf(refined) + result.profile.embeddingVectors.drop(1)
                store.upsertProfile(result.profile.copy(embeddingVectors = updatedVectors))
            }
        }
        return result
    }

    fun checkToolAllowed(
        context: Context,
        toolName: String,
        nowMs: Long = System.currentTimeMillis()
    ): GateDecision {
        val store = VoiceProfileStore(context.applicationContext)
        return evaluate(
            toolName = toolName,
            voiceIdEnabled = store.isVoiceIdEnabled(),
            hasEnrolledProfiles = store.getProfiles().any { it.isEnabled && it.embeddingVectors.isNotEmpty() },
            lastResult = lastResult,
            ageMs = nowMs - lastVerifiedAtMs
        )
    }

    /**
     * Returns true unless Voice ID is actively enabled with enrolled profiles AND the most
     * recent fresh verification was Rejected or matched a non-OWNER voice.
     */
    fun isOwnerVerifiedOrBypassed(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val store = VoiceProfileStore(context.applicationContext)
        if (!store.isVoiceIdEnabled()) return true
        if (store.getProfiles().none { it.isEnabled && it.embeddingVectors.isNotEmpty() }) return true
        val res = lastResult ?: return true
        if (nowMs - lastVerifiedAtMs > SESSION_TTL_MS) return true
        return when (res) {
            is VoiceVerificationResult.Rejected -> false
            is VoiceVerificationResult.Matched -> res.profile.role == com.jarvis.assistant.security.voiceid.data.VoiceRole.OWNER
            is VoiceVerificationResult.Bypassed -> true
        }
    }

    /** Pure-Kotlin gate evaluator safe for JVM unit tests. */
    fun evaluate(
        toolName: String,
        voiceIdEnabled: Boolean,
        hasEnrolledProfiles: Boolean,
        lastResult: VoiceVerificationResult?,
        ageMs: Long
    ): GateDecision {
        if (!voiceIdEnabled || !hasEnrolledProfiles) return GateDecision(true)
        val required = requiredPermissionForTool(toolName) ?: return GateDecision(true)
        if (lastResult == null || ageMs > SESSION_TTL_MS) {
            return GateDecision(true) // No fresh speaker sample attached (e.g., manual UI/tap trigger)
        }
        return when (lastResult) {
            is VoiceVerificationResult.Bypassed -> GateDecision(true)
            is VoiceVerificationResult.Rejected -> GateDecision(false, VoiceIdVerifier.UNKNOWN_VOICE_MESSAGE)
            is VoiceVerificationResult.Matched -> {
                if (VoiceIdVerifier.isPermissionAllowed(lastResult.profile, required)) {
                    GateDecision(true)
                } else {
                    GateDecision(false, VoiceIdVerifier.buildDenialMessage(lastResult.profile))
                }
            }
        }
    }

    /** Maps tool names to their required VoicePermission (null = unrestricted utility). */
    fun requiredPermissionForTool(toolName: String): VoicePermission? = when (toolName) {
        "lock_phone", "disarm_sentry_guard", "lockdown_mode" -> VoicePermission.DEVICE_LOCK_UNLOCK
        "send_whatsapp_message", "send_whatsapp_document", "reply_whatsapp_quick",
        "summarize_whatsapp_unread", "find_and_send_whatsapp", "send_sms",
        "gmail_read", "gmail_draft_send" -> VoicePermission.WHATSAPP_GMAIL_READ_SEND
        "drive_search", "drive_upload_file", "find_local_file", "open_local_item" -> VoicePermission.DRIVE_FILES_ACCESS
        "prepare_ride" -> VoicePermission.RIDE_BOOKING
        "control_music", "media_control", "play_youtube" -> VoicePermission.MUSIC_MEDIA_CONTROL
        "set_alarm", "delete_alarm", "set_timer", "set_reminder", "arm_sentry_guard" -> VoicePermission.ALARM_TIMER_TIME_BATTERY
        "see_camera" -> VoicePermission.GROUP_CAMERA_CAPTURE
        "call_contact", "whatsapp_call" -> VoicePermission.MAKE_PHONE_CALLS
        else -> null
    }
}
