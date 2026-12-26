package com.jarvis.assistant.core

import com.google.gson.JsonObject

/**
 * Typed outcome wrapper for all F.R.I.D.A.Y. sub-agents and network pipelines.
 */
sealed class AgentResult<out T> {
    data class Success<T>(
        val data: T,
        val latencyMs: Long = 0L,
        val source: String = ""
    ) : AgentResult<T>()

    data class Partial<T>(
        val data: T,
        val warning: String,
        val latencyMs: Long = 0L
    ) : AgentResult<T>()

    data class Failure(
        val code: String,
        val message: String,
        val retryable: Boolean = false,
        val latencyMs: Long = 0L
    ) : AgentResult<Nothing>()

    val isSuccess: Boolean get() = this is Success || this is Partial

    fun getOrNull(): T? = when (this) {
        is Success -> data
        is Partial -> data
        is Failure -> null
    }

    fun toErrorJson(): JsonObject = when (this) {
        is Failure -> JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", code)
            addProperty("hint", message)
            addProperty("retryable", retryable)
            addProperty("latency_ms", latencyMs)
        }
        else -> JsonObject().apply { addProperty("ok", true) }
    }
}
