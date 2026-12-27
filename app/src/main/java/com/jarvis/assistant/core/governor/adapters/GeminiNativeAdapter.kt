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
 * Native Google Gemini REST adapter executing against generateContent via HttpClientPool.
 */
class GeminiNativeAdapter : LlmProviderAdapter {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override suspend fun execute(
        request: GovernedRequest,
        config: ApiProviderConfig,
        apiKey: String,
        effectiveMaxTokens: Int
    ): Result<GovernedResponse> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val base = config.baseUrl.trim().trimEnd('/')
        val url = "$base/v1beta/models/${config.modelName}:generateContent?key=$apiKey"

        val payload = JsonObject().apply {
            if (request.systemPrompt.isNotBlank()) {
                add("systemInstruction", JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", request.systemPrompt) })
                    })
                })
            }
            val fullUserText = if (request.conversationTurns.isNotEmpty()) {
                buildString {
                    appendLine("Recent turns:")
                    request.conversationTurns.forEach { appendLine(it) }
                    appendLine()
                    append(request.prompt)
                }
            } else request.prompt
            add("contents", JsonArray().apply {
                add(JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", fullUserText) })
                    })
                })
            })
            add("generationConfig", JsonObject().apply {
                addProperty("temperature", request.temperature)
                addProperty("maxOutputTokens", effectiveMaxTokens)
                if (config.modelName.startsWith("gemini-2.5")) {
                    add("thinkingConfig", JsonObject().apply { addProperty("thinkingBudget", 0) })
                }
            })
        }

        val httpReq = Request.Builder()
            .url(url)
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
                val text = root.getAsJsonArray("candidates")?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("content")?.getAsJsonArray("parts")?.firstOrNull()?.asJsonObject
                    ?.get("text")?.asString?.trim().orEmpty()
                if (text.isBlank()) throw IllegalStateException("${config.displayName} returned empty text.")
                val estTokens = root.getAsJsonObject("usageMetadata")?.get("totalTokenCount")?.asInt
                    ?: ((request.prompt.length + text.length) / 4).coerceAtLeast(1)

                GovernedResponse(
                    text = text,
                    providerId = config.id,
                    providerName = config.displayName,
                    tierUsed = "TIER2_CLOUD",
                    latencyMs = elapsed,
                    estimatedTokens = estTokens
                )
            }
        }
    }
}
