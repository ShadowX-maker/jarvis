package com.jarvis.assistant.core.governor.adapters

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
 * Native Tavily Search REST adapter returning concise summarized web answers + sources.
 */
class TavilySearchAdapter : LlmProviderAdapter {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override suspend fun execute(
        request: GovernedRequest,
        config: ApiProviderConfig,
        apiKey: String,
        effectiveMaxTokens: Int
    ): Result<GovernedResponse> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val url = "${config.baseUrl.trim().trimEnd('/')}/search"
        val payload = JsonObject().apply {
            addProperty("api_key", apiKey)
            addProperty("query", request.prompt)
            addProperty("search_depth", config.modelName.ifBlank { "basic" })
            addProperty("include_answer", true)
            addProperty("max_results", 5)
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
                val answer = root.get("answer")?.asString?.trim().orEmpty()
                val snippets = root.getAsJsonArray("results")?.take(3)?.joinToString("\n") { el ->
                    val o = el.asJsonObject
                    "- ${o.get("title")?.asString.orEmpty()}: ${o.get("content")?.asString.orEmpty().take(180)}"
                }.orEmpty()
                val combined = buildString {
                    if (answer.isNotBlank()) appendLine(answer)
                    if (snippets.isNotBlank()) append(snippets)
                }.trim()
                if (combined.isBlank()) throw IllegalStateException("Tavily returned no search results.")

                GovernedResponse(
                    text = combined,
                    providerId = config.id,
                    providerName = config.displayName,
                    tierUsed = "TIER2_CLOUD",
                    latencyMs = elapsed,
                    estimatedTokens = (combined.length / 4).coerceAtLeast(1)
                )
            }
        }
    }
}
