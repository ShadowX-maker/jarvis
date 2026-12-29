package com.jarvis.assistant.voice

/**
 * Lightweight on-device acoustic stress & speaking-pace adapter.
 * Estimates whether Boss sounds rushed/stressed from speaking rate (WPM) and
 * normalized RMS energy trends so F.R.I.D.A.Y. can switch to calm, concise replies.
 */
object SpeechStressAdapter {

    enum class ToneMode(val promptHint: String) {
        NORMAL("Normal warm conversational tone."),
        CALM_CONCISE("Boss sounds rushed/stressed — reply in 1 calm, crisp, direct sentence with zero fluff."),
        RELAXED("Boss is relaxed — natural friendly pacing allowed.")
    }

    data class StressEstimate(
        val mode: ToneMode,
        val wordsPerMinute: Int,
        val energyLevel: Float,
        val reason: String
    )

    fun estimate(
        wordCount: Int,
        durationMs: Long,
        avgRmsNormalized: Float
    ): StressEstimate {
        val safeMinutes = (durationMs.coerceAtLeast(500L) / 60_000.0)
        val wpm = (wordCount / safeMinutes).toInt().coerceIn(0, 400)
        val energy = avgRmsNormalized.coerceIn(0f, 1f)

        return when {
            wpm >= 175 && energy >= 0.55f -> StressEstimate(
                mode = ToneMode.CALM_CONCISE,
                wordsPerMinute = wpm,
                energyLevel = energy,
                reason = "High speaking pace ($wpm WPM) + elevated voice energy"
            )
            wpm >= 195 -> StressEstimate(
                mode = ToneMode.CALM_CONCISE,
                wordsPerMinute = wpm,
                energyLevel = energy,
                reason = "Very fast speaking pace ($wpm WPM)"
            )
            wpm in 1..105 && energy < 0.35f -> StressEstimate(
                mode = ToneMode.RELAXED,
                wordsPerMinute = wpm,
                energyLevel = energy,
                reason = "Calm, relaxed pacing ($wpm WPM)"
            )
            else -> StressEstimate(
                mode = ToneMode.NORMAL,
                wordsPerMinute = wpm,
                energyLevel = energy,
                reason = "Standard conversational pace ($wpm WPM)"
            )
        }
    }
}
