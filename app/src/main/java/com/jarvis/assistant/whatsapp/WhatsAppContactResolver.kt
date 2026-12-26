package com.jarvis.assistant.whatsapp

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.jarvis.assistant.core.TtlCache
import java.util.Locale
import kotlin.math.min

/**
 * Fuzzy contact & WhatsApp chat resolver using Android ContactsContract,
 * alias mappings, recent WhatsApp notification senders, and an LRU+TTL cache.
 * Handles duplicates honestly by returning Ambiguous(candidates) when scores tie.
 */
object WhatsAppContactResolver {

    data class ContactCandidate(
        val name: String,
        val phone: String = "",
        val source: String = "contacts", // contacts | notification | alias
        val score: Int = 0
    )

    sealed class Resolution {
        data class Resolved(val contact: ContactCandidate) : Resolution()
        data class Ambiguous(val candidates: List<ContactCandidate>) : Resolution()
        data class NotFound(val query: String) : Resolution()
    }

    private val contactCache = TtlCache<String, List<ContactCandidate>>(maxEntries = 4, defaultTtlMs = 2 * 60_000L)

    fun resolve(
        context: Context,
        rawQuery: String,
        aliases: Map<String, String> = emptyMap(),
        recentSenders: List<String> = WhatsAppQuickReplyStore.recentSenderNames()
    ): Resolution {
        val q = rawQuery.trim()
        if (q.isEmpty()) return Resolution.NotFound(rawQuery)

        // Apply alias if configured (e.g., "Mom" -> "Anita Sharma")
        val aliasHit = aliases.entries.firstOrNull { it.key.equals(q, ignoreCase = true) }?.value
        val target = aliasHit ?: q

        val all = mutableListOf<ContactCandidate>()
        // 1. Recent WhatsApp notification senders (covers groups like "college group" too!)
        for (sender in recentSenders) {
            all.add(ContactCandidate(name = sender, phone = "", source = "notification"))
        }
        // 2. Device ContactsContract (if permission granted)
        all.addAll(loadContactsCached(context))

        return matchCandidates(target, all, recentSenders)
    }

    /**
     * Pure-Kotlin fuzzy matching & duplicate tie-breaker (directly unit-testable on JVM).
     */
    internal fun matchCandidates(
        query: String,
        candidates: List<ContactCandidate>,
        recentSenders: List<String> = emptyList()
    ): Resolution {
        val normQ = query.trim().lowercase(Locale.US)
        if (normQ.isEmpty()) return Resolution.NotFound(query)

        val recentLower = recentSenders.map { it.trim().lowercase(Locale.US) }.toSet()

        val scored = candidates
            .map { c ->
                val score = similarityScore(normQ, c.name.trim().lowercase(Locale.US)) +
                    if (c.name.trim().lowercase(Locale.US) in recentLower) 6 else 0
                c.copy(score = score)
            }
            .filter { it.score >= 55 }
            .distinctBy { "${it.name.lowercase(Locale.US)}|${it.phone.filter(Char::isDigit).takeLast(10)}" }
            .sortedByDescending { it.score }

        if (scored.isEmpty()) return Resolution.NotFound(query)

        val top = scored.first()
        val closeTies = scored.filter { it.score >= top.score - 4 && it.name.equals(top.name, true).not() }
        // If multiple distinct contacts are near-identical (e.g., "Rahul Verma" & "Rahul Patel"), report ambiguous!
        if (closeTies.isNotEmpty() && top.score < 100) {
            return Resolution.Ambiguous((listOf(top) + closeTies).take(4))
        }
        return Resolution.Resolved(top)
    }

    internal fun similarityScore(query: String, candidate: String): Int {
        if (query == candidate) return 100
        if (candidate.startsWith(query)) return 88
        val words = candidate.split(Regex("""\s+"""))
        if (words.any { it == query }) return 84
        if (candidate.contains(query)) return 76
        if (query.contains(candidate) && candidate.length >= 3) return 70
        val dist = levenshtein(query, candidate.take(query.length + 3))
        val maxLen = maxOf(query.length, 1)
        val ratio = 1.0 - (dist.toDouble() / maxLen.toDouble())
        return if (ratio >= 0.65) (ratio * 78).toInt() else 0
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }

    private fun loadContactsCached(context: Context): List<ContactCandidate> {
        contactCache.get("all")?.let { return it }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val list = mutableListOf<ContactCandidate>()
        runCatching {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                null
            )
            cursor?.use { c ->
                val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (c.moveToNext() && list.size < 500) {
                    val nm = if (nameIdx >= 0) c.getString(nameIdx).orEmpty().trim() else ""
                    val num = if (numIdx >= 0) c.getString(numIdx).orEmpty().trim() else ""
                    if (nm.isNotEmpty()) list.add(ContactCandidate(nm, num, "contacts"))
                }
            }
        }
        contactCache.put("all", list)
        return list
    }

    fun invalidateCache() {
        contactCache.clear()
    }
}
