package com.jarvis.assistant.core.v12

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * #2 Goal Intelligence.
 * Tracks multi-step goal progress (`0–100%`), detects obstacles, and swaps in
 * alternate recovery steps without abandoning the entire goal.
 */
object GoalIntelligenceEngine {

    enum class StepState {
        PENDING,
        DONE,
        BLOCKED,
        REPLANNED
    }

    data class GoalStep(
        val id: String,
        val title: String,
        val fallbackTitle: String? = null,
        val state: StepState = StepState.PENDING
    )

    data class ManagedGoal(
        val goalId: String,
        val title: String,
        val steps: List<GoalStep>
    ) {
        val progressPercent: Int
            get() {
                if (steps.isEmpty()) return 0
                val done = steps.count { it.state == StepState.DONE }
                return ((done * 100) / steps.size).coerceIn(0, 100)
            }

        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("goal_id", goalId)
            addProperty("title", title)
            addProperty("progress_percent", progressPercent)
            add("steps", JsonArray().apply {
                steps.forEach { s ->
                    add(JsonObject().apply {
                        addProperty("id", s.id)
                        addProperty("title", s.title)
                        addProperty("state", s.state.name)
                    })
                }
            })
        }
    }

    /**
     * When step [stepId] encounters an obstacle, swap it cleanly with its fallback branch
     * instead of aborting the whole goal.
     */
    fun replanOnObstacle(goal: ManagedGoal, stepId: String): ManagedGoal {
        val updated = goal.steps.map { step ->
            if (step.id == stepId && !step.fallbackTitle.isNullOrBlank()) {
                step.copy(title = step.fallbackTitle, state = StepState.REPLANNED)
            } else if (step.id == stepId) {
                step.copy(state = StepState.BLOCKED)
            } else {
                step
            }
        }
        return goal.copy(steps = updated)
    }

    fun markStepDone(goal: ManagedGoal, stepId: String): ManagedGoal =
        goal.copy(steps = goal.steps.map { if (it.id == stepId) it.copy(state = StepState.DONE) else it })
}
