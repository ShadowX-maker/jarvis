package com.jarvis.assistant.core.v11

import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap

/**
 * Module #5: Self-Verification & Recovery Intelligence.
 * Prevents duplicate action execution, verifies screen/result state honestly
 * (never reports success if unverified!), and tracks compact action history.
 */
object SelfVerificationEngine {

    private const val DUPLICATE_WINDOW_MS = 3_000L
    private const val MAX_HISTORY = 25

    enum class VerificationStatus {
        VERIFIED,
        PARTIAL,
        WRONG_SCREEN,
        DUPLICATE_BLOCKED,
        FAILED
    }

    data class VerificationRecord(
        val actionKey: String,
        val status: VerificationStatus,
        val confidence: Float,
        val summary: String,
        val timestampMs: Long = System.currentTimeMillis()
    ) {
        val executionStatus: com.jarvis.assistant.core.v13.ExecutionStatus
            get() = when (status) {
                VerificationStatus.VERIFIED -> com.jarvis.assistant.core.v13.ExecutionStatus.SUCCEEDED
                VerificationStatus.PARTIAL -> com.jarvis.assistant.core.v13.ExecutionStatus.UNKNOWN
                VerificationStatus.DUPLICATE_BLOCKED -> com.jarvis.assistant.core.v13.ExecutionStatus.CANCELLED
                VerificationStatus.WRONG_SCREEN, VerificationStatus.FAILED -> com.jarvis.assistant.core.v13.ExecutionStatus.FAILED
            }
    }

    private val lastActionTimes = ConcurrentHashMap<String, Long>()
    private val history = ArrayDeque<VerificationRecord>(MAX_HISTORY)

    fun isDuplicate(actionKey: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = lastActionTimes[actionKey] ?: return false
        return (nowMs - last) < DUPLICATE_WINDOW_MS
    }

    @Synchronized
    fun verifyAction(
        actionKey: String,
        executedOk: Boolean,
        expectedPackage: String? = null,
        actualPackage: String? = null,
        evidenceConfirmed: Boolean = executedOk,
        nowMs: Long = System.currentTimeMillis()
    ): VerificationRecord {
        if (isDuplicate(actionKey, nowMs)) {
            return record(
                VerificationRecord(actionKey, VerificationStatus.DUPLICATE_BLOCKED, 1.0f, "Duplicate action blocked within 3s window.", nowMs)
            )
        }
        lastActionTimes[actionKey] = nowMs

        val wrongScreen = !expectedPackage.isNullOrBlank() &&
            !actualPackage.isNullOrBlank() &&
            !expectedPackage.equals(actualPackage, ignoreCase = true)

        val result = when {
            wrongScreen -> VerificationRecord(
                actionKey, VerificationStatus.WRONG_SCREEN, 0.2f,
                "Expected '$expectedPackage' but screen shows '$actualPackage'.", nowMs
            )
            !executedOk -> VerificationRecord(
                actionKey, VerificationStatus.FAILED, 0.1f,
                "Action '$actionKey' did not succeed — retry or fallback recommended.", nowMs
            )
            evidenceConfirmed -> VerificationRecord(
                actionKey, VerificationStatus.VERIFIED, 0.95f,
                "Action '$actionKey' executed and verified.", nowMs
            )
            else -> VerificationRecord(
                actionKey, VerificationStatus.PARTIAL, 0.55f,
                "Action '$actionKey' fired, but outcome could not be confirmed yet.", nowMs
            )
        }
        return record(result)
    }

    private fun record(rec: VerificationRecord): VerificationRecord {
        history.addFirst(rec)
        while (history.size > MAX_HISTORY) history.removeLast()
        if (rec.status != VerificationStatus.DUPLICATE_BLOCKED) {
            com.jarvis.assistant.core.v12.SelfLearningEngine.recordOutcome(
                actionKey = rec.actionKey,
                success = rec.status == VerificationStatus.VERIFIED,
                errorHint = if (rec.status == VerificationStatus.VERIFIED) "" else rec.summary
            )
        }
        return rec
    }

    @Synchronized
    fun recentHistory(limit: Int = 10): List<VerificationRecord> =
        history.toList().take(limit)

    fun clearForTest() {
        lastActionTimes.clear()
        history.clear()
    }
}
