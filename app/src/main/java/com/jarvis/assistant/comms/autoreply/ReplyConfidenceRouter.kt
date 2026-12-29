package com.jarvis.assistant.comms.autoreply

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 3-tier autonomy gate + anti-loop throttle (`max 1` auto-reply per contact per `30 minutes`).
 * - `BLOCK_MANUAL`: money/UPI/OTP/password/legal/HR/conflict signals or `UNKNOWN` sender.
 * - `AUTO_SAFE`: routine pings from whitelisted trusted contacts while in `DRIVING`/`STUDY`/`SLEEP`.
 * - `DRAFT_CONFIRM`: everything else (plans, file requests, scheduling).
 */
object ReplyConfidenceRouter {

    const val ANTI_LOOP_COOLDOWN_MS: Long = 30L * 60L * 1000L // 30 min

    private val BLOCK_KEYWORDS = listOf(
        "otp", "upi", "pin", "cvv", "password", "passcode", "transfer", "payment",
        "₹", "rs.", "bank", "loan", "legal", "notice", "offer letter", "salary", "hr ",
        "court", "police", "cbi", "angry", "breakup", "sorry", "fight", "urgent money"
    )

    private val ROUTINE_PING_KEYWORDS = listOf(
        "where are you", "kahan ho", "kaha ho", "reached", "pahunch", "call when free",
        "free hoke call", "call me", "ok?", "busy?"
    )

    private val ALLOWED_AUTO_MODES = setOf("DRIVING", "STUDY", "SLEEP")

    private val lastAutoReplyAtMs = ConcurrentHashMap<String, Long>()

    @Volatile
    var autoReplyEnabled: Boolean = false

    @Volatile
    var allowAutoSafe: Boolean = true

    @Volatile
    var allowedModes: Set<String> = ALLOWED_AUTO_MODES

    fun classify(
        incomingText: String,
        persona: ContactPersona,
        activeMode: String,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<ReplyTier, String> {
        val lower = incomingText.trim().lowercase(Locale.ROOT)

        // Hard safety block: sensitive, financial, legal/HR, or emotional conflict.
        val blockHit = BLOCK_KEYWORDS.firstOrNull { lower.contains(it) }
        if (blockHit != null) {
            return ReplyTier.BLOCK_MANUAL to "Sensitive topic detected ('$blockHit') — manual reply only."
        }

        // Never auto-reply to unknown senders.
        if (persona.relationship == RelationshipType.UNKNOWN && !persona.isWhitelistedAutoSafe) {
            return ReplyTier.BLOCK_MANUAL to "Unknown sender — never auto-sent."
        }

        // Anti-loop throttle check for AUTO_SAFE eligibility.
        val lastAt = lastAutoReplyAtMs[persona.contactKey]
        val throttled = lastAt != null && (nowMs - lastAt) < ANTI_LOOP_COOLDOWN_MS

        val isRoutine = ROUTINE_PING_KEYWORDS.any { lower.contains(it) }
        val modeAllowed = activeMode.trim().uppercase(Locale.ROOT) in allowedModes

        if (autoReplyEnabled && allowAutoSafe && persona.isWhitelistedAutoSafe && isRoutine && modeAllowed && !throttled) {
            return ReplyTier.AUTO_SAFE to "Routine ping from trusted contact during $activeMode mode."
        }

        val reason = when {
            throttled && isRoutine -> "Anti-loop throttle active (already auto-replied within 30m) — draft prepared."
            isRoutine -> "Routine ping — ready for 1-tap confirmation."
            else -> "Requires Boss review before sending."
        }
        return ReplyTier.DRAFT_CONFIRM to reason
    }

    fun recordAutoReplySent(contactKey: String, nowMs: Long = System.currentTimeMillis()) {
        lastAutoReplyAtMs[PersonaMirrorEngine.normalizeKey(contactKey)] = nowMs
    }

    fun clearThrottleForTest() {
        lastAutoReplyAtMs.clear()
    }
}
