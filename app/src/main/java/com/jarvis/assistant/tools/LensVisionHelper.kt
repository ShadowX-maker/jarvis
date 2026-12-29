package com.jarvis.assistant.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.data.AutoMemoryExtractor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Real Multimodal Lens Vision engine for F.R.I.D.A.Y.
 * Uses Gemini 2.5 Flash with thinkingBudget=0 (prevents empty text when thinking eats output tokens)
 * and automatic fallback across Gemini vision models if a model returns 404/400/429/503/empty output.
 */
object LensVisionHelper {

    internal val VISION_MODELS = listOf(
        "gemini-2.5-flash",
        "gemini-flash-latest",
        "gemini-2.5-flash-lite",
        "gemini-2.5-pro"
    )
    private const val MAX_DIMENSION_PX = 1024
    private const val JPEG_QUALITY = 82
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val httpClient get() = com.jarvis.assistant.core.HttpClientPool.researchClient

    private fun resolveGeminiBaseUrl(): String =
        runCatching { com.jarvis.assistant.core.HttpClientPool.proxyConfig.geminiBaseUrl.trimEnd('/') }
            .getOrDefault("https://generativelanguage.googleapis.com")
            .ifBlank { "https://generativelanguage.googleapis.com" }

    fun analyzeImageJpeg(
        apiKey: String,
        jpegBytes: ByteArray,
        mode: String,
        question: String? = null
    ): Result<String> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return Result.failure(IllegalStateException("Add your Gemini API key in Settings first."))
        }
        if (jpegBytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty image captured. Try again."))
        }

        val prompt = buildLensPrompt(mode, question)
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val baseUrl = resolveGeminiBaseUrl()

        val errors = mutableListOf<String>()
        val tried = mutableSetOf<String>()

        fun tryModel(model: String): String? {
            if (!tried.add(model)) return null
            val attempts = if (model.startsWith("gemini-2.5")) listOf(false, true) else listOf(false)
            for (includeThinking in attempts) {
                val body = buildVisionRequestBody(
                    model = model,
                    prompt = prompt,
                    jpegBase64 = b64,
                    includeThinkingConfig = includeThinking
                )
                val url = "$baseUrl/v1beta/models/$model:generateContent?key=$cleanKey"
                try {
                    val req = Request.Builder()
                        .url(url)
                        .post(body.toString().toRequestBody(JSON_MEDIA))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            val msg = parseApiErrorMessage(raw, resp.code)
                            errors.add("[$model] $msg")
                            if (resp.code == 401 || resp.code == 403 || msg.contains("API key invalid", ignoreCase = true)) {
                                return "__FATAL__$msg"
                            }
                            if (shouldFallbackToNextModel(resp.code, raw)) {
                                return@use
                            }
                            return "__FATAL__$msg"
                        }
                        val parsed = parseGeminiVisionResponse(raw)
                        if (parsed.isNullOrBlank()) {
                            errors.add("[$model] Empty response returned.")
                            return@use
                        }
                        return if (AutoMemoryExtractor.containsSensitiveSecret(parsed)) {
                            "Sensitive text (OTP/PIN/card/password) detected and hidden for your safety."
                        } else {
                            parsed
                        }
                    }
                } catch (t: Throwable) {
                    errors.add("[$model] ${t.message ?: "Network error"}")
                }
            }
            return null
        }

        for (model in VISION_MODELS) {
            val res = tryModel(model)
            if (res != null) {
                return if (res.startsWith("__FATAL__")) {
                    Result.failure(IllegalStateException(res.removePrefix("__FATAL__")))
                } else Result.success(res)
            }
        }

        // Dynamic fallback: ask v1beta/models for any active flash model supporting generateContent.
        val discovered = discoverActiveFlashModels(baseUrl, cleanKey).filter { it !in tried }
        for (model in discovered.take(3)) {
            val res = tryModel(model)
            if (res != null) {
                return if (res.startsWith("__FATAL__")) {
                    Result.failure(IllegalStateException(res.removePrefix("__FATAL__")))
                } else Result.success(res)
            }
        }

        val combinedError = errors.firstOrNull { it.contains("429") }
            ?: errors.firstOrNull { !it.contains("no longer available", ignoreCase = true) }
            ?: errors.lastOrNull()
            ?: "No visual explanation returned. Try holding the camera steadier."
        return Result.failure(IllegalStateException(combinedError))
    }

    private fun discoverActiveFlashModels(baseUrl: String, apiKey: String): List<String> = runCatching {
        val req = Request.Builder()
            .url("$baseUrl/v1beta/models?key=$apiKey")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use emptyList()
            val root = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
            val arr = root.getAsJsonArray("models") ?: return@use emptyList()
            arr.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                val fullName = obj.get("name")?.takeIf { !it.isJsonNull }?.asString ?: return@mapNotNull null
                val shortName = fullName.removePrefix("models/")
                val methods = obj.getAsJsonArray("supportedGenerationMethods")?.mapNotNull {
                    if (!it.isJsonNull) it.asString else null
                }.orEmpty()
                if ("generateContent" in methods &&
                    shortName.contains("flash", ignoreCase = true) &&
                    !shortName.contains("tts", ignoreCase = true) &&
                    !shortName.contains("audio", ignoreCase = true) &&
                    !shortName.contains("image", ignoreCase = true) &&
                    !shortName.contains("2.0", ignoreCase = true)
                ) shortName else null
            }
        }
    }.getOrDefault(emptyList())

    internal fun buildVisionRequestBody(
        model: String,
        prompt: String,
        jpegBase64: String,
        includeThinkingConfig: Boolean = model.startsWith("gemini-2.5")
    ): JsonObject =
        JsonObject().apply {
            add(
                "contents",
                JsonArray().apply {
                    add(
                        JsonObject().apply {
                            add(
                                "parts",
                                JsonArray().apply {
                                    add(JsonObject().apply { addProperty("text", prompt) })
                                    add(
                                        JsonObject().apply {
                                            add(
                                                "inlineData",
                                                JsonObject().apply {
                                                    addProperty("mimeType", "image/jpeg")
                                                    addProperty("data", jpegBase64)
                                                }
                                            )
                                        }
                                    )
                                }
                            )
                        }
                    )
                }
            )
            add(
                "generationConfig",
                JsonObject().apply {
                    addProperty("temperature", 0.25)
                    addProperty("maxOutputTokens", 1024)
                    if (includeThinkingConfig && model.startsWith("gemini-2.5")) {
                        add("thinkingConfig", JsonObject().apply { addProperty("thinkingBudget", 0) })
                    }
                }
            )
        }

    internal fun shouldFallbackToNextModel(httpCode: Int, rawBody: String): Boolean {
        if (httpCode in listOf(400, 404, 429, 500, 502, 503, 504)) {
            if (httpCode == 400 && rawBody.contains("API_KEY_INVALID", ignoreCase = true)) return false
            return true
        }
        return false
    }

    fun compressBitmapToJpeg(bitmap: Bitmap): ByteArray {
        val scaled = scaleDown(bitmap, MAX_DIMENSION_PX)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        if (scaled !== bitmap) scaled.recycle()
        return out.toByteArray()
    }

    fun compressUriToJpeg(context: Context, uri: Uri): Result<ByteArray> {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            } ?: error("Could not read selected image.")

            var sample = 1
            val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            while (maxSide / sample > MAX_DIMENSION_PX * 2) {
                sample *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: error("Could not decode selected image.")

            val jpeg = compressBitmapToJpeg(bitmap)
            bitmap.recycle()
            jpeg
        }
    }

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        val largest = maxOf(w, h)
        if (largest <= maxDim || largest <= 0) return src
        val ratio = maxDim.toFloat() / largest.toFloat()
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, newW, newH, true)
    }

    // ---- Pure Kotlin testable helpers ----

    internal fun buildLensPrompt(mode: String, question: String?): String {
        val cleanQ = question?.trim().orEmpty()
        val modeGuide = when (mode.trim().lowercase(Locale.US)) {
            "schematic", "diagram" ->
                "Analyze this diagram, circuit board, flowchart, or code screen. List key components/blocks, how they connect, and any obvious issues or warnings in crisp Hinglish/English."
            "read text", "ocr", "text" ->
                "Extract and clearly organize the readable text from this image (preserve numbers, headings, and formulas). Keep it clean and avoid inventing unreadable characters. Hide any sensitive card/OTP numbers."
            else ->
                "Inspect this image like F.R.I.D.A.Y. (Iron Man's AI co-pilot). Identify what is shown, highlight 2-4 useful observations, and give a crisp helpful summary in natural English/Hinglish."
        }
        return if (cleanQ.isNotEmpty()) {
            "$modeGuide\nUser question: \"$cleanQ\"\nRespond concisely (3-6 short lines max, no markdown headers)."
        } else {
            "$modeGuide\nRespond concisely (3-6 short lines max, no markdown headers)."
        }
    }

    internal fun parseGeminiVisionResponse(rawJson: String): String? {
        return runCatching {
            val root = JsonParser.parseString(rawJson).asJsonObject
            val candidate = root.getAsJsonArray("candidates")?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                ?: return null
            val parts = candidate.getAsJsonObject("content")?.getAsJsonArray("parts")
            val text = parts?.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val obj = el.asJsonObject
                if (obj.get("thought")?.takeIf { !it.isJsonNull }?.asBoolean == true) return@mapNotNull null
                val textEl = obj.get("text")
                if (textEl != null && !textEl.isJsonNull) textEl.asString.trim() else null
            }?.filter { it.isNotEmpty() }?.joinToString("\n").orEmpty()
            if (text.isNotBlank()) return text

            val finish = candidate.get("finishReason")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            if (finish == "SAFETY" || finish == "RECITATION") {
                return "Vision response blocked by safety filter ($finish). Try a clearer or different frame."
            }
            null
        }.getOrNull()
    }

    internal fun parseApiErrorMessage(rawJson: String, httpCode: Int): String {
        val apiMsg = runCatching {
            JsonParser.parseString(rawJson).asJsonObject
                .getAsJsonObject("error")
                ?.get("message")?.asString?.trim()
        }.getOrNull()
        return when {
            httpCode == 429 -> "Vision quota hit (HTTP 429). Wait a moment or check AI Studio."
            !apiMsg.isNullOrBlank() -> "Vision error ($httpCode): ${apiMsg.take(100)}"
            else -> "Vision request failed (HTTP $httpCode)."
        }
    }
}
