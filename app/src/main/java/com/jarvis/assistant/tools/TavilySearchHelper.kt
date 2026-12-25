package com.jarvis.assistant.tools

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.data.JarvisPreferences
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Live Tavily Search helper powered by the user's encrypted Tavily API key in Settings.
 * Zero extra dependencies (uses project's existing OkHttp 4.12 + Gson 2.11).
 */
object TavilySearchHelper {

    private const val ENDPOINT = "https://api.tavily.com/search"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    fun search(prefs: JarvisPreferences, rawQuery: String, includeImages: Boolean = true): JsonObject {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "invalid_arg")
                addProperty("hint", "Provide a search query.")
            }
        }
        val apiKey = prefs.getTavilyApiKey()
        if (apiKey.isNullOrBlank()) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "tavily_key_missing")
                addProperty(
                    "hint",
                    "Tavily API key is not set. Ask the user to add it in Settings -> API Keys, or use Google Search grounding meanwhile."
                )
            }
        }

        val payload = JsonObject().apply {
            addProperty("api_key", apiKey)
            addProperty("query", query)
            addProperty("search_depth", "basic")
            addProperty("include_answer", true)
            addProperty("include_images", includeImages)
            addProperty("max_results", 4)
        }

        val request = Request.Builder()
            .url(ENDPOINT)
            .post(payload.toString().toRequestBody(JSON_MEDIA))
            .build()

        return runCatching {
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return JsonObject().apply {
                        addProperty("ok", false)
                        addProperty("error", "tavily_http_${resp.code}")
                        addProperty("hint", "Tavily returned HTTP ${resp.code}. Check your API key in Settings -> API Keys.")
                    }
                }
                val root = JsonParser.parseString(body).asJsonObject
                val answer = root.get("answer")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val resultsArr = JsonArray()
                root.getAsJsonArray("results")?.take(4)?.forEach { el ->
                    runCatching {
                        val obj = el.asJsonObject
                        resultsArr.add(
                            JsonObject().apply {
                                addProperty("title", obj.get("title")?.asString.orEmpty())
                                addProperty("url", obj.get("url")?.asString.orEmpty())
                                addProperty("snippet", obj.get("content")?.asString?.take(260).orEmpty())
                            }
                        )
                    }
                }
                val firstImage = root.getAsJsonArray("images")?.firstOrNull()?.takeIf { !it.isJsonNull }?.asString
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("query", query)
                    if (answer.isNotBlank()) addProperty("answer", answer)
                    if (!firstImage.isNullOrBlank()) addProperty("image_url", firstImage)
                    add("results", resultsArr)
                }
            }
        }.getOrElse { err ->
            JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "tavily_network_error")
                addProperty("hint", err.message ?: "Could not reach Tavily Search.")
            }
        }
    }
}
