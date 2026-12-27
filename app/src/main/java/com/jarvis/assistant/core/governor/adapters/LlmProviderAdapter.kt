package com.jarvis.assistant.core.governor.adapters

import com.jarvis.assistant.core.governor.registry.ApiProviderConfig
import com.jarvis.assistant.core.governor.registry.GovernedRequest
import com.jarvis.assistant.core.governor.registry.GovernedResponse

/**
 * Common adapter contract so ApiGovernor can invoke ANY LLM or search provider
 * (Gemini, Groq, NVIDIA NIM, DeepSeek, OpenRouter, Together, Tavily, or future REST APIs)
 * without hardcoding provider names in routing logic.
 */
interface LlmProviderAdapter {
    suspend fun execute(
        request: GovernedRequest,
        config: ApiProviderConfig,
        apiKey: String,
        effectiveMaxTokens: Int
    ): Result<GovernedResponse>
}

/**
 * Typed HTTP failure carrying status code so ApiGovernor can place providers returning
 * HTTP 429 or 5xx on a short cooldown and automatically fail over to the next candidate.
 */
class ProviderHttpException(
    val statusCode: Int,
    override val message: String,
    val retryable: Boolean = statusCode == 429 || statusCode >= 500
) : RuntimeException(message)
