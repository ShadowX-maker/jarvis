package com.jarvis.assistant.agents

import com.google.gson.JsonObject
import com.jarvis.assistant.core.AgentResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight sub-agent wrapping local Android tool execution on Dispatchers.IO.
 */
class SystemToolAgent(
    private val executor: (toolName: String, args: JsonObject) -> JsonObject
) : SubAgent<SystemToolAgent.ToolCallRequest, JsonObject> {

    data class ToolCallRequest(
        val toolName: String,
        val args: JsonObject = JsonObject()
    )

    override val name: String = "SystemToolAgent"

    override suspend fun execute(request: ToolCallRequest): AgentResult<JsonObject> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        runCatching {
            val res = executor(request.toolName, request.args)
            val elapsed = System.currentTimeMillis() - t0
            if (res.get("ok")?.asBoolean == true) {
                AgentResult.Success(res, elapsed, request.toolName)
            } else {
                AgentResult.Failure(
                    code = res.get("error")?.asString ?: "tool_failed",
                    message = res.get("hint")?.asString ?: "Tool ${request.toolName} failed.",
                    retryable = false,
                    latencyMs = elapsed
                )
            }
        }.getOrElse { err ->
            AgentResult.Failure(
                code = "system_tool_error",
                message = err.message ?: "Failed executing ${request.toolName}",
                retryable = false,
                latencyMs = System.currentTimeMillis() - t0
            )
        }
    }
}
