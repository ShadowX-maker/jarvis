package com.jarvis.assistant.agents

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.core.AgentResult
import com.jarvis.assistant.core.ApiFailoverExecutor
import com.jarvis.assistant.core.HttpClientPool
import com.jarvis.assistant.data.JarvisPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Ultra-fast routing brain: sends quick classification, formatting, and structured JSON
 * drafting to Groq (Llama 3.1 8B) first, automatically failing over to Gemini Flash on
 * HTTP 429, missing key, or >4.5s timeout.
 */
class SpeedRouterAgent(private val prefs: JarvisPreferences) : SubAgent<SpeedRouterAgent.PromptRequest, String> {

    data class PromptRequest(
        val systemPrompt: String,
        val userPrompt: String,
        val maxTokens: Int = 700,
        val temperature: Float = 0.2f,
        val preferFastGroq: Boolean = true,
        val timeoutMs: Long = 5_500L
    )

    override val name: String = "SpeedRouterAgent"

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override suspend fun execute(request: PromptRequest): AgentResult<String> = withContext(Dispatchers.IO) {
        val groqKey = prefs.getGroqApiKey()
        val geminiKey = prefs.getApiKey()

        val providers = mutableListOf<ApiFailoverExecutor.ProviderCall<String>>()
        if (request.preferFastGroq && !groqKey.isNullOrBlank()) {
            providers.add(ApiFailoverExecutor.ProviderCall("groq", request.timeoutMs) { callGroq(groqKey, request) })
        }
        if (!geminiKey.isNullOrBlank()) {
            providers.add(ApiFailoverExecutor.ProviderCall("gemini", request.timeoutMs + 2_000L) { callGemini(geminiKey, request) })
        }
        if (!request.preferFastGroq && !groqKey.isNullOrBlank()) {
            providers.add(ApiFailoverExecutor.ProviderCall("groq", request.timeoutMs) { callGroq(groqKey, request) })
        }

        if (providers.isEmpty()) {
            return@withContext AgentResult.Failure(
                code = "api_keys_missing",
                message = "Configure Gemini or Groq API key in Settings -> API Keys.",
                retryable = false
            )
        }
        ApiFailoverExecutor.execute(providers)
    }

    private fun callGroq(apiKey: String, req: PromptRequest): AgentResult<String> {
        val t0 = System.currentTimeMillis()
        val payload = JsonObject().apply {
            addProperty("model", "llama-3.1-8b-instant")
            addProperty("temperature", req.temperature)
            addProperty("max_tokens", req.maxTokens)
            add("messages", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "system")
                    addProperty("content", req.systemPrompt)
                })
                add(JsonObject().apply {
                    addProperty("role", "user")
                    addProperty("content", req.userPrompt)
                })
            })
        }
        val httpReq = Request.Builder()
            .url("${HttpClientPool.proxyConfig.groqBaseUrl}/openai/v1/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        return runCatching {
            HttpClientPool.researchClient.newCall(httpReq).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - t0
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val retryable = resp.code == 429 || resp.code >= 500
                    return AgentResult.Failure("groq_http_${resp.code}", "Groq returned HTTP ${resp.code}", retryable, elapsed)
                }
                val root = JsonParser.parseString(body).asJsonObject
                val text = root.getAsJsonArray("choices")?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("message")?.get("content")?.asString?.trim().orEmpty()
                if (text.isEmpty()) AgentResult.Failure("groq_empty", "Groq returned empty output", true, elapsed)
                else AgentResult.Success(text, elapsed, "groq")
            }
        }.getOrElse { err ->
            AgentResult.Failure("groq_io", err.message ?: "Groq network error", true, System.currentTimeMillis() - t0)
        }
    }

    private fun callGemini(apiKey: String, req: PromptRequest): AgentResult<String> {
        val t0 = System.currentTimeMillis()
        val payload = JsonObject().apply {
            add("systemInstruction", JsonObject().apply {
                add("parts", JsonArray().apply {
                    add(JsonObject().apply { addProperty("text", req.systemPrompt) })
                })
            })
            add("contents", JsonArray().apply {
                add(JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", req.userPrompt) })
                    })
                })
            })
            add("generationConfig", JsonObject().apply {
                addProperty("temperature", req.temperature)
                addProperty("maxOutputTokens", req.maxTokens)
            })
        }
        val url = "${HttpClientPool.proxyConfig.geminiBaseUrl}/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey"
        val httpReq = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        return runCatching {
            HttpClientPool.researchClient.newCall(httpReq).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - t0
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val retryable = resp.code == 429 || resp.code >= 500
                    return AgentResult.Failure("gemini_http_${resp.code}", "Gemini returned HTTP ${resp.code}", retryable, elapsed)
                }
                val root = JsonParser.parseString(body).asJsonObject
                val text = root.getAsJsonArray("candidates")?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("content")?.getAsJsonArray("parts")?.firstOrNull()?.asJsonObject
                    ?.get("text")?.asString?.trim().orEmpty()
                if (text.isEmpty()) AgentResult.Failure("gemini_empty", "Gemini returned empty output", true, elapsed)
                else AgentResult.Success(text, elapsed, "gemini")
            }
        }.getOrElse { err ->
            AgentResult.Failure("gemini_io", err.message ?: "Gemini network error", true, System.currentTimeMillis() - t0)
        }
    }
}
