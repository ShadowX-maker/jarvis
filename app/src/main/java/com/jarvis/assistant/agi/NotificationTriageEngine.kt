package com.jarvis.assistant.agi

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.agents.PromptGuardAgent
import java.util.ArrayDeque
import java.util.Locale

/**
 * #1 Smart Notification Triage & Ambient Briefing (0 API tokens).
 * Classifies incoming notifications locally into URGENT / VIP / OTP / PROMO / CHAT,
 * silently mutes promo noise in briefings, and produces crisp spoken digests.
 */
object NotificationTriageEngine {

    enum class TriageCategory { URGENT, VIP, OTP, CHAT, PROMO }

    data class TriagedNotification(
        val packageName: String,
        val appName: String,
        val sender: String,
        val body: String,
        val category: TriageCategory,
        val timestampMs: Long
    )

    private const val MAX_BUFFER = 80
    private val buffer = ArrayDeque<TriagedNotification>(MAX_BUFFER)

    private val promoTerms = listOf(
        "off today", "% off", "flat rs", "sale ends", "cashback", "coupon",
        "promo", "limited offer", "shop now", "order now", "free delivery",
        "use code", "discount", "flash deal", "win prizes", "subscribe"
    )
    private val urgentTerms = listOf(
        "urgent", "asap", "emergency", "immediately", "deadline", "failed",
        "payment due", "bill due", "overdue", "security alert", "unauthorized",
        "flight delayed", "cancelled", "hospital", "meeting in"
    )
    private val otpTerms = listOf("otp", "verification code", "one time password", "login code", "passcode", "2fa")
    private val chatPackages = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger",
        "com.google.android.apps.messaging", "com.instagram.android", "com.Slack"
    )

    /** Pure-Kotlin zero-token notification classifier safe for JVM unit tests. */
    fun classify(
        packageName: String,
        sender: String,
        text: String,
        isVipSender: Boolean = false
    ): TriageCategory {
        val combined = "$sender $text".lowercase(Locale.US)
        if (otpTerms.any { combined.contains(it) }) return TriageCategory.OTP
        if (isVipSender) return TriageCategory.VIP
        if (urgentTerms.any { combined.contains(it) }) return TriageCategory.URGENT
        if (promoTerms.any { combined.contains(it) }) return TriageCategory.PROMO
        if (packageName in chatPackages) return TriageCategory.CHAT
        return TriageCategory.PROMO
    }

    fun record(
        packageName: String,
        appName: String,
        sender: String,
        rawText: String,
        isVipSender: Boolean = false,
        timestampMs: Long = System.currentTimeMillis()
    ) {
        val cat = classify(packageName, sender, rawText, isVipSender)
        // Never keep raw OTP codes in memory buffers
        val safeText = if (cat == TriageCategory.OTP) {
            "[OTP message received — redacted for security]"
        } else {
            PromptGuardAgent.sanitize(rawText, "triage:$appName", 180).text
        }
        val safeSender = PromptGuardAgent.sanitize(sender, "triage_sender", 64).text
        val item = TriagedNotification(packageName, appName, safeSender, safeText, cat, timestampMs)
        synchronized(buffer) {
            if (buffer.size >= MAX_BUFFER) buffer.removeFirst()
            buffer.addLast(item)
        }
    }

    fun recent(limit: Int = 20): List<TriagedNotification> = synchronized(buffer) {
        buffer.toList().asReversed().take(limit.coerceIn(1, MAX_BUFFER))
    }

    fun clear() = synchronized(buffer) { buffer.clear() }

    /** Builds a crisp spoken briefing skipping PROMO noise and redacting OTPs. */
    fun buildBriefingSummary(items: List<TriagedNotification>, maxHighlights: Int = 4): String {
        val important = items.filter { it.category == TriageCategory.VIP || it.category == TriageCategory.URGENT || it.category == TriageCategory.CHAT }
        val promoCount = items.count { it.category == TriageCategory.PROMO }
        if (important.isEmpty()) {
            return if (promoCount > 0) {
                "Koi urgent notification nahi hai Boss. $promoCount promo alerts silently filter kiye."
            } else {
                "Sab clear hai Boss — koi important unread notification nahi."
            }
        }
        val highlights = important
            .sortedBy {
                when (it.category) {
                    TriageCategory.VIP -> 0
                    TriageCategory.URGENT -> 1
                    else -> 2
                }
            }
            .take(maxHighlights)
            .joinToString("; ") { "${it.category.name} · ${it.sender.ifBlank { it.appName }}: ${it.body.take(70)}" }
        val promoNote = if (promoCount > 0) " ($promoCount promos muted.)" else ""
        return "Boss, ${important.size} important alerts: $highlights.$promoNote"
    }

    fun toJson(@Suppress("UNUSED_PARAMETER") context: Context, limit: Int = 10): JsonObject {
        val items = recent(limit)
        val arr = JsonArray()
        items.filter { it.category != TriageCategory.PROMO }.take(limit).forEach { n ->
            arr.add(JsonObject().apply {
                addProperty("category", n.category.name)
                addProperty("app", n.appName)
                addProperty("sender", n.sender)
                addProperty("text", n.body)
                addProperty("ts", n.timestampMs)
            })
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("important_count", items.count { it.category == TriageCategory.VIP || it.category == TriageCategory.URGENT || it.category == TriageCategory.CHAT })
            addProperty("promo_muted", items.count { it.category == TriageCategory.PROMO })
            addProperty("otp_redacted", items.count { it.category == TriageCategory.OTP })
            addProperty("summary", buildBriefingSummary(items))
            add("items", arr)
        }
    }
}
