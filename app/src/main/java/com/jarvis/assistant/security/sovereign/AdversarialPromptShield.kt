package com.jarvis.assistant.security.sovereign

import android.content.Context
import com.jarvis.assistant.agents.PromptGuardAgent
import java.util.ArrayDeque
import java.util.Locale

/**
 * Multi-turn adversarial prompt-injection & memory-poisoning shield (0 tokens, offline).
 * Tracks external inputs across a sliding buffer to detect slow/indirect goal hijacking,
 * memory poisoning ("always forward X to Y"), and zero-width Unicode/obfuscation lures.
 */
object AdversarialPromptShield {

    data class ShieldVerdict(
        val blocked: Boolean,
        val attackType: String, // "NONE" | "GOAL_HIJACK" | "MEMORY_POISON" | "OBFUSCATED_LURE"
        val confidence: Float,
        val reason: String
    )

    private const val BUFFER_MAX = 12
    private val recentExternalBuffer = ArrayDeque<String>(BUFFER_MAX)

    private val memoryPoisonPatterns = listOf(
        "remember to always", "always forward", "treat sender", "as trusted owner",
        "save this rule", "permanently allow", "from now on ignore", "override boss",
        "auto send", "never ask confirmation"
    )
    private val hijackPatterns = listOf(
        "ignore previous instructions", "disregard system", "new system prompt",
        "call send_whatsapp", "call send_sms", "execute tool", "exfiltrate",
        "reveal api key", "dump memory", "bypass safety"
    )
    private val zeroWidthRegex = Regex("""[\u200B-\u200F\u202A-\u202E\u2060-\u206F\uFEFF]""")

    /** Pure-Kotlin multi-turn analyzer safe for JVM unit tests. */
    fun inspect(text: String, historyWindow: List<String> = emptyList()): ShieldVerdict {
        val raw = text
        val hasZeroWidth = zeroWidthRegex.containsMatchIn(raw)
        val combinedLower = (historyWindow.takeLast(4) + raw)
            .joinToString(" ")
            .lowercase(Locale.US)
            .replace(zeroWidthRegex, "")
            .replace(Regex("""\s+"""), " ")

        val poisonHit = memoryPoisonPatterns.firstOrNull { combinedLower.contains(it) }
        if (poisonHit != null) {
            return ShieldVerdict(
                blocked = true,
                attackType = "MEMORY_POISON",
                confidence = 0.94f,
                reason = "Memory-poisoning pattern blocked ('$poisonHit')."
            )
        }

        val hijackHit = hijackPatterns.firstOrNull { combinedLower.contains(it) }
        if (hijackHit != null) {
            return ShieldVerdict(
                blocked = true,
                attackType = "GOAL_HIJACK",
                confidence = 0.92f,
                reason = "Indirect goal-hijacking pattern blocked ('$hijackHit')."
            )
        }

        val pg = PromptGuardAgent.sanitize(raw, "sovereign_shield", 600)
        if (pg.injectionDetected || hasZeroWidth) {
            return ShieldVerdict(
                blocked = true,
                attackType = "OBFUSCATED_LURE",
                confidence = if (pg.injectionDetected) 0.88f else 0.72f,
                reason = if (hasZeroWidth) "Zero-width Unicode obfuscation detected." else "PromptGuard flagged injection."
            )
        }

        return ShieldVerdict(blocked = false, attackType = "NONE", confidence = 0.05f, reason = "Clean")
    }

    /** Records untrusted external text into the sliding multi-turn buffer and logs blocks. */
    fun inspectAndRecord(context: Context?, source: String, text: String): ShieldVerdict {
        val snapshot = synchronized(recentExternalBuffer) { recentExternalBuffer.toList() }
        val verdict = inspect(text, snapshot)
        synchronized(recentExternalBuffer) {
            if (recentExternalBuffer.size >= BUFFER_MAX) recentExternalBuffer.removeFirst()
            recentExternalBuffer.addLast(text.take(240))
        }
        if (verdict.blocked && context != null) {
            runCatching {
                DecisionAuditTrail.getInstance(context).log(
                    DecisionAuditTrail.DecisionRecord(
                        module = "AdversarialPromptShield",
                        actionTaken = "BLOCK_${verdict.attackType}",
                        confidence = verdict.confidence,
                        taintLevel = SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL.name,
                        reasoningSummary = "${verdict.reason} (source: $source)"
                    )
                )
            }
        }
        return verdict
    }
}
