package com.jarvis.assistant.core.agentic.models

/**
 * Core data models for F.R.I.D.A.Y. Autonomous Agentic Brain (core/agentic/).
 */
enum class TaskStatus {
    PENDING,
    RUNNING,
    DONE,
    WAITING_CONFIRM,
    RECOVERED,
    FAILED,
    CANCELLED
}

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preference"),
    CONTACT_ALIAS("Contact"),
    ROUTINE("Routine"),
    PROJECT("Project"),
    FACT("Fact")
}

data class SubTaskNode(
    val id: String,
    val title: String,
    val toolName: String,
    val args: Map<String, String> = emptyMap(),
    val dependsOn: List<String> = emptyList(),
    val requiresConfirmation: Boolean = false,
    val fallbackStrategy: String = "",
    val status: TaskStatus = TaskStatus.PENDING,
    val outputSummary: String = "",
    val error: String? = null,
    val attempts: Int = 0,
    val elapsedMs: Long = 0L
)

data class GoalTask(
    val goalId: String,
    val userGoal: String,
    val steps: List<SubTaskNode>,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ExecutionTrace(
    val stepId: String,
    val toolName: String,
    val phase: String, // "ACT" | "VERIFY" | "RECOVER" | "CONFIRM"
    val status: TaskStatus,
    val detail: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class MemoryEntry(
    val id: Long = 0L,
    val category: MemoryCategory = MemoryCategory.FACT,
    val key: String,
    val value: String,
    val confidence: Float = 0.85f,
    val lastUsedAt: Long = System.currentTimeMillis(),
    val hitCount: Int = 1,
    val isPinned: Boolean = false
)

data class ProactiveTrigger(
    val id: String,
    val title: String,
    val message: String,
    val suggestedAction: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

data class AgenticRunSnapshot(
    val goalId: String,
    val userGoal: String,
    val steps: List<SubTaskNode>,
    val activeStepIndex: Int = -1,
    val isPaused: Boolean = false,
    val isFinished: Boolean = false,
    val awaitingConfirmationStepId: String? = null,
    val confirmationPrompt: String? = null,
    val finalSummary: String = "",
    val traces: List<ExecutionTrace> = emptyList()
)
