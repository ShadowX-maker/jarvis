package com.jarvis.assistant.agents

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.core.AgentResult
import com.jarvis.assistant.core.HttpClientPool
import com.jarvis.assistant.core.TtlCache
import com.jarvis.assistant.data.JarvisPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Parallel Tavily research sub-agent with LRU+TTL caching and PromptGuardAgent sanitization.
 */
class ResearchAgent(private val prefs: JarvisPreferences) : SubAgent<ResearchAgent.ResearchRequest, ResearchAgent.ResearchBundle> {

    data class ResearchRequest(
        val topic: String,
        val subQueries: List<String> = emptyList(),
        val maxResultsPerQuery: Int = 4
    )

    data class ResearchSource(
        val title: String,
        val url: String,
        val snippet: String
    )

    data class ResearchBundle(
        val topic: String,
        val combinedAnswer: String,
        val sources: List<ResearchSource>,
        val injectionFlagged: Boolean
    )

    override val name: String = "ResearchAgent"

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val cache = TtlCache<String, ResearchBundle>(maxEntries = 24, defaultTtlMs = 10 * 60_000L)

    override suspend fun execute(request: ResearchRequest): AgentResult<ResearchBundle> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val cleanTopic = request.topic.trim()
        if (cleanTopic.isEmpty()) {
            return@withContext AgentResult.Failure("invalid_topic", "Research topic is empty.")
        }

        val cacheKey = (cleanTopic + "|" + request.subQueries.joinToString("|")).lowercase()
        cache.get(cacheKey)?.let { hit ->
            return@withContext AgentResult.Success(hit, System.currentTimeMillis() - t0, "cache")
        }

        val apiKey = prefs.getTavilyApiKey()
        if (apiKey.isNullOrBlank()) {
            return@withContext AgentResult.Failure(
                code = "tavily_key_missing",
                message = "Add your Tavily API key in Settings -> API Keys for live parallel web research."
            )
        }

        val queries = (listOf(cleanTopic) + request.subQueries)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(3)

        val responses = coroutineScope {
            queries.map { q ->
                async(Dispatchers.IO) { queryTavily(apiKey, q, request.maxResultsPerQuery) }
            }.awaitAll()
        }

        val answers = mutableListOf<String>()
        val sources = mutableListOf<ResearchSource>()
        var injectionSeen = false

        for (r in responses) {
            if (r == null) continue
            val ans = r.first
            if (ans.isNotBlank()) {
                val safe = PromptGuardAgent.sanitize(ans, "tavily_answer", 800)
                if (safe.injectionDetected) injectionSeen = true
                answers.add(safe.text)
            }
            for (s in r.second) {
                val safe = PromptGuardAgent.sanitize(s.snippet, s.url, 320)
                if (safe.injectionDetected) injectionSeen = true
                sources.add(s.copy(snippet = safe.text))
            }
        }

        val dedupSources = sources.distinctBy { it.url }.take(10)
        if (answers.isEmpty() && dedupSources.isEmpty()) {
            return@withContext AgentResult.Failure(
                code = "research_empty",
                message = "Tavily returned no results for \"$cleanTopic\".",
                retryable = true,
                latencyMs = System.currentTimeMillis() - t0
            )
        }

        val bundle = ResearchBundle(
            topic = cleanTopic,
            combinedAnswer = answers.joinToString("\n\n"),
            sources = dedupSources,
            injectionFlagged = injectionSeen
        )
        cache.put(cacheKey, bundle)
        AgentResult.Success(bundle, System.currentTimeMillis() - t0, "tavily_parallel_${queries.size}")
    }

    private fun queryTavily(apiKey: String, query: String, maxResults: Int): Pair<String, List<ResearchSource>>? {
        val payload = JsonObject().apply {
            addProperty("api_key", apiKey)
            addProperty("query", query)
            addProperty("search_depth", "basic")
            addProperty("include_answer", true)
            addProperty("include_images", false)
            addProperty("max_results", maxResults.coerceIn(1, 6))
        }
        val req = Request.Builder()
            .url("${HttpClientPool.proxyConfig.tavilyBaseUrl}/search")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        return runCatching {
            HttpClientPool.researchClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val root = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                val answer = root.get("answer")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val list = mutableListOf<ResearchSource>()
                root.getAsJsonArray("results")?.forEach { el ->
                    runCatching {
                        val obj = el.asJsonObject
                        list.add(
                            ResearchSource(
                                title = obj.get("title")?.asString.orEmpty().take(120),
                                url = obj.get("url")?.asString.orEmpty(),
                                snippet = obj.get("content")?.asString.orEmpty().take(300)
                            )
                        )
                    }
                }
                answer to list
            }
        }.getOrNull()
    }
}
