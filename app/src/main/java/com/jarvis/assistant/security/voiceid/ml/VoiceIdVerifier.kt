package com.jarvis.assistant.security.voiceid.ml

import com.jarvis.assistant.security.voiceid.data.VoicePermission
import com.jarvis.assistant.security.voiceid.data.VoiceProfile
import com.jarvis.assistant.security.voiceid.data.VoiceRole
import com.jarvis.assistant.security.voiceid.data.VoiceVerificationResult
import kotlin.math.sqrt

/**
 * Pure-Kotlin cosine-similarity speaker verifier + role-based permission gate.
 * Designed to sit BEFORE LocalIntentRouter and ApiGovernor so rejected unknown voices
 * consume ZERO API tokens and trigger zero device actions.
 */
object VoiceIdVerifier {

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || b.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom <= 1e-8) 0f else (dot / denom).toFloat().coerceIn(-1f, 1f)
    }

    fun verify(
        incomingEmbedding: FloatArray,
        profiles: List<VoiceProfile>,
        voiceIdEnabled: Boolean,
        globalThreshold: Float = 0.72f
    ): VoiceVerificationResult {
        if (!voiceIdEnabled) return VoiceVerificationResult.Bypassed
        val active = profiles.filter { it.isEnabled && it.embeddingVectors.isNotEmpty() }
        if (active.isEmpty()) return VoiceVerificationResult.Bypassed

        val scored = active.map { profile ->
            val bestForProfile = profile.embeddingVectors.maxOf { enrolled ->
                cosineSimilarity(incomingEmbedding, enrolled)
            }
            profile to bestForProfile
        }.sortedByDescending { it.second }

        val (bestProfile, bestScore) = scored.first()
        val runnerUp = scored.getOrNull(1)?.second ?: 0f
        val threshold = maxOf(globalThreshold.coerceIn(0.60f, 0.85f), bestProfile.similarityThreshold.coerceIn(0.60f, 0.85f))

        return if (bestScore >= threshold) {
            VoiceVerificationResult.Matched(
                profile = bestProfile,
                score = bestScore,
                marginOverRunnerUp = (bestScore - runnerUp).coerceAtLeast(0f)
            )
        } else {
            VoiceVerificationResult.Rejected(
                bestScore = bestScore,
                closestName = bestProfile.displayName
            )
        }
    }

    fun isPermissionAllowed(
        profile: VoiceProfile,
        required: VoicePermission?
    ): Boolean {
        if (required == null) return true
        if (profile.role == VoiceRole.OWNER) return true
        return required in profile.allowedPermissions
    }

    fun buildDenialMessage(profile: VoiceProfile): String =
        "Sorry ${profile.displayName}, yeh action sirf Boss allow kar sakte hain."

    const val UNKNOWN_VOICE_MESSAGE = "Sorry, main sirf approved voices par kaam karti hoon."
}
