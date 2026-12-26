package com.jarvis.assistant.security.domain.scanners

import kotlin.math.log2
import kotlin.math.pow

/**
 * 100% OFFLINE password entropy & crack-time estimator.
 * NEVER sends passwords to network, Gemini, Groq, or database.
 */
object PasswordEntropyChecker {

    data class PasswordReport(
        val entropyBits: Double,
        val strength: String, // Weak | Fair | Strong | Very Strong
        val crackTimeEstimate: String,
        val warnings: List<String>
    )

    private val COMMON = setOf("password", "123456", "12345678", "qwerty", "admin", "letmein", "india123", "welcome")

    fun analyze(password: String): PasswordReport {
        if (password.isEmpty()) {
            return PasswordReport(0.0, "Empty", "Instant", listOf("Enter a password to evaluate."))
        }
        var pool = 0
        if (password.any { it.isLowerCase() }) pool += 26
        if (password.any { it.isUpperCase() }) pool += 26
        if (password.any { it.isDigit() }) pool += 10
        if (password.any { !it.isLetterOrDigit() }) pool += 32
        if (pool == 0) pool = 26

        var bits = password.length * log2(pool.toDouble())
        val warnings = mutableListOf<String>()

        if (password.lowercase() in COMMON) {
            bits = bits.coerceAtMost(12.0)
            warnings.add("Common breached password pattern.")
        }
        if (Regex("""(.)\1{2,}""").containsMatchIn(password)) {
            bits -= 10.0
            warnings.add("Contains repeated characters.")
        }
        if (Regex("""(1234|abcd|qwerty|0000)""", RegexOption.IGNORE_CASE).containsMatchIn(password)) {
            bits -= 12.0
            warnings.add("Contains predictable sequence.")
        }
        if (password.length < 10) {
            warnings.add("Use 12+ characters for strong resistance.")
        }

        val finalBits = bits.coerceAtLeast(0.0)
        val strength = when {
            finalBits < 35 -> "Weak"
            finalBits < 55 -> "Fair"
            finalBits < 75 -> "Strong"
            else -> "Very Strong"
        }

        // Assume 10^10 guesses/sec (modern GPU cluster)
        val guesses = 2.0.pow(finalBits.coerceAtMost(100.0))
        val seconds = guesses / 1e10
        val crackText = when {
            seconds < 1 -> "Instant"
            seconds < 60 -> "${seconds.toInt()} sec"
            seconds < 3600 -> "${(seconds / 60).toInt()} min"
            seconds < 86400 -> "${(seconds / 3600).toInt()} hrs"
            seconds < 31_536_000 -> "${(seconds / 86400).toInt()} days"
            seconds < 31_536_000_000.0 -> "${(seconds / 31_536_000.0).toInt()} years"
            else -> "Centuries+"
        }

        return PasswordReport(finalBits, strength, crackText, warnings)
    }
}
