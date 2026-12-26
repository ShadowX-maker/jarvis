package com.jarvis.assistant.core

import kotlinx.coroutines.withTimeoutOrNull

/**
 * Executes primary -> fallback provider lambdas with strict per-call timeout
 * so HTTP 429 quota limits or slow endpoints (>4s) fail over instantaneously.
 */
object ApiFailoverExecutor {

    data class ProviderCall<T>(
        val name: String,
        val timeoutMs: Long = 4_500L,
        val block: suspend () -> AgentResult<T>
    )

    suspend fun <T> execute(calls: List<ProviderCall<T>>): AgentResult<T> {
        val overallStart = System.currentTimeMillis()
        var lastFailure: AgentResult.Failure? = null

        for (call in calls) {
            val t0 = System.currentTimeMillis()
            val outcome = runCatching {
                withTimeoutOrNull(call.timeoutMs) { call.block() }
                    ?: AgentResult.Failure(
                        code = "${call.name}_timeout",
                        message = "${call.name} exceeded ${call.timeoutMs}ms.",
                        retryable = true,
                        latencyMs = System.currentTimeMillis() - t0
                    )
            }.getOrElse { err ->
                AgentResult.Failure(
                    code = "${call.name}_exception",
                    message = err.message ?: "${call.name} failed unexpectedly.",
                    retryable = true,
                    latencyMs = System.currentTimeMillis() - t0
                )
            }

            if (outcome is AgentResult.Success || outcome is AgentResult.Partial) {
                return outcome
            }
            lastFailure = outcome as AgentResult.Failure
            if (!outcome.retryable) break
        }

        val elapsed = System.currentTimeMillis() - overallStart
        return lastFailure?.copy(latencyMs = elapsed)
            ?: AgentResult.Failure("no_provider", "No API providers configured.", false, elapsed)
    }
}
