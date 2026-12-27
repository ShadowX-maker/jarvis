package com.jarvis.assistant.tools

import java.net.URI
import java.util.Locale

/**
 * Stage-1 local phishing/scam fast-check (0 cloud API tokens, <5ms).
 * Immediately flags obvious high-risk URLs/SMS patterns or clears well-known safe domains,
 * reserving Tavily/LLM scans only for ambiguous links.
 */
object LocalPhishingFastCheck {

    data class FastVerdict(
        val resolvedLocally: Boolean,
        val riskScore: Int,
        val verdict: String, // "SAFE" | "SUSPICIOUS" | "DANGEROUS"
        val reason: String
    )

    private val suspiciousTlds = listOf(".xyz", ".top", ".click", ".loan", ".gq", ".tk", ".ml", ".cf", ".work", ".zip")
    private val trustedDomains = listOf(
        "google.com", "youtube.com", "github.com", "wikipedia.org", "android.com",
        "microsoft.com", "apple.com", "amazon.in", "flipkart.com", "sbi.co.in",
        "hdfcbank.com", "icicibank.com", "npci.org.in"
    )
    private val scamKeywords = listOf(
        "kyc update", "account blocked", "account suspended", "lottery winner", "click immediately",
        "verify otp", "urgent refund", "prize won", "bit.ly", "tinyurl.com", ".pdf.apk", ".apk"
    )

    fun inspect(input: String): FastVerdict {
        val lower = input.lowercase(Locale.US).trim()
        if (lower.isBlank()) {
            return FastVerdict(true, 0, "SAFE", "No URL or message content provided.")
        }

        // High-confidence dangerous signals
        if (lower.contains(".pdf.apk") || lower.contains(".jpg.apk") || lower.contains(".doc.exe")) {
            return FastVerdict(true, 96, "DANGEROUS", "Double-extension executable disguised as a document/image.")
        }
        val ipUrl = Regex("""https?://\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?(?:/|\b)""").containsMatchIn(lower)
        if (ipUrl) {
            return FastVerdict(true, 88, "DANGEROUS", "Direct raw IP URL detected (common phishing tactic).")
        }

        val host = extractHost(lower)
        if (host != null) {
            val isTrusted = trustedDomains.any { d -> host == d || host.endsWith(".$d") }
            if (isTrusted && lower.startsWith("https://") && !lower.contains("@")) {
                return FastVerdict(true, 5, "SAFE", "Verified HTTPS trusted domain ($host).")
            }
            if (lower.contains("@") && lower.startsWith("http")) {
                return FastVerdict(true, 85, "DANGEROUS", "URL uses '@' userinfo trick to mask real destination host.")
            }
            if (suspiciousTlds.any { host.endsWith(it) }) {
                return FastVerdict(false, 68, "SUSPICIOUS", "High-risk TLD detected ($host).")
            }
        }

        val hits = scamKeywords.filter { lower.contains(it) }
        if (hits.size >= 2) {
            return FastVerdict(true, 84, "DANGEROUS", "Multiple scam indicators found: ${hits.joinToString(", ")}.")
        }
        if (hits.size == 1) {
            return FastVerdict(false, 55, "SUSPICIOUS", "Contains suspicious indicator: ${hits.first()}.")
        }
        return FastVerdict(false, 20, "SUSPICIOUS", "Needs cloud reputation check.")
    }

    private fun extractHost(raw: String): String? = runCatching {
        val urlMatch = Regex("""https?://[^\s]+""").find(raw)?.value ?: return null
        URI(urlMatch).host?.lowercase(Locale.US)
    }.getOrNull()
}
