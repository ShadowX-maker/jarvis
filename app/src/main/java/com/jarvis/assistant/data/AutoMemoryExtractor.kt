package com.jarvis.assistant.data

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.tools.BlockedApps
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Dual-Side Auto-Memory Engine for F.R.I.D.A.Y. v4.0.
 *
 * 1. Explicit Safety-Net: If Boss explicitly asks Friday to remember something
 *    ("yaad rakh", "remember", "bhulna mat", "note kar") and the Live model skipped
 *    calling `remember_fact`, saves the cleaned fact immediately on-device.
 * 2. Automatic Background Extractor: Periodically (every 3 turns) and on session
 *    close/reconnect, scans privacy-filtered conversation turns via Groq (if configured)
 *    or Gemini REST Flash to silently save genuinely important facts, goals, projects,
 *    people, habits, preferences, and watchlist stocks—with an offline heuristic fallback.
 */
object AutoMemoryExtractor {

    data class ExtractedFact(val fact: String, val category: String)

    data class TurnRecord(val userText: String, val assistantText: String)

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private const val GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
    private const val GROQ_MODEL = "llama-3.3-70b-versatile"
    private const val GEMINI_REST_MODEL = "gemini-2.5-flash"

    private val VALID_CATEGORIES = setOf(
        "project", "people", "goal", "habit", "preference", "watchlist", "general"
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val EXPLICIT_REMEMBER_PATTERNS = listOf(
        Regex("\\byaad\\s+rakh(?:na|o|lo|le|iye)?\\b", RegexOption.IGNORE_CASE),
        Regex("\\byad\\s+rakh(?:na|o|lo|le|iye)?\\b", RegexOption.IGNORE_CASE),
        Regex("\\byaad\\s+rakho\\b", RegexOption.IGNORE_CASE),
        Regex("\\bremember\\b", RegexOption.IGNORE_CASE),
        Regex("\\bdon['’]?t\\s+forget\\b", RegexOption.IGNORE_CASE),
        Regex("\\bbhulna\\s+mat\\b", RegexOption.IGNORE_CASE),
        Regex("\\bbhoolna\\s+mat\\b", RegexOption.IGNORE_CASE),
        Regex("\\bnote\\s+kar(?:o|lo|le|na)?\\b", RegexOption.IGNORE_CASE),
        Regex("\\bsave\\s+(?:kar|karo|karlo|this)\\b", RegexOption.IGNORE_CASE),
        Regex("યાદ\\s+રાખ", RegexOption.IGNORE_CASE),
        Regex("याद\\s+रख", RegexOption.IGNORE_CASE),
        Regex("भूलना\\s+मत", RegexOption.IGNORE_CASE)
    )

    private val SENSITIVE_KEYWORDS = listOf(
        "otp", "cvv", "pin ", "pin:", "password", "passcode", "card number",
        "debit card", "credit card", "upi pin", "aadhaar", "aadhar", "pan card",
        "bank account", "ifsc", "secret key", "api key"
    )

    fun extractAndPersist(
        turns: List<TurnRecord>,
        existingFacts: List<String>,
        geminiApiKey: String?,
        groqApiKey: String?,
        memoryStore: JarvisMemoryStore
    ): Int {
        val safeTurns = turns.filter { t ->
            t.userText.isNotBlank() &&
                !isSensitive(t.userText) &&
                !isSensitive(t.assistantText)
        }
        if (safeTurns.isEmpty()) return 0

        val transcriptBlock = safeTurns.joinToString("\n") { t ->
            buildString {
                append("Boss: ").append(t.userText.trim())
                if (t.assistantText.isNotBlank()) {
                    append("\nFriday: ").append(t.assistantText.trim().take(240))
                }
            }
        }
        if (transcriptBlock.length < 18) return 0

        val prompt = buildExtractionPrompt(transcriptBlock, existingFacts.takeLast(40))
        val extracted = extractViaGroq(groqApiKey, prompt)
            ?: extractViaGemini(geminiApiKey, prompt)
            ?: extractHeuristicFacts(safeTurns.map { it.userText })

        var savedCount = 0
        for (item in extracted) {
            val cleanFact = item.fact.trim()
            if (cleanFact.length < 6 || isSensitive(cleanFact)) continue
            val res = memoryStore.rememberFact(cleanFact, item.category)
            if (res.isSuccess) {
                savedCount++
            }
        }
        return savedCount
    }

    fun trySaveExplicitFallback(userText: String, memoryStore: JarvisMemoryStore): Boolean {
        val trimmed = userText.trim()
        if (trimmed.isEmpty() || !looksLikeExplicitRememberCommand(trimmed) || isSensitive(trimmed)) {
            return false
        }
        val cleaned = cleanExplicitFact(trimmed)
        if (cleaned.length < 4) return false
        val category = inferCategory(cleaned)
        return memoryStore.rememberFact(cleaned, category).isSuccess
    }

    private fun extractViaGroq(groqApiKey: String?, prompt: String): List<ExtractedFact>? {
        val key = groqApiKey?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching {
            val body = JsonObject().apply {
                addProperty("model", GROQ_MODEL)
                addProperty("temperature", 0.1)
                add(
                    "messages",
                    JsonArray().apply {
                        add(
                            JsonObject().apply {
                                addProperty("role", "system")
                                addProperty(
                                    "content",
                                    "You extract only durable, important personal facts about Boss as a strict JSON array. Return [] if nothing important."
                                )
                            }
                        )
                        add(
                            JsonObject().apply {
                                addProperty("role", "user")
                                addProperty("content", prompt)
                            }
                        )
                    }
                )
            }
            val req = Request.Builder()
                .url(GROQ_ENDPOINT)
                .addHeader("Authorization", "Bearer $key")
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                val text = JsonParser.parseString(raw).asJsonObject
                    .getAsJsonArray("choices")
                    ?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("message")
                    ?.get("content")?.asString ?: return null
                parseExtractedJson(text)
            }
        }.getOrNull()
    }

    private fun extractViaGemini(geminiApiKey: String?, prompt: String): List<ExtractedFact>? {
        val key = geminiApiKey?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_REST_MODEL:generateContent?key=$key"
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
                        addProperty("temperature", 0.1)
                        addProperty("maxOutputTokens", 512)
                    }
                )
            }
            val req = Request.Builder()
                .url(url)
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                val text = JsonParser.parseString(raw).asJsonObject
                    .getAsJsonArray("candidates")
                    ?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("content")
                    ?.getAsJsonArray("parts")
                    ?.firstOrNull()?.asJsonObject
                    ?.get("text")?.asString ?: return null
                parseExtractedJson(text)
            }
        }.getOrNull()
    }

    private fun isSensitive(text: String): Boolean {
        return containsSensitiveSecret(text) ||
            runCatching { BlockedApps.isSensitiveTextInput(false, "", text) }.getOrDefault(false)
    }

    // ---- Pure Kotlin helpers (directly JUnit-testable) ----

    internal fun mergeTranscriptChunk(existing: String, incoming: String): String {
        val cleanIncoming = incoming.replace('\n', ' ').trim()
        if (cleanIncoming.isEmpty()) return existing
        if (existing.isEmpty()) return cleanIncoming
        if (cleanIncoming.startsWith(existing)) return cleanIncoming
        if (existing.endsWith(cleanIncoming)) return existing
        val needsSpace = !existing.endsWith(" ") &&
            !cleanIncoming.startsWith(".") &&
            !cleanIncoming.startsWith(",") &&
            !cleanIncoming.startsWith("?") &&
            !cleanIncoming.startsWith("!") &&
            !cleanIncoming.startsWith("'")
        return if (needsSpace) "$existing $cleanIncoming" else "$existing$cleanIncoming"
    }

    internal fun looksLikeExplicitRememberCommand(text: String): Boolean {
        return EXPLICIT_REMEMBER_PATTERNS.any { it.containsMatchIn(text) }
    }

    internal fun cleanExplicitFact(raw: String): String {
        var cleaned = raw.trim()
        val prefixes = listOf(
            Regex("^(hey\\s+)?(friday|jarvis)[,\\s]+", RegexOption.IGNORE_CASE),
            Regex("^(please\\s+)?remember(\\s+that)?[:\\s,-]*", RegexOption.IGNORE_CASE),
            Regex("^don['’]?t\\s+forget(\\s+that)?[:\\s,-]*", RegexOption.IGNORE_CASE),
            Regex("^(ye\\s+|yeh\\s+|ek\\s+baat\\s+)?yaad\\s+rakh(?:na|o|lo|le|iye)?(\\s+ki)?[:\\s,-]*", RegexOption.IGNORE_CASE),
            Regex("^note\\s+kar(?:o|lo|le|na)?(\\s+ki)?[:\\s,-]*", RegexOption.IGNORE_CASE)
        )
        for (p in prefixes) {
            cleaned = cleaned.replaceFirst(p, "").trim()
        }
        val suffixes = listOf(
            Regex("[,\\s]+(ye\\s+|yeh\\s+)?yaad\\s+rakh(?:na|o|lo|le|iye)?\\.?$", RegexOption.IGNORE_CASE),
            Regex("[,\\s]+bhulna\\s+mat\\.?$", RegexOption.IGNORE_CASE),
            Regex("[,\\s]+bhoolna\\s+mat\\.?$", RegexOption.IGNORE_CASE),
            Regex("[,\\s]+note\\s+kar(?:o|lo|le|na)?\\.?$", RegexOption.IGNORE_CASE)
        )
        for (s in suffixes) {
            cleaned = cleaned.replaceFirst(s, "").trim()
        }
        return cleaned.trim(' ', '.', ',', '-', ':')
    }

    internal fun containsSensitiveSecret(text: String): Boolean {
        val lower = text.lowercase(Locale.US)
        if (SENSITIVE_KEYWORDS.any { lower.contains(it) }) return true
        // Simple 13-19 digit card-like sequence guard (ignoring spaces/hyphens).
        val digitRuns = Regex("(?:\\d[\\s-]?){13,19}").findAll(text)
        if (digitRuns.any { it.value.count(Char::isDigit) in 13..19 }) return true
        return false
    }

    internal fun inferCategory(text: String): String {
        val lower = text.lowercase(Locale.US)
        return when {
            listOf("stock", "nifty", "sensex", "share", "watchlist", "sip", "ipo", "etf", "buy ", "entry ").any { lower.contains(it) } -> "watchlist"
            listOf("mom", "dad", "bhai", "dost", "friend", "birthday", "sir", "sister", "brother", "family", "colleague", "manager").any { lower.contains(it) } -> "people"
            listOf("project", "app", "code", "friday", "jarvis", "startup", "client", "exam", "college").any { lower.contains(it) } -> "project"
            listOf("goal", "target", "plan", "want to", "banega", "banana hai", "achieve", "dream").any { lower.contains(it) } -> "goal"
            listOf("every day", "daily", "subah", "gym", "habit", "roz", "usually", "sleep", "wake up").any { lower.contains(it) } -> "habit"
            listOf("like", "love", "prefer", "pasand", "favourite", "favorite", "hate", "don't like").any { lower.contains(it) } -> "preference"
            else -> "general"
        }
    }

    internal fun extractHeuristicFacts(userUtterances: List<String>): List<ExtractedFact> {
        val results = ArrayList<ExtractedFact>()
        val cuePatterns = listOf(
            Regex("\\b(?:mera\\s+naam|my\\s+name\\s+is)\\s+.{2,60}", RegexOption.IGNORE_CASE) to "general",
            Regex("\\b(?:mujhe\\s+.{2,60}\\s+pasand|i\\s+(?:like|love|prefer)\\s+.{2,60})", RegexOption.IGNORE_CASE) to "preference",
            Regex("\\b(?:mera\\s+goal|my\\s+goal\\s+is)\\s+.{2,80}", RegexOption.IGNORE_CASE) to "goal",
            Regex("\\b(?:main\\s+.{2,60}\\s+pe\\s+kaam\\s+kar\\s+raha|i\\s+am\\s+working\\s+on\\s+.{2,70})", RegexOption.IGNORE_CASE) to "project",
            Regex("\\bwatchlist\\s+.{2,80}", RegexOption.IGNORE_CASE) to "watchlist"
        )
        for (raw in userUtterances) {
            val clean = raw.trim()
            if (clean.length < 8 || containsSensitiveSecret(clean)) continue
            if (looksLikeExplicitRememberCommand(clean)) {
                val explicit = cleanExplicitFact(clean)
                if (explicit.length >= 4) {
                    results.add(ExtractedFact(explicit, inferCategory(explicit)))
                }
                continue
            }
            for ((regex, cat) in cuePatterns) {
                if (regex.containsMatchIn(clean)) {
                    results.add(ExtractedFact(clean.take(180), cat))
                    break
                }
            }
        }
        return results
    }

    internal fun buildExtractionPrompt(transcriptBlock: String, existingFacts: List<String>): String {
        val existingSection = if (existingFacts.isEmpty()) {
            "(none yet)"
        } else {
            existingFacts.joinToString("\n") { "- $it" }
        }
        return """
Extract ONLY genuinely important, durable facts worth remembering across future conversations from Boss's transcript below.
Good examples: Boss's name, relationships/VIP people, ongoing projects, goals, habits/sleep schedule, preferences, decisions, stock watchlist/entries, or anything Boss explicitly asked to remember.
DO NOT extract: greetings ("hi", "kaise ho"), small talk, one-off weather/time/math questions, passwords/OTPs/card numbers, or facts already listed below.

Already remembered (do NOT duplicate):
$existingSection

Recent conversation:
$transcriptBlock

Return ONLY a valid JSON array (no markdown fences, no extra prose). Max 5 items. Use [] if nothing new is worth remembering.
Format:
[{"fact":"Short crisp third-person fact in English/Hinglish (max 160 chars)","category":"project|people|goal|habit|preference|watchlist|general"}]
""".trimIndent()
    }

    internal fun parseExtractedJson(rawText: String): List<ExtractedFact> {
        val stripped = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val startIdx = stripped.indexOf('[')
        val endIdx = stripped.lastIndexOf(']')
        if (startIdx < 0 || endIdx <= startIdx) return emptyList()
        val jsonSlice = stripped.substring(startIdx, endIdx + 1)

        return runCatching {
            val arr = JsonParser.parseString(jsonSlice).asJsonArray
            val out = ArrayList<ExtractedFact>()
            for (el in arr) {
                if (!el.isJsonObject) continue
                val obj = el.asJsonObject
                val fact = obj.get("fact")?.asString?.trim().orEmpty()
                if (fact.length < 6 || containsSensitiveSecret(fact)) continue
                val rawCat = obj.get("category")?.asString?.trim()?.lowercase(Locale.US).orEmpty()
                val category = if (rawCat in VALID_CATEGORIES) rawCat else inferCategory(fact)
                out.add(ExtractedFact(fact.take(200), category))
            }
            out.take(5)
        }.getOrDefault(emptyList())
    }
}
