package com.jarvis.assistant.core.agentic

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.ArrayDeque

/**
 * Compact cross-app task state machine tracking multi-app flows
 * (e.g., browser -> extract text -> notes / WhatsApp draft) with a max-8 step ring buffer.
 */
data class CrossAppTaskState(
    val goalId: String,
    val currentPackage: String = "",
    val expectedNextScreen: String = "",
    val extractedValue: String = "",
    val stepHistory: List<String> = emptyList(),
    val status: Status = Status.RUNNING
) {
    enum class Status {
        RUNNING,
        PAUSED_FOR_CONFIRM,
        RECOVERING,
        COMPLETED,
        FAILED
    }

    fun withStep(step: String, nextPackage: String = currentPackage, nextExpected: String = expectedNextScreen): CrossAppTaskState {
        val ring = ArrayDeque(stepHistory)
        ring.addLast(step.take(80))
        while (ring.size > MAX_HISTORY) {
            ring.removeFirst()
        }
        return copy(
            currentPackage = nextPackage,
            expectedNextScreen = nextExpected,
            stepHistory = ring.toList()
        )
    }

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("goal_id", goalId)
        addProperty("current_package", currentPackage)
        addProperty("expected_next_screen", expectedNextScreen)
        addProperty("extracted_value", extractedValue.take(200))
        addProperty("status", status.name)
        add("step_history", JsonArray().apply { stepHistory.forEach { add(it) } })
    }

    companion object {
        const val MAX_HISTORY = 8
    }
}
