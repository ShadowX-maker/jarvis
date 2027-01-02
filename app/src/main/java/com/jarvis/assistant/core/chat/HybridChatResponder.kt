package com.jarvis.assistant.core.chat

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.core.HttpClientPool
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.live.PromptBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Real backend responder for HybridChatScreen.
 * Uses the user's configured Gemini API key via shared HTTP/2 HttpClientPool
 * with dynamic fallback models, returning clean concise text replies.
 */
object HybridChatResponder {

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val MODEL_CANDIDATES = listOf(
        "gemini-flash-latest",
        "gemini-2.5-flash",
        "gemini-1.5-flash"
    )

    suspend fun generateReply(
        context: Context,
        userText: String,
        recentHistory: List<ChatMessage>
    ): String = withContext(Dispatchers.IO) {
        val prefs = JarvisPreferences(context.applicationContext)
        val apiKey = prefs.getApiKey()?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            return@withContext "Gemini API key missing hai. Settings → API Keys mein add karein, ya voice commands use karein."
        }

        val contents = JsonArray().apply {
            recentHistory.takeLast(8).forEach { msg ->
                val role = if (msg.role == ChatRole.USER) "user" else "model"
                add(JsonObject().apply {
                    addProperty("role", role)
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", msg.text.take(800)) })
                    })
                })
            }
            add(JsonObject().apply {
                addProperty("role", "user")
                add("parts", JsonArray().apply {
                    add(JsonObject().apply { addProperty("text", userText.take(1500)) })
                })
            })
        }

        val sysPrompt = PromptBuilder.build(
            userName = prefs.getUserName(),
            language = "Auto (mirror user language)",
            persona = "concise"
        )

        val payload = JsonObject().apply {
            add("system_instruction", JsonObject().apply {
                add("parts", JsonArray().apply {
                    add(JsonObject().apply { addProperty("text", sysPrompt.take(2500)) })
                })
            })
            add("contents", contents)
            add("generationConfig", JsonObject().apply {
                addProperty("maxOutputTokens", 320)
                addProperty("temperature", 0.6)
            })
        }

        val bodyBytes = payload.toString()
        var lastError = "unavailable"
        for (model in MODEL_CANDIDATES) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val req = Request.Builder()
                .url(url)
                .post(bodyBytes.toRequestBody(JSON_MEDIA))
                .build()
            val result = runCatching {
                HttpClientPool.shared.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code}"
                        return@use null
                    }
                    val root = JsonParser.parseString(raw).asJsonObject
                    root.getAsJsonArray("candidates")
                        ?.firstOrNull()?.asJsonObject
                        ?.getAsJsonObject("content")
                        ?.getAsJsonArray("parts")
                        ?.firstOrNull()?.asJsonObject
                        ?.get("text")?.asString?.trim()
                        ?.takeIf { it.isNotBlank() }
                }
            }.getOrNull()
            if (!result.isNullOrBlank()) return@withContext result
        }
        "Sorry Boss, abhi cloud reply nahi aa paya ($lastError). Internet ya API key check karein."
    }
}
