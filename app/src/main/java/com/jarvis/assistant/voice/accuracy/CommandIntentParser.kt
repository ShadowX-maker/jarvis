package com.jarvis.assistant.voice.accuracy

import java.util.Locale

/**
 * High-accuracy bilingual command normalizer & phonetic STT fixer for Indian English,
 * Hinglish, Hindi, and Gujarati. Handles time expressions ("dedh minute" -> 90_000L),
 * relative seeks ("thoda peeche" -> -15_000L), fuzzy phonetic mistakes, and risk gating.
 */
object CommandIntentParser {

    enum class RiskLevel { LOW, SENSITIVE }

    data class ParsedCommand(
        val rawText: String,
        val normalizedText: String,
        val intent: String,
        val riskLevel: RiskLevel,
        val confidence: Float,
        val requiresConfirmation: Boolean,
        val targetApp: String? = null,
        val positionMs: Long? = null,
        val deltaMs: Long? = null,
        val clarificationPrompt: String? = null
    )

    private val phoneticFixes = listOf(
        Regex("""\b(spot\s*a\s*pie|sportify|spodify|spotyfy|spotifi)\b""", RegexOption.IGNORE_CASE) to "spotify",
        Regex("""\b(repido|rapedo|rapido\s*app|repedo)\b""", RegexOption.IGNORE_CASE) to "rapido",
        Regex("""\b(oober|uber\s*cab)\b""", RegexOption.IGNORE_CASE) to "uber",
        Regex("""\b(patton|patten|pettern)\b""", RegexOption.IGNORE_CASE) to "pattern",
        Regex("""\b(unlok|un\s*lock|anlock)\b""", RegexOption.IGNORE_CASE) to "unlock",
        Regex("""\b(lok\s*kar|lock\s*kar|lauk)\b""", RegexOption.IGNORE_CASE) to "lock kar",
        Regex("""\b(whatsap|watsap|whtsapp|whats\s*app)\b""", RegexOption.IGNORE_CASE) to "whatsapp",
        Regex("""\b(g\s*mail|jee\s*mail|jimail)\b""", RegexOption.IGNORE_CASE) to "gmail",
        Regex("""\b(peeche|piche|peechhe|paachhal|pachhal)\b""", RegexOption.IGNORE_CASE) to "peeche",
        Regex("""\b(aage|age|aagal|agal)\b""", RegexOption.IGNORE_CASE) to "aage"
    )

    fun normalize(raw: String): String {
        var text = raw.trim()
        phoneticFixes.forEach { (pattern, replacement) ->
            text = pattern.replace(text, replacement)
        }
        return text.replace(Regex("""\s+"""), " ").trim()
    }

    /**
     * Parses spoken duration phrases in English/Hinglish/Hindi/Gujarati into milliseconds.
     * Examples: "dedh minute" -> 90_000L, "1.5 minute" -> 90_000L, "ek minute" -> 60_000L,
     * "aadha minute" -> 30_000L, "2 min 15 sec" -> 135_000L, "45 second" -> 45_000L.
     */
    fun parseDurationMs(text: String): Long? {
        val lower = text.lowercase(Locale.US)
        if (lower.contains("dedh minute") || lower.contains("dedh min") || lower.contains("डेढ़ मिनट") || lower.contains("doad minute")) {
            return 90_000L
        }
        if (lower.contains("dhai minute") || lower.contains("dhai min") || lower.contains("ढाई मिनट")) {
            return 150_000L
        }
        if (lower.contains("aadha minute") || lower.contains("adha minute") || lower.contains("half minute") || lower.contains("ardho minute")) {
            return 30_000L
        }
        if (lower.contains("ek minute") || lower.contains("1 minute") || lower.contains("one minute") || lower.contains("एक मिनट")) {
            return 60_000L
        }

        val decimalMin = Regex("""(\d+(?:\.\d+)?)\s*(?:minute|minutes|min|मिनट)\b""").find(lower)
        val secMatch = Regex("""(\d+(?:\.\d+)?)\s*(?:second|seconds|sec|सेकंड)\b""").find(lower)
        val totalMs = ((decimalMin?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0) * 60_000.0 +
            (secMatch?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0) * 1_000.0).toLong()
        return totalMs.takeIf { it > 0L }
    }

    /**
     * Parses relative seek delta ("thoda peeche" -> -15_000L, "thoda aage" -> +15_000L,
     * "30 second aage" -> +30_000L, "20 sec back" -> -20_000L).
     */
    fun parseRelativeSeekMs(text: String): Long? {
        val lower = text.lowercase(Locale.US)
        val isBack = lower.contains("peeche") || lower.contains("rewind") || lower.contains("back") || lower.contains("पीछे")
        val isForward = lower.contains("aage") || lower.contains("forward") || lower.contains("skip") || lower.contains("आगे")
        if (!isBack && !isForward) return null

        val explicit = parseDurationMs(lower)
        val mag = explicit ?: 15_000L
        return if (isBack) -mag else mag
    }

    fun parse(raw: String, musicCurrentlyPlaying: Boolean = false): ParsedCommand {
        val normalized = normalize(raw)
        val lower = normalized.lowercase(Locale.US)

        val targetApp = when {
            lower.contains("spotify") -> "com.spotify.music"
            lower.contains("music") || lower.contains("gaana") || lower.contains("song") -> "music"
            else -> null
        }

        // Natural-Language Sentry Guard Arm/Disarm (Anti-Touch Intruder Guard)
        if (isSentryDisarmPhrase(lower)) {
            return ParsedCommand(
                rawText = raw,
                normalizedText = normalized,
                intent = "sentry_disarm",
                riskLevel = RiskLevel.SENSITIVE,
                confidence = 0.90f,
                requiresConfirmation = false
            )
        }
        if (isSentryArmPhrase(lower)) {
            return ParsedCommand(
                rawText = raw,
                normalizedText = normalized,
                intent = "sentry_arm",
                riskLevel = RiskLevel.LOW,
                confidence = 0.91f,
                requiresConfirmation = false
            )
        }

        // Voice Unlock (Sensitive)
        if (lower.contains("unlock") || lower.contains("kholo phone") || lower.contains("phone khol")) {
            return ParsedCommand(
                rawText = raw,
                normalizedText = normalized,
                intent = "unlock_phone",
                riskLevel = RiskLevel.SENSITIVE,
                confidence = if (lower.contains("unlock")) 0.93f else 0.72f,
                requiresConfirmation = false, // explicit direct voice unlock command verified by Preferences toggle
                targetApp = null
            )
        }

        // Voice Lock (Sensitive — direct command)
        if ((lower.contains("lock") && (lower.contains("phone") || lower.contains("screen") || lower.contains("kar"))) ||
            lower.contains("screen band")
        ) {
            return ParsedCommand(
                rawText = raw,
                normalizedText = normalized,
                intent = "lock_phone",
                riskLevel = RiskLevel.SENSITIVE,
                confidence = 0.92f,
                requiresConfirmation = false
            )
        }

        // Context-aware "band kar" -> pause if music playing, else prompt/lock check
        if (lower.contains("band kar") || lower.contains("band karo")) {
            return if (musicCurrentlyPlaying || targetApp != null) {
                ParsedCommand(raw, normalized, "music_pause", RiskLevel.LOW, 0.88f, false, targetApp)
            } else {
                ParsedCommand(
                    rawText = raw,
                    normalizedText = normalized,
                    intent = "ambiguous_stop",
                    riskLevel = RiskLevel.SENSITIVE,
                    confidence = 0.55f,
                    requiresConfirmation = true,
                    clarificationPrompt = "Boss, phone lock karoon ya music pause karoon?"
                )
            }
        }

        // Relative seek ("thoda peeche", "30 second aage")
        val delta = parseRelativeSeekMs(lower)
        if (delta != null && (lower.contains("le lo") || lower.contains("karo") || lower.contains("seek") ||
                lower.contains("peeche") || lower.contains("aage") || lower.contains("forward") || lower.contains("rewind"))
        ) {
            return ParsedCommand(raw, normalized, "music_seek_relative", RiskLevel.LOW, 0.90f, false, targetApp, deltaMs = delta)
        }

        // Exact seek ("1.5 minute pe le lo", "dedh minute pe")
        val exact = parseDurationMs(lower)
        if (exact != null && (lower.contains("pe le") || lower.contains("par le") || lower.contains("seek") ||
                lower.contains("jump") || lower.contains("start from") || lower.contains("se bajao"))
        ) {
            return ParsedCommand(raw, normalized, "music_seek_to", RiskLevel.LOW, 0.91f, false, targetApp, positionMs = exact)
        }

        // Ride prep (sensitive before final booking)
        if (lower.contains("uber") || lower.contains("ola") || lower.contains("rapido") || lower.contains("ride")) {
            val provider = when {
                lower.contains("rapido") -> "rapido"
                lower.contains("ola") -> "ola"
                lower.contains("uber") -> "uber"
                else -> "auto_best"
            }
            return ParsedCommand(
                rawText = raw,
                normalizedText = normalized,
                intent = "prepare_ride",
                riskLevel = RiskLevel.SENSITIVE,
                confidence = 0.87f,
                requiresConfirmation = true,
                targetApp = provider,
                clarificationPrompt = "Boss, $provider ride ready karni hai? Final booking confirm kabhi auto nahi karungi."
            )
        }

        // Send / Delete / Gmail send (sensitive confirmation)
        val isSensitiveSendOrDelete = (lower.contains("send") || lower.contains("bhej") || lower.contains("delete") || lower.contains("hata")) &&
            (lower.contains("whatsapp") || lower.contains("gmail") || lower.contains("mail") || lower.contains("sms") || lower.contains("file"))
        if (isSensitiveSendOrDelete) {
            return ParsedCommand(
                rawText = raw,
                normalizedText = normalized,
                intent = "sensitive_action",
                riskLevel = RiskLevel.SENSITIVE,
                confidence = 0.85f,
                requiresConfirmation = true,
                clarificationPrompt = "Boss, bhejne ya delete karne se pehle ek baar confirm kar doon?"
            )
        }

        return ParsedCommand(
            rawText = raw,
            normalizedText = normalized,
            intent = "general",
            riskLevel = RiskLevel.LOW,
            confidence = 0.80f,
            requiresConfirmation = false,
            targetApp = targetApp
        )
    }

    /** Lightweight Levenshtein similarity (0.0..1.0) for fuzzy app/file/command matching. */
    fun similarity(a: String, b: String): Float {
        val s1 = a.lowercase(Locale.US).trim()
        val s2 = b.lowercase(Locale.US).trim()
        if (s1 == s2) return 1f
        if (s1.isEmpty() || s2.isEmpty()) return 0f
        val dist = levenshtein(s1, s2)
        val maxLen = maxOf(s1.length, s2.length)
        return (1f - dist.toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }

    fun levenshtein(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, prev.size)
        }
        return prev[b.length]
    }

    /**
     * Detects natural-language Sentry Guard arm phrases without requiring robotic keywords.
     * Supports Hinglish, Hindi, English, and Gujarati contextual phrasing.
     */
    fun isSentryArmPhrase(lower: String): Boolean {
        val phrases = listOf(
            "dhyaan rakhna", "dhyan rakhna", "dhyan rakhjo", "dhyan rakho",
            "koi chhuye nahi", "koi chhune na", "koi touch na", "koi dekhe nahi",
            "phone sambhal lena", "phone sambhalna", "phone sambhal",
            "charge mein rakh", "charge pe rakh", "charging pe rakh", "charging mein rakh",
            "paani peene ja raha", "pani peene ja raha", "bahar ja raha", "bahaar ja raha",
            "thodi der ja raha", "washroom ja raha", "kitchen ja raha",
            "guard my phone", "watch my phone", "keep an eye on my phone",
            "anti touch on", "sentry guard on", "sentry on", "touch guard on",
            "ध्यान रखना", "कोई छुए नहीं", "फ़ोन संभाल लेना", "फोन संभाल लेना"
        )
        return phrases.any { lower.contains(it) }
    }

    /**
     * Detects natural-language Sentry Guard disarm phrases.
     */
    fun isSentryDisarmPhrase(lower: String): Boolean {
        val phrases = listOf(
            "main aa gaya", "mai aa gaya", "me aa gaya", "i am back", "i'm back",
            "guard band", "sentry band", "sentry off", "touch guard off", "anti touch off",
            "stand down", "disarm sentry", "disarm guard", "alarm band", "siren band",
            "मैं आ गया", "गार्ड बंद"
        )
        return phrases.any { lower.contains(it) }
    }
}
