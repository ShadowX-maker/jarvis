package com.jarvis.assistant.core.v13

import com.google.gson.JsonObject

/**
 * F.R.I.D.A.Y. v13.0 — Sovereign Execution Contract.
 * Every supervised action, UI step, or tool execution reports one explicit status.
 * Hard invariant: UNKNOWN is NEVER treated as SUCCEEDED.
 */
enum class ExecutionStatus {
    PLANNED,
    RUNNING,
    WAITING_APPROVAL,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    UNKNOWN
}

enum class FailureCategory {
    PERMISSION_DENIED,
    BLOCKED_APP,
    TIMEOUT,
    CANCELLED,
    NETWORK,
    NOT_FOUND,
    UNVERIFIED,
    INVALID_INPUT,
    INTERNAL
}

data class ExecutionOutcome(
    val actionKey: String,
    val status: ExecutionStatus,
    val summary: String,
    val evidence: String = "",
    val failureCategory: FailureCategory? = null,
    val retryable: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
) {
    /** Strict invariant: only explicitly verified SUCCEEDED counts as success. */
    val isVerifiedSuccess: Boolean get() = status == ExecutionStatus.SUCCEEDED

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("action_key", actionKey)
        addProperty("status", status.name)
        addProperty("verified_success", isVerifiedSuccess)
        addProperty("summary", summary)
        if (evidence.isNotBlank()) addProperty("evidence", evidence)
        failureCategory?.let { addProperty("failure_category", it.name) }
        addProperty("retryable", retryable)
        addProperty("timestamp_ms", timestampMs)
    }
}

object ExecutionContract {

    fun classifyFailure(message: String): FailureCategory {
        val m = message.lowercase()
        return when {
            m.contains("cancel") -> FailureCategory.CANCELLED
            m.contains("blocked") || m.contains("banking") || m.contains("upi") -> FailureCategory.BLOCKED_APP
            m.contains("permission") || m.contains("consent") || m.contains("user_confirmed") -> FailureCategory.PERMISSION_DENIED
            m.contains("timeout") || m.contains("timed out") -> FailureCategory.TIMEOUT
            m.contains("network") || m.contains("resolve host") || m.contains("http") || m.contains("offline") -> FailureCategory.NETWORK
            m.contains("not found") || m.contains("missing") || m.contains("nahi mila") || m.contains("nahi mili") -> FailureCategory.NOT_FOUND
            m.contains("invalid") || m.contains("required") -> FailureCategory.INVALID_INPUT
            m.contains("unverified") || m.contains("stall") || m.contains("partial") -> FailureCategory.UNVERIFIED
            else -> FailureCategory.INTERNAL
        }
    }

    fun isRetryable(category: FailureCategory): Boolean = when (category) {
        FailureCategory.NETWORK, FailureCategory.TIMEOUT, FailureCategory.UNVERIFIED -> true
        else -> false
    }
}
