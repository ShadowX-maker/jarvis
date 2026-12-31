package com.jarvis.assistant.core.v12

import java.util.concurrent.ConcurrentHashMap

/**
 * #3 Self-Learning Intelligence.
 * Records execution outcomes per tool/action key and flags recurring error patterns
 * so F.R.I.D.A.Y. improves reliability over time without extra background services.
 */
object SelfLearningEngine {

    private data class OutcomeStats(
        val successes: Int = 0,
        val failures: Int = 0,
        val lastError: String = ""
    ) {
        val total: Int get() = successes + failures
        val failureRate: Float
            get() = if (total == 0) 0f else failures.toFloat() / total.toFloat()
    }

    private val table = ConcurrentHashMap<String, OutcomeStats>()

    fun recordOutcome(actionKey: String, success: Boolean, errorHint: String = "") {
        val key = actionKey.trim().lowercase()
        if (key.isEmpty()) return
        table.compute(key) { _, prev ->
            val p = prev ?: OutcomeStats()
            OutcomeStats(
                successes = p.successes + if (success) 1 else 0,
                failures = p.failures + if (!success) 1 else 0,
                lastError = if (!success && errorHint.isNotBlank()) errorHint.take(80) else p.lastError
            )
        }
    }

    fun getRecurringProblemActions(minFailures: Int = 2): List<String> =
        table.entries
            .filter { it.value.failures >= minFailures && it.value.failureRate >= 0.4f }
            .sortedByDescending { it.value.failureRate }
            .map { "${it.key} (${it.value.failures}/${it.value.total} failed)" }

    fun clearForTest() {
        table.clear()
    }
}
