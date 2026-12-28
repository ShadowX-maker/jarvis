package com.jarvis.assistant.core.agentic.memory

import android.content.Context
import com.jarvis.assistant.core.agentic.models.MemoryCategory
import com.jarvis.assistant.core.agentic.models.MemoryEntry
import com.jarvis.assistant.data.AutoMemoryExtractor
import java.util.Locale

/**
 * Token-diet episodic memory manager.
 * - Never injects the full memory table into prompts.
 * - Retrieves at most top 3–5 relevant memories using keyword overlap + pin + hit count.
 * - Locally distills high-signal preferences after multi-step goals (0 extra API tokens).
 */
class EpisodicMemoryManager(context: Context) {

    private val appContext = context.applicationContext
    private val dao = EpisodicMemoryDao.getInstance(appContext)

    fun listAll(): List<MemoryEntry> = dao.getAll()

    fun remember(
        category: MemoryCategory,
        key: String,
        value: String,
        confidence: Float = 0.9f,
        isPinned: Boolean = false
    ): Long? {
        if (key.isBlank() || value.isBlank()) return null
        if (AutoMemoryExtractor.containsSensitiveSecret(value)) return null
        val shield = com.jarvis.assistant.security.sovereign.AdversarialPromptShield.inspectAndRecord(
            context = appContext,
            source = "episodic_memory:$key",
            text = "$key $value"
        )
        if (shield.blocked) return null
        return dao.upsert(
            MemoryEntry(
                category = category,
                key = key.trim().take(60),
                value = value.trim().take(240),
                confidence = confidence,
                isPinned = isPinned
            )
        )
    }

    fun update(id: Long, newValue: String): Boolean {
        if (newValue.isBlank() || AutoMemoryExtractor.containsSensitiveSecret(newValue)) return false
        val shield = com.jarvis.assistant.security.sovereign.AdversarialPromptShield.inspectAndRecord(
            context = appContext,
            source = "episodic_memory_update:$id",
            text = newValue
        )
        if (shield.blocked) return false
        return dao.updateValue(id, newValue.take(240))
    }

    fun setPinned(id: Long, pinned: Boolean): Boolean = dao.setPinned(id, pinned)

    fun delete(id: Long): Boolean = dao.deleteById(id)

    /** Returns at most top [maxItems] memories relevant to [query], updating hit counters. */
    fun retrieveTopRelevant(query: String, maxItems: Int = 5): List<MemoryEntry> {
        val ranked = rankRelevant(dao.getAll(), query, maxItems)
        ranked.forEach { if (it.id > 0L) runCatching { dao.markUsed(it.id) } }
        return ranked
    }

    /** Formats retrieved memories into a compact bullet block for LLM prompts. */
    fun formatCompactBlock(query: String, maxItems: Int = 4): String {
        val top = retrieveTopRelevant(query, maxItems)
        if (top.isEmpty()) return ""
        return top.joinToString("\n") { "- [${it.category.label}] ${it.key}: ${it.value}" }
    }

    /**
     * Zero-token local distillation of durable facts after completing a multi-step goal.
     */
    fun distillFromGoal(userGoal: String, finalSummary: String): List<Long> {
        val extracted = extractLocalFacts(userGoal, finalSummary)
        return extracted.mapNotNull { (cat, k, v) -> remember(cat, k, v, confidence = 0.8f) }
    }

    companion object {
        /** Pure-Kotlin relevance scorer safe for JVM unit tests. */
        fun rankRelevant(all: List<MemoryEntry>, query: String, maxItems: Int = 5): List<MemoryEntry> {
            if (all.isEmpty() || maxItems <= 0) return emptyList()
            val qTokens = query.lowercase(Locale.US)
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 2 }
                .toSet()

            return all.map { entry ->
                val text = "${entry.key} ${entry.value} ${entry.category.label}".lowercase(Locale.US)
                val overlap = qTokens.count { tok -> text.contains(tok) }
                val score = (if (entry.isPinned) 100f else 0f) +
                    (overlap * 18f) +
                    (entry.confidence * 5f) +
                    minOf(entry.hitCount, 10) * 1.2f
                entry to score
            }
                .filter { (entry, score) -> entry.isPinned || score >= 18f || qTokens.isEmpty() }
                .sortedByDescending { it.second }
                .take(maxItems.coerceIn(1, 5))
                .map { it.first }
        }

        /** Pure-Kotlin deterministic fact extractor (zero API tokens). */
        fun extractLocalFacts(userGoal: String, summary: String): List<Triple<MemoryCategory, String, String>> {
            val combined = "$userGoal\n$summary"
            val out = mutableListOf<Triple<MemoryCategory, String, String>>()
            val lower = combined.lowercase(Locale.US)

            // Preferred ride app detection
            when {
                lower.contains("rapido") -> out.add(Triple(MemoryCategory.PREFERENCE, "preferred_ride", "Rapido"))
                lower.contains("uber") -> out.add(Triple(MemoryCategory.PREFERENCE, "preferred_ride", "Uber"))
                lower.contains("ola") -> out.add(Triple(MemoryCategory.PREFERENCE, "preferred_ride", "Ola"))
            }
            // Explicit alias / preference pattern: "X = Y" or "X ko Y bolna"
            Regex("""([A-Za-z]{2,18})\s*=\s*([A-Za-z0-9 ]{2,35})""").findAll(combined).take(2).forEach { m ->
                out.add(Triple(MemoryCategory.CONTACT_ALIAS, m.groupValues[1].trim(), m.groupValues[2].trim()))
            }
            return out.distinctBy { it.first to it.second.lowercase(Locale.US) }
        }
    }
}
