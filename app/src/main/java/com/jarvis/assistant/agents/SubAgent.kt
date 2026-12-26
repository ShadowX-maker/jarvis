package com.jarvis.assistant.agents

import com.jarvis.assistant.core.AgentResult

/**
 * Common interface for all specialized F.R.I.D.A.Y. sub-agents orchestrated in parallel.
 */
interface SubAgent<Req, Res> {
    val name: String
    suspend fun execute(request: Req): AgentResult<Res>
}

/**
 * Streamed status update emitted by OrchestratorAgent to the voice/UI layer.
 */
data class AgentProgressUpdate(
    val agentName: String,
    val status: String,
    val timestampMs: Long = System.currentTimeMillis()
)
