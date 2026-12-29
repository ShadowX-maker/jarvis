package com.jarvis.assistant.accessibility.perception

/**
 * Tracks consecutive `SCREEN_UNCHANGED` outcomes from `ScreenDiffEngine`.
 * After `2` consecutive stalls, requests a low-res Vision fallback, capped at
 * `3` total Vision escalations per goal to protect `ApiGovernor` token budget.
 */
class DiffStallEscalator(
    private val stallThreshold: Int = DEFAULT_STALL_THRESHOLD,
    private val maxVisionEscalations: Int = DEFAULT_MAX_VISION_ESCALATIONS
) {
    enum class StallDecision {
        CONTINUE_LOCAL,
        ESCALATE_VISION,
        ABORT_CAP_REACHED
    }

    var consecutiveStalls: Int = 0
        private set
    var visionEscalationsUsed: Int = 0
        private set

    fun recordOutcome(unchanged: Boolean): StallDecision {
        if (!unchanged) {
            consecutiveStalls = 0
            return StallDecision.CONTINUE_LOCAL
        }
        consecutiveStalls++
        if (consecutiveStalls < stallThreshold) {
            return StallDecision.CONTINUE_LOCAL
        }
        consecutiveStalls = 0
        return if (visionEscalationsUsed < maxVisionEscalations) {
            visionEscalationsUsed++
            StallDecision.ESCALATE_VISION
        } else {
            StallDecision.ABORT_CAP_REACHED
        }
    }

    fun reset() {
        consecutiveStalls = 0
        visionEscalationsUsed = 0
    }

    companion object {
        const val DEFAULT_STALL_THRESHOLD = 2
        const val DEFAULT_MAX_VISION_ESCALATIONS = 3
    }
}
