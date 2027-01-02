package com.jarvis.assistant.accessibility.action

import com.jarvis.assistant.accessibility.perception.DiffStallEscalator
import com.jarvis.assistant.accessibility.perception.ScreenDiffEngine
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.coroutineContext

/**
 * Skydive-style speculative UI action runner.
 * Chains 2–4 predictable UI steps in one tight local loop without an LLM round-trip
 * between each tap, validating every step against expected UI state deltas.
 * Strictly blocks destructive labels (`Delete`, `Uninstall`, `Pay`, `Send`, `Transfer`).
 */
object SpeculativeActionRunner {

    private val DESTRUCTIVE_LABELS = setOf(
        "delete", "uninstall", "pay", "pay now", "place order", "checkout",
        "send", "transfer", "confirm booking", "book now", "erase", "₹"
    )

    data class ChainStep(
        val actionType: String,
        val targetLabel: String,
        val value: String = "",
        val requiresConfirmation: Boolean = false
    )

    data class ChainStatus(
        val active: Boolean = false,
        val goal: String = "",
        val currentStep: Int = 0,
        val totalSteps: Int = 0,
        val mode: String = "LOCAL",
        val lastMessage: String = ""
    )

    data class ChainResult(
        val completed: Boolean,
        val executedSteps: Int,
        val totalSteps: Int,
        val needsVisionEscalation: Boolean,
        val blockedBySafety: Boolean,
        val message: String
    ) {
        val executionStatus: com.jarvis.assistant.core.v13.ExecutionStatus
            get() = when {
                blockedBySafety -> com.jarvis.assistant.core.v13.ExecutionStatus.WAITING_APPROVAL
                completed -> com.jarvis.assistant.core.v13.ExecutionStatus.SUCCEEDED
                needsVisionEscalation -> com.jarvis.assistant.core.v13.ExecutionStatus.UNKNOWN
                message.contains("cancel", ignoreCase = true) -> com.jarvis.assistant.core.v13.ExecutionStatus.CANCELLED
                else -> com.jarvis.assistant.core.v13.ExecutionStatus.FAILED
            }
    }

    private val _status = MutableStateFlow(ChainStatus())
    val status: StateFlow<ChainStatus> = _status.asStateFlow()

    private val _cancelRequested = MutableStateFlow(false)
    val cancelRequestedFlow: StateFlow<Boolean> = _cancelRequested.asStateFlow()

    fun requestCancel() {
        _cancelRequested.value = true
        _status.value = _status.value.copy(active = false, lastMessage = "Cancelled by Boss")
    }

    fun isDestructiveLabel(label: String): Boolean {
        val lower = label.trim().lowercase()
        return DESTRUCTIVE_LABELS.any { lower == it || lower.contains(it) }
    }

    /**
     * Execute a bounded local action chain (`max 4` steps).
     * Aborts immediately on destructive/payment target (unless [userConfirmed] is true),
     * cancellation via [cancelRequestedFlow], or 2 consecutive stalls.
     */
    suspend fun runChain(
        goal: String,
        steps: List<ChainStep>,
        allowVisionFallback: Boolean = true,
        escalator: DiffStallEscalator = DiffStallEscalator(),
        userConfirmed: Boolean = false,
        stepExecutor: suspend (ChainStep) -> Boolean,
        screenUnchangedCheck: suspend () -> Boolean = { false }
    ): ChainResult {
        _cancelRequested.value = false
        val bounded = steps.take(4)
        if (bounded.isEmpty()) {
            return ChainResult(false, 0, 0, false, false, "Koi UI steps provide nahi kiye gaye.")
        }

        escalator.reset()
        _status.value = ChainStatus(
            active = true,
            goal = goal,
            currentStep = 0,
            totalSteps = bounded.size,
            mode = "LOCAL",
            lastMessage = "Starting local chain"
        )

        var executed = 0
        for ((index, step) in bounded.withIndex()) {
            coroutineContext.ensureActive()
            if (_cancelRequested.value) {
                _status.value = ChainStatus(active = false, goal = goal, currentStep = executed, totalSteps = bounded.size, mode = "LOCAL", lastMessage = "Cancelled")
                return ChainResult(false, executed, bounded.size, false, false, "UI chain cancelled by user.")
            }

            if (!userConfirmed && (step.requiresConfirmation || isDestructiveLabel(step.targetLabel))) {
                _status.value = ChainStatus(active = false, goal = goal, currentStep = executed, totalSteps = bounded.size, mode = "LOCAL", lastMessage = "Paused: confirmation needed")
                return ChainResult(
                    completed = false,
                    executedSteps = executed,
                    totalSteps = bounded.size,
                    needsVisionEscalation = false,
                    blockedBySafety = true,
                    message = "Safety gate paused before '${step.targetLabel}'. Boss confirmation required."
                )
            }

            _status.value = _status.value.copy(currentStep = index + 1, mode = "LOCAL", lastMessage = "${step.actionType}: ${step.targetLabel}")
            val ok = stepExecutor(step)
            executed++

            val unchanged = !ok || screenUnchangedCheck()
            val decision = escalator.recordOutcome(unchanged = unchanged)
            if (decision == DiffStallEscalator.StallDecision.ESCALATE_VISION && allowVisionFallback) {
                _status.value = _status.value.copy(mode = "VISION", lastMessage = "Screen stalled — escalating to Vision")
                return ChainResult(
                    completed = false,
                    executedSteps = executed,
                    totalSteps = bounded.size,
                    needsVisionEscalation = true,
                    blockedBySafety = false,
                    message = "Screen stalled twice — escalating to low-res Vision fallback."
                )
            } else if (decision == DiffStallEscalator.StallDecision.ABORT_CAP_REACHED) {
                _status.value = ChainStatus(active = false, goal = goal, currentStep = executed, totalSteps = bounded.size, mode = "LOCAL", lastMessage = "Vision cap reached")
                return ChainResult(
                    completed = false,
                    executedSteps = executed,
                    totalSteps = bounded.size,
                    needsVisionEscalation = false,
                    blockedBySafety = false,
                    message = "Stalled and max vision fallback cap (3) reached."
                )
            }
        }

        _status.value = ChainStatus(active = false, goal = goal, currentStep = executed, totalSteps = bounded.size, mode = "LOCAL", lastMessage = "Completed")
        return ChainResult(
            completed = true,
            executedSteps = executed,
            totalSteps = bounded.size,
            needsVisionEscalation = false,
            blockedBySafety = false,
            message = "Completed $executed/${bounded.size} local UI steps for '$goal'."
        )
    }

    /**
     * Quick helper verifying if a `ScreenDiffEngine.DiffOutput` represents an unchanged screen.
     */
    fun isUnchanged(diff: ScreenDiffEngine.DiffOutput): Boolean = diff.mode == "UNCHANGED"
}
