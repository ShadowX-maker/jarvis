package com.jarvis.assistant.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks visible multi-step execution state for the Home Screen HUD card (#12).
 * Shows each active step, its status (running / done / waiting / failed), and clears on demand.
 */
object AgentPlanTracker {

    enum class StepStatus { RUNNING, DONE, WAITING, FAILED }

    data class PlanStep(
        val id: Int,
        val label: String,
        val status: StepStatus
    )

    data class PlanSnapshot(
        val title: String,
        val steps: List<PlanStep>,
        val updatedAtMs: Long
    )

    private val _planFlow = MutableStateFlow<PlanSnapshot?>(null)
    val planFlow: StateFlow<PlanSnapshot?> = _planFlow.asStateFlow()

    private const val MAX_STEPS = 8

    @Synchronized
    fun recordToolStep(toolName: String, displayLabel: String, status: StepStatus) {
        val label = displayLabel.trim().ifBlank { toolName.replace('_', ' ') }
        val now = System.currentTimeMillis()
        val current = _planFlow.value
        val existing = if (current == null || now - current.updatedAtMs > STALE_MS) {
            mutableListOf()
        } else {
            current.steps.toMutableList()
        }

        val lastRunning = existing.indexOfLast { it.status == StepStatus.RUNNING && it.label == label }
        if (lastRunning >= 0 && status != StepStatus.RUNNING) {
            existing[lastRunning] = existing[lastRunning].copy(status = status)
        } else {
            val nextId = (existing.maxOfOrNull { it.id } ?: 0) + 1
            existing.add(PlanStep(id = nextId, label = label, status = status))
            while (existing.size > MAX_STEPS) {
                existing.removeAt(0)
            }
        }

        _planFlow.value = PlanSnapshot(
            title = current?.title?.takeIf { now - current.updatedAtMs <= STALE_MS } ?: "Execution HUD",
            steps = existing.toList(),
            updatedAtMs = now
        )
    }

    @Synchronized
    fun startPlan(title: String, stepLabels: List<String>) {
        val clean = stepLabels.map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_STEPS)
        if (clean.isEmpty()) return
        val steps = clean.mapIndexed { idx, label ->
            PlanStep(
                id = idx + 1,
                label = label,
                status = if (idx == 0) StepStatus.RUNNING else StepStatus.WAITING
            )
        }
        _planFlow.value = PlanSnapshot(
            title = title.trim().ifBlank { "Multi-Step Plan" }.take(48),
            steps = steps,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    @Synchronized
    fun clear() {
        _planFlow.value = null
    }

    private const val STALE_MS = 10 * 60_000L
}
