package com.jarvis.assistant.agents.swarm

import com.google.gson.JsonObject

/**
 * Core data models for F.R.I.D.A.Y.'s Dynamic Parallel Sub-Agent Swarm Dispatcher.
 */
enum class SwarmAgentType {
    RESEARCH,
    DOCUMENT,
    FILE_FINDER,
    WHATSAPP,
    GOOGLE_WORKSPACE,
    SYSTEM,
    MEDIA,
    RIDE_BOOKING,
    MEMORY
}

enum class AgentWorkerState {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class SwarmTask(
    val id: String,
    val title: String,
    val agentType: SwarmAgentType,
    val parameters: JsonObject = JsonObject(),
    val dependsOn: List<String> = emptyList(),
    val priority: Int = 5,
    val timeoutMs: Long = 15_000L
)

data class SwarmWorkerStatus(
    val taskId: String,
    val title: String,
    val agentType: SwarmAgentType,
    val state: AgentWorkerState,
    val elapsedMs: Long = 0L,
    val shortSummary: String = "",
    val error: String? = null
)

data class SwarmRunSnapshot(
    val runId: String,
    val prompt: String,
    val totalTasks: Int,
    val completedCount: Int,
    val failedCount: Int,
    val workers: List<SwarmWorkerStatus>,
    val isFinished: Boolean
)
