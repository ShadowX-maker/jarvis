package com.jarvis.assistant.security.domain.scanners

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.tools.CyberGuardianHelper
import com.jarvis.assistant.tools.TavilySearchHelper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Threat analyzer combining:
 * 1) Local zero-latency heuristics (CyberGuardianHelper)
 * 2) Safe HTTP HEAD redirect expansion (no response body download)
 * 3) Optional Tavily reputation context + Groq/Gemini structured JSON verdict
 */
object PhishingAnalyzer {

    data class PhishingResult(
        val riskScore: Int,
        val verdict: String, // SAFE | SUSPICIOUS | DANGEROUS
        val reason: String,
        val action: String,
        val expandedUrls: List<String> = emptyList()
    )

    private val URL_REGEX = Regex("""https?://[^\s<>"'()]+""", RegexOption.IGNORE_CASE)
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val headClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    private val aiClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    fun extractUrls(text: String): List<String> =
        URL_REGEX.findAll(text).map { it.value.trimEnd('.', ',', ';', ')') }.distinct().take(5).toList()

    fun expandUrlSafely(rawUrl: String): String {
        var current = rawUrl
        repeat(3) {
            val next = runCatching {
                val req = Request.Builder().url(current).head().build()
                headClient.newCall(req).execute().use { resp ->
                    val loc = resp.header("Location")
                    if (resp.code in 300..399 && !loc.isNullOrBlank()) loc else null
                }
            }.getOrNull() ?: return current
            current = if (next.startsWith("http", ignoreCase = true)) next else return current
        }
        return current
    }

    fun analyze(prefs: JarvisPreferences, rawInput: String): PhishingResult {
        val text = rawInput.trim()
        if (text.isEmpty()) {
            return PhishingResult(0, "SAFE", "No text or URL provided.", "Paste a message or link to inspect.")
        }

        val urls = extractUrls(text)
        val expanded = urls.mapNotNull { u ->
            val target = expandUrlSafely(u)
            if (target != u) "$u -> $target" else target
        }

        val heuristic = CyberGuardianHelper.evaluate(text + " " + expanded.joinToString(" "))
        val heuristicVerdict = when (heuristic.riskLevel) {
            "high" -> "DANGEROUS"
            "medium" -> "SUSPICIOUS"
            else -> "SAFE"
        }

        val reputationContext = if (urls.isNotEmpty() && !prefs.getTavilyApiKey().isNullOrBlank()) {
            val targetHost = urls.first().removePrefix("https://").removePrefix("http://").substringBefore("/")
            val tav = TavilySearchHelper.search(prefs, "\"$targetHost\" scam OR phishing OR safe review", includeImages = false)
            if (tav.get("ok")?.asBoolean == true) {
                tav.get("answer")?.asString?.take(350)
                    ?: tav.getAsJsonArray("results")?.take(2)?.joinToString(" | ") {
                        it.asJsonObject.get("snippet")?.asString.orEmpty()
                    }.orEmpty()
            } else ""
        } else ""

        val aiResult = queryAiVerdict(prefs, text, expanded, reputationContext)
        if (aiResult != null) {
            // Never let AI downgrade an obvious high-risk heuristic below SUSPICIOUS
            val score = maxOf(aiResult.riskScore, heuristic.score).coerceIn(0, 100)
            val verdict = when {
                score >= 65 -> "DANGEROUS"
                score >= 30 -> "SUSPICIOUS"
                else -> "SAFE"
            }
            return aiResult.copy(riskScore = score, verdict = verdict, expandedUrls = expanded)
        }

        return PhishingResult(
            riskScore = heuristic.score,
            verdict = heuristicVerdict,
            reason = if (heuristic.flags.isNotEmpty()) heuristic.flags.joinToString("; ")
            else "Local heuristic scan found no obvious phishing or scam markers.",
            action = heuristic.advice,
            expandedUrls = expanded
        )
    }

    private fun queryAiVerdict(
        prefs: JarvisPreferences,
        rawText: String,
        expandedUrls: List<String>,
        reputation: String
    ): PhishingResult? {
        val prompt = buildString {
            append("You are a cybersecurity phishing analyzer. Respond ONLY with a compact JSON object: ")
            append("""{"riskScore":0-100,"verdict":"SAFE|SUSPICIOUS|DANGEROUS","reason":"one concise sentence","action":"one concise recommendation"}.""")
            append("\nAnalyze this text/URL:\n").append(rawText.take(1200))
            if (expandedUrls.isNotEmpty()) append("\nExpanded URLs: ").append(expandedUrls.joinToString(", "))
            if (reputation.isNotBlank()) append("\nWeb reputation context: ").append(reputation)
        }

        val groqKey = prefs.getGroqApiKey()
        if (!groqKey.isNullOrBlank()) {
            parseAiJson(callGroq(groqKey, prompt))?.let { return it }
        }
        val geminiKey = prefs.getApiKey()
        if (!geminiKey.isNullOrBlank()) {
            parseAiJson(callGemini(geminiKey, prompt))?.let { return it }
        }
        return null
    }

    private fun callGroq(apiKey: String, prompt: String): String? = runCatching {
        val body = JsonObject().apply {
            addProperty("model", "llama-3.1-8b-instant")
            addProperty("temperature", 0.0)
            add("messages", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("role", "user")
                    addProperty("content", prompt)
                })
            })
        }
        val req = Request.Builder()
            .url("https://api.groq.com/openai/v1/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .build()
        aiClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val root = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
            root.getAsJsonArray("choices")?.firstOrNull()?.asJsonObject
                ?.getAsJsonObject("message")?.get("content")?.asString
        }
    }.getOrNull()

    private fun callGemini(apiKey: String, prompt: String): String? = runCatching {
        val body = JsonObject().apply {
            add("contents", JsonArray().apply {
                add(JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", prompt) })
                    })
                })
            })
        }
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey")
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .build()
        aiClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val root = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
            root.getAsJsonArray("candidates")?.firstOrNull()?.asJsonObject
                ?.getAsJsonObject("content")?.getAsJsonArray("parts")?.firstOrNull()?.asJsonObject
                ?.get("text")?.asString
        }
    }.getOrNull()

    internal fun parseAiJson(raw: String?): PhishingResult? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val obj = JsonParser.parseString(cleaned.substring(start, end + 1)).asJsonObject
            val score = obj.get("riskScore")?.asInt?.coerceIn(0, 100) ?: 50
            val verdict = obj.get("verdict")?.asString?.uppercase().orEmpty()
                .takeIf { it in setOf("SAFE", "SUSPICIOUS", "DANGEROUS") } ?: "SUSPICIOUS"
            val reason = obj.get("reason")?.asString?.take(260).orEmpty()
            val action = obj.get("action")?.asString?.take(200).orEmpty()
            PhishingResult(score, verdict, reason, action)
        }.getOrNull()
    }
}
