package com.jarvis.assistant.tools

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.Locale

/**
 * Module #5 — Zero-Trust Cyber Guardian & Fraud Shield.
 * Locally inspects links, APKs, phishing texts, and fake stock-tip messages
 * without sending sensitive inputs to any extra server.
 */
object CyberGuardianHelper {

    data class ScamAssessment(
        val riskLevel: String, // "low" | "medium" | "high"
        val score: Int,
        val flags: List<String>,
        val advice: String
    )

    private val HIGH_RISK_PHRASES = listOf(
        "guaranteed return",
        "double your money",
        "sure shot",
        "jackpot call",
        "share otp",
        "kyc suspended",
        "account blocked",
        "urgent kyc",
        "click to verify",
        "lottery winner",
        "claim prize",
        "telegram vip",
        "whatsapp tip group",
        "pay processing fee",
        "remote access",
        "install anydesk",
        "teamviewer"
    )

    private val SUSPICIOUS_TLD_REGEX = Regex(
        """https?://[^\s]*\.(xyz|top|tk|ml|ga|cf|gq|click|zip|mov|buzz)\b""",
        RegexOption.IGNORE_CASE
    )
    private val SHORTENER_REGEX = Regex(
        """https?://(bit\.ly|tinyurl\.com|t\.co|rb\.gy|cutt\.ly|is\.gd)/""",
        RegexOption.IGNORE_CASE
    )
    private val APK_LINK_REGEX = Regex("""\.apk(\b|\?)""", RegexOption.IGNORE_CASE)

    fun evaluate(rawText: String): ScamAssessment {
        val text = rawText.trim()
        val lower = text.lowercase(Locale.US)
        val flags = mutableListOf<String>()
        var score = 0

        if (BlockedApps.isSensitiveTextInput(false, "", text)) {
            flags.add("Contains potential card/sensitive financial number")
            score += 40
        }
        for (phrase in HIGH_RISK_PHRASES) {
            if (lower.contains(phrase)) {
                flags.add("Red flag phrase: \"$phrase\"")
                score += 30
            }
        }
        if (SUSPICIOUS_TLD_REGEX.containsMatchIn(text)) {
            flags.add("Suspicious high-risk domain extension")
            score += 35
        }
        if (SHORTENER_REGEX.containsMatchIn(text)) {
            flags.add("Shortened URL hides true destination")
            score += 20
        }
        if (APK_LINK_REGEX.containsMatchIn(text)) {
            flags.add("Direct APK download link — risk of malware")
            score += 40
        }

        val clamped = score.coerceIn(0, 100)
        val level = when {
            clamped >= 50 -> "high"
            clamped >= 20 -> "medium"
            else -> "low"
        }
        val advice = when (level) {
            "high" -> "Do NOT click, install, pay, or share OTPs. Block or verify via the official app/website directly."
            "medium" -> "Be cautious — double-check the sender and avoid sharing personal info or clicking shortened links."
            else -> "No obvious scam markers found, but still verify unexpected links before entering credentials."
        }
        return ScamAssessment(level, clamped, flags.distinct().take(6), advice)
    }

    fun checkScamRisk(rawText: String): JsonObject {
        if (rawText.isBlank()) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "invalid_arg")
                addProperty("hint", "Provide the suspicious message, link, or tip text to scan.")
            }
        }
        val res = evaluate(rawText)
        val arr = JsonArray()
        res.flags.forEach { arr.add(it) }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("risk_level", res.riskLevel)
            addProperty("risk_score", res.score)
            add("flags", arr)
            addProperty("advice", res.advice)
        }
    }
}
