package com.jarvis.assistant.agi

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.agents.PromptGuardAgent
import com.jarvis.assistant.tools.LocalPhishingFastCheck
import java.util.Locale

/**
 * #6 Visual Memory & Smart Screenshot Intelligence (0 API tokens).
 * Extracts amounts (INR/USD), URLs (checked via LocalPhishingFastCheck), order/tracking IDs,
 * and OTP presence from screenshot/clipboard text without sending raw images to cloud LLMs.
 */
object ScreenshotIntelEngine {

    data class ScreenshotIntel(
        val amounts: List<String>,
        val urls: List<String>,
        val trackingIds: List<String>,
        val hasPhishingRisk: Boolean,
        val phishingWarning: String,
        val containsOtp: Boolean,
        val suggestedAction: String
    )

    private val amountRegex = Regex("""(?:₹|rs\.?|inr|\$)\s?(\d{1,3}(?:,\d{3})*(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    private val urlRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val orderRegex = Regex("""\b(?:OD|ORD|INV|AWB|TRK|ORDER)[-#:\s]?([A-Z0-9]{6,20})\b""", RegexOption.IGNORE_CASE)
    private val otpRegex = Regex("""\b(?:otp|verification code|one time password|login code)\b""", RegexOption.IGNORE_CASE)

    fun analyze(rawText: String): ScreenshotIntel {
        val safe = PromptGuardAgent.sanitize(rawText, "screenshot_ocr", 2_000).text
        val hasOtp = otpRegex.containsMatchIn(safe)
        val amounts = amountRegex.findAll(safe).map { it.value.trim() }.distinct().take(5).toList()
        val urls = urlRegex.findAll(safe).map { it.value.trim().trimEnd('.', ',', ')') }.distinct().take(4).toList()
        val tracking = orderRegex.findAll(safe).map { it.groupValues[0].trim() }.distinct().take(3).toList()

        var risky = false
        var warning = ""
        for (url in urls) {
            val verdict = LocalPhishingFastCheck.inspect(url)
            if (verdict.verdict == "DANGEROUS" || verdict.riskScore >= 65) {
                risky = true
                warning = "${verdict.verdict}: ${verdict.reason} ($url)"
                break
            }
        }
        if (!risky && safe.isNotBlank()) {
            val fullCheck = LocalPhishingFastCheck.inspect(safe)
            if (fullCheck.verdict == "DANGEROUS") {
                risky = true
                warning = "${fullCheck.verdict}: ${fullCheck.reason}"
            }
        }

        val action = when {
            risky -> "WARNING — suspicious link/content detected. Do NOT click or pay!"
            hasOtp -> "OTP detected — never share this code with anyone."
            amounts.isNotEmpty() -> "Receipt/bill amount ${amounts.first()} detected — offer to log in Expense Ledger."
            tracking.isNotEmpty() -> "Order/tracking ID ${tracking.first()} found — offer to save as note."
            else -> "No high-priority structured fields detected."
        }
        return ScreenshotIntel(amounts, urls, tracking, risky, warning, hasOtp, action)
    }

    fun toJson(rawText: String): JsonObject {
        val intel = analyze(rawText)
        return JsonObject().apply {
            addProperty("ok", true)
            add("amounts", JsonArray().apply { intel.amounts.forEach { add(it) } })
            add("urls", JsonArray().apply { intel.urls.forEach { add(it) } })
            add("tracking_ids", JsonArray().apply { intel.trackingIds.forEach { add(it) } })
            addProperty("phishing_risk", intel.hasPhishingRisk)
            if (intel.phishingWarning.isNotBlank()) addProperty("phishing_warning", intel.phishingWarning)
            addProperty("contains_otp", intel.containsOtp)
            addProperty("suggested_action", intel.suggestedAction)
        }
    }
}
