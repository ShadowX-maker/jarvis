package com.jarvis.assistant.tools

import android.content.ClipboardManager
import android.content.Context
import com.google.gson.JsonObject

/**
 * On-demand privacy-safe clipboard reader (scrubs OTPs and payment card numbers)
 * and shared-content holder for the Home Visual/Share Co-Pilot card.
 */
object ClipboardHelper {

    data class SharedItem(
        val text: String,
        val imageUri: String? = null,
        val sourceLabel: String = "Shared"
    )

    private val OTP_REGEX = Regex("""\b(otp|one[- ]?time|verification code|cvv|pin)\b""", RegexOption.IGNORE_CASE)
    private val LONG_DIGIT_CODE = Regex("""\b\d{4,8}\b""")

    fun readClipboard(context: Context): JsonObject {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val raw = runCatching {
            if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            } else {
                ""
            }
        }.getOrDefault("").trim()

        if (raw.isEmpty()) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "clipboard_empty")
                addProperty("hint", "Clipboard is empty or restricted while app is in background.")
            }
        }
        if (BlockedApps.isSensitiveTextInput(false, "", raw)) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "sensitive_content_blocked")
                addProperty("hint", "Refusing to read clipboard content that looks like a payment card number.")
            }
        }
        if (looksLikeOtpOrSecret(raw)) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "otp_blocked")
                addProperty("hint", "Clipboard appears to contain an OTP/PIN/secret and was scrubbed for privacy.")
            }
        }

        val safe = com.jarvis.assistant.agents.PromptGuardAgent.sanitize(raw, "clipboard", 1_200)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("text", safe.text)
            addProperty("length", raw.length)
            if (safe.injectionDetected) addProperty("injection_sanitized", true)
            addProperty("message", "Clipboard content read safely.")
        }
    }

    internal fun looksLikeOtpOrSecret(text: String): Boolean {
        return OTP_REGEX.containsMatchIn(text) && LONG_DIGIT_CODE.containsMatchIn(text)
    }

    internal fun scrubSharedText(raw: String): String {
        val trimmed = raw.trim().take(1_200)
        if (trimmed.isEmpty()) return ""
        if (BlockedApps.isSensitiveTextInput(false, "", trimmed)) {
            return "[Sensitive card number redacted for privacy]"
        }
        if (looksLikeOtpOrSecret(trimmed)) {
            return "[OTP or verification code redacted for privacy]"
        }
        return trimmed
    }
}
