package com.jarvis.assistant.security.sentry

import android.content.Context
import android.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.data.JarvisPreferences
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Generates and caches Friday's OWN voice clips (via Gemini native TTS REST API using the user's
 * selected voiceName, e.g., Aoede/Kore/Fenrir/Charon) into app-private WAV storage so Sentry Guard
 * alerts play instantaneously, 100% offline, with zero robotic Android TTS and zero per-alert API cost.
 */
object SentryVoiceCache {

    enum class ClipKey(val fileTag: String, val spokenPrompt: String) {
        WARN(
            "warn",
            "Read aloud in a firm, crisp, confident female AI assistant tone in Hinglish: " +
                "Warning! Yeh Boss ka phone hai. Turant neeche rakh do!"
        ),
        ARM(
            "arm",
            "Read aloud warmly in a calm, loyal female AI assistant tone in Hinglish: " +
                "Theek hai Boss, 8 second mein Sentry Guard on kar rahi hoon. Aaram se jao."
        ),
        DISARM_CLEAN(
            "disarm_clean",
            "Read aloud warmly in a calm female AI assistant tone in Hinglish: " +
                "Welcome back Boss. Sentry Guard band kar diya hai, koi intruder activity nahi mili."
        )
    }

    private val TTS_MODELS = listOf(
        "gemini-2.5-flash-preview-tts",
        "gemini-2.5-pro-preview-tts"
    )
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun getCacheDir(context: Context): File =
        File(context.applicationContext.filesDir, "sentry_audio").apply { if (!exists()) mkdirs() }

    fun getClipFile(context: Context, voiceName: String, clip: ClipKey): File {
        val safeVoice = voiceName.lowercase(Locale.US).replace(Regex("[^a-z0-9_-]"), "_")
        return File(getCacheDir(context), "${safeVoice}_${clip.fileTag}.wav")
    }

    fun getCachedClip(context: Context, clip: ClipKey): File? {
        val voice = JarvisPreferences(context).getVoice()
        val f = getClipFile(context, voice, clip)
        return f.takeIf { it.exists() && it.length() > 100L }
    }

    fun getStatusSummary(context: Context): String {
        val voice = JarvisPreferences(context).getVoice()
        val readyCount = ClipKey.entries.count { getClipFile(context, voice, it).let { f -> f.exists() && f.length() > 100L } }
        return if (readyCount == ClipKey.entries.size) {
            "Friday voice ready ($voice · offline cached)"
        } else if (readyCount > 0) {
            "Partial voice cache ($readyCount/${ClipKey.entries.size} · $voice)"
        } else {
            "Using fallback TTS — tap Sync Voice ($voice)"
        }
    }

    /**
     * Downloads and caches all missing Sentry clips in Friday's active voice.
     * Returns (cachedCount, errorOrNull).
     */
    fun warmCache(context: Context, forceRefresh: Boolean = false): Pair<Int, String?> {
        val appContext = context.applicationContext
        val prefs = JarvisPreferences(appContext)
        val apiKey = prefs.getApiKey()?.trim().orEmpty()
        val voiceName = prefs.getVoice().ifBlank { "Aoede" }
        if (apiKey.isEmpty()) {
            return 0 to "Add Gemini API key in Settings first to cache Friday's voice."
        }

        var ready = 0
        var lastErr: String? = null
        for (clip in ClipKey.entries) {
            val outFile = getClipFile(appContext, voiceName, clip)
            if (!forceRefresh && outFile.exists() && outFile.length() > 100L) {
                ready++
                continue
            }
            val res = synthesizeClipWav(apiKey, voiceName, clip.spokenPrompt)
            res.onSuccess { wavBytes ->
                outFile.writeBytes(wavBytes)
                ready++
            }.onFailure { err ->
                lastErr = err.message ?: "Voice synthesis failed"
            }
        }
        return ready to lastErr
    }

    private fun synthesizeClipWav(apiKey: String, voiceName: String, prompt: String): Result<ByteArray> {
        var lastError = "TTS request failed."
        for (model in TTS_MODELS) {
            val body = JsonObject().apply {
                add(
                    "contents",
                    JsonArray().apply {
                        add(
                            JsonObject().apply {
                                add(
                                    "parts",
                                    JsonArray().apply {
                                        add(JsonObject().apply { addProperty("text", prompt) })
                                    }
                                )
                            }
                        )
                    }
                )
                add(
                    "generationConfig",
                    JsonObject().apply {
                        add("responseModalities", JsonArray().apply { add("AUDIO") })
                        add(
                            "speechConfig",
                            JsonObject().apply {
                                add(
                                    "voiceConfig",
                                    JsonObject().apply {
                                        add(
                                            "prebuiltVoiceConfig",
                                            JsonObject().apply { addProperty("voiceName", voiceName) }
                                        )
                                    }
                                )
                            }
                        )
                    }
                )
            }
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val outcome = runCatching {
                val req = Request.Builder().url(url).post(body.toString().toRequestBody(JSON_MEDIA)).build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code} from $model")
                    }
                    val parsed = parseInlineAudio(raw) ?: error("No audio payload returned by $model")
                    val pcmBytes = Base64.decode(parsed.base64Data, Base64.DEFAULT)
                    val sampleRate = parseSampleRate(parsed.mimeType)
                    wrapPcm16MonoAsWav(pcmBytes, sampleRate)
                }
            }
            if (outcome.isSuccess) return outcome
            lastError = outcome.exceptionOrNull()?.message ?: lastError
        }
        return Result.failure(IllegalStateException(lastError))
    }

    internal data class InlineAudio(val mimeType: String, val base64Data: String)

    internal fun parseInlineAudio(rawJson: String): InlineAudio? = runCatching {
        val parts = JsonParser.parseString(rawJson).asJsonObject
            .getAsJsonArray("candidates")
            ?.firstOrNull()?.asJsonObject
            ?.getAsJsonObject("content")
            ?.getAsJsonArray("parts") ?: return null
        for (el in parts) {
            val obj = el.asJsonObject
            val inline = obj.getAsJsonObject("inlineData") ?: obj.getAsJsonObject("inline_data") ?: continue
            val data = inline.get("data")?.asString?.trim().orEmpty()
            if (data.isNotEmpty()) {
                val mime = (inline.get("mimeType") ?: inline.get("mime_type"))?.asString.orEmpty()
                return InlineAudio(mime, data)
            }
        }
        null
    }.getOrNull()

    internal fun parseSampleRate(mimeType: String): Int {
        val m = Regex("""rate=(\d+)""", RegexOption.IGNORE_CASE).find(mimeType)
        return m?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(8_000, 48_000) ?: 24_000
    }

    /** Wraps signed 16-bit little-endian mono PCM bytes into a standard 44-byte RIFF/WAVE file. */
    internal fun wrapPcm16MonoAsWav(pcm: ByteArray, sampleRate: Int): ByteArray {
        val byteRate = sampleRate * 2 // 1 channel * 16 bits / 8
        val dataSize = pcm.size
        val chunkSize = 36 + dataSize
        val out = ByteArrayOutputStream(44 + dataSize)

        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLE(chunkSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16) // PCM subchunk size
        writeShortLE(1) // PCM format
        writeShortLE(1) // mono
        writeIntLE(sampleRate)
        writeIntLE(byteRate)
        writeShortLE(2) // block align
        writeShortLE(16) // bits per sample
        writeAscii("data")
        writeIntLE(dataSize)
        out.write(pcm)
        return out.toByteArray()
    }
}
