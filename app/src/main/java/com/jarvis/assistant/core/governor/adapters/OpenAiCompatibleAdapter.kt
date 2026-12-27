package com.jarvis.assistant.core.governor.adapters

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.core.HttpClientPool
import com.jarvis.assistant.core.governor.registry.ApiProviderConfig
import com.jarvis.assistant.core.governor.registry.GovernedRequest
import com.jarvis.assistant.core.governor.registry.GovernedResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Single reusable adapter handling Groq, NVIDIA NIM, DeepSeek, OpenRouter, Together AI,
 * Mistral, or ANY OpenAI-compatible `/v1/chat/completions` provider automatically.
 */
class OpenAiCompatibleAdapter : LlmProviderAdapter {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override suspend fun execute(
        request: GovernedRequest,
        config: ApiProviderConfig,
        apiKey: String,
        effectiveMaxTokens: Int
    ): Result<GovernedResponse> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val endpoint = buildChatCompletionsUrl(config.baseUrl)

        val messages = JsonArray().apply {
            if (request.systemPrompt.isNotBlank()) {
                add(JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", request.systemPrompt)
                })
            }
            request.conversationTurns.forEach { turn ->
                val isAssistant = turn.startsWith("Friday:", true) || turn.startsWith("Assistant:", true)
                val clean = turn.substringAfter(":").trim().ifBlank { turn }
                add(JsonObject().apply {
                    addProperty("role", if (isAssistant) "assistant" else "user")
                    addProperty("content", clean)
                })
            }
            add(JsonObject().apply {
                addProperty("role", "user")
                addProperty("content", request.prompt)
            })
        }

        val payload = JsonObject().apply {
            addProperty("model", config.modelName)
            addProperty("temperature", request.temperature)
            addProperty("max_tokens", effectiveMaxTokens)
            add("messages", messages)
        }

        val httpReq = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        runCatching {
            HttpClientPool.researchClient.newCall(httpReq).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - t0
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ProviderHttpException(resp.code, "${config.displayName} returned HTTP ${resp.code}")
                }
                val root = JsonParser.parseString(body).asJsonObject
                val text = root.getAsJsonArray("choices")?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("message")?.get("content")?.asString?.trim().orEmpty()
                if (text.isBlank()) throw IllegalStateException("${config.displayName} returned empty text.")
                val totalTokens = root.getAsJsonObject("usage")?.get("total_tokens")?.asInt
                    ?: ((request.prompt.length + text.length) / 4).coerceAtLeast(1)

                GovernedResponse(
                    text = text,
                    providerId = config.id,
                    providerName = config.displayName,
                    tierUsed = "TIER2_CLOUD",
                    latencyMs = elapsed,
                    estimatedTokens = totalTokens
                )
            }
        }
    }

    companion object {
        fun buildChatCompletionsUrl(baseUrl: String): String {
            val clean = baseUrl.trim().trimEnd('/')
            return when {
                clean.endsWith("/chat/completions") -> clean
                clean.endsWith("/v1") -> "$clean/chat/completions"
                else -> "$clean/v1/chat/completions"
            }
        }
    }
}
