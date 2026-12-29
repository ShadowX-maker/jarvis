package com.jarvis.assistant.accessibility.macros

import java.util.concurrent.ConcurrentHashMap

/**
 * Self-learning macro recorder that observes UI action steps and detects repeated
 * 3-step sequences (`>= 2` occurrences) to propose saving as 0-token local macros.
 */
object MacroSequenceLearner {

    private const val WINDOW_SIZE = 3
    private const val PROMOTION_THRESHOLD = 2

    private val recentSteps = ArrayDeque<String>()
    private val sequenceCounts = ConcurrentHashMap<String, Int>()

    data class MacroCandidate(
        val steps: List<String>,
        val seenCount: Int
    ) {
        val signature: String get() = steps.joinToString(" -> ")
    }

    @Synchronized
    fun recordStep(actionType: String, targetLabel: String): MacroCandidate? {
        val step = "${actionType.trim().lowercase()}:${targetLabel.trim().lowercase().take(24)}"
        recentSteps.addLast(step)
        while (recentSteps.size > WINDOW_SIZE) {
            recentSteps.removeFirst()
        }
        if (recentSteps.size < WINDOW_SIZE) return null

        val list = recentSteps.toList()
        val key = list.joinToString(" -> ")
        val count = (sequenceCounts[key] ?: 0) + 1
        sequenceCounts[key] = count
        return if (count >= PROMOTION_THRESHOLD) MacroCandidate(list, count) else null
    }

    @Synchronized
    fun clear() {
        recentSteps.clear()
        sequenceCounts.clear()
    }
}
