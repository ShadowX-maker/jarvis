package com.jarvis.assistant.media.gallery.engine

import android.content.Context
import com.jarvis.assistant.media.gallery.data.GalleryIndexDao
import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity
import java.util.Calendar
import java.util.Locale

/**
 * Natural Hinglish / Hindi / English semantic search over the local Gallery SQLite index.
 * Runs 100% offline with 0 LLM tokens.
 */
object SemanticGallerySearch {

    data class SearchResult(
        val item: GalleryIndexEntity,
        val score: Int,
        val matchReason: String
    )

    private val STOP_WORDS = setOf(
        "the", "a", "an", "my", "mera", "meri", "mere", "wala", "wali", "photo", "photos",
        "image", "images", "pic", "pics", "show", "find", "dikhao", "dhoondho", "nikalo",
        "ka", "ki", "ke", "mein", "me", "se", "par", "pe", "from", "of", "in", "last"
    )

    private val DAY_MS = 24L * 60L * 60L * 1000L

    fun search(context: Context, query: String, limit: Int = 6): List<SearchResult> {
        val dao = GalleryIndexDao.getInstance(context)
        val candidates = dao.getRecent(limit = 400)
        return rankCandidates(candidates, query, System.currentTimeMillis(), limit)
    }

    /**
     * Pure JVM ranking engine so Hinglish/time/type parsing is directly unit-testable.
     */
    fun rankCandidates(
        candidates: List<GalleryIndexEntity>,
        query: String,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = 6
    ): List<SearchResult> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return candidates.take(limit).map { SearchResult(it, 1, "Recent photo") }

        val timeWindow = parseTimeWindow(q, nowMs)
        val wantsScreenshot = q.contains("screenshot") || q.contains("screen shot") || q.contains("ss ")
        val wantsReceipt = listOf("bill", "receipt", "invoice", "payment", "upi", "kharcha").any { q.contains(it) }
        val wantsNotes = listOf("note", "notes", "whiteboard", "board", "college", "study", "document", "doc").any { q.contains(it) }
        val wantsSelfie = q.contains("selfie") || q.contains("portrait")
        val wantsWhatsApp = q.contains("whatsapp") || q.contains("wa ")

        val keywords = q.split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 && it !in STOP_WORDS }

        return candidates.mapNotNull { item ->
            var score = 0
            val reasons = mutableListOf<String>()

            if (timeWindow != null && item.dateTakenMs in timeWindow.first..timeWindow.second) {
                score += 35
                reasons.add(timeWindow.third)
            }
            if (wantsScreenshot && item.isScreenshot) {
                score += 30
                reasons.add("Screenshot")
            }
            if (wantsReceipt && (item.labels.contains("receipt") || item.ocrText.contains("₹") || item.ocrText.contains("total", true))) {
                score += 30
                reasons.add("Receipt/Bill")
            }
            if (wantsNotes && (item.labels.contains("document") || item.labels.contains("notes"))) {
                score += 28
                reasons.add("Notes/Doc")
            }
            if (wantsSelfie && item.labels.contains("selfie")) {
                score += 25
                reasons.add("Selfie")
            }
            if (wantsWhatsApp && item.bucketName.contains("whatsapp", true)) {
                score += 22
                reasons.add("WhatsApp")
            }

            val haystack = "${item.displayName} ${item.bucketName} ${item.labels} ${item.ocrText}".lowercase(Locale.ROOT)
            for (kw in keywords) {
                if (haystack.contains(kw)) {
                    score += if (item.ocrText.lowercase(Locale.ROOT).contains(kw)) 18 else 14
                    reasons.add("Matched '$kw'")
                }
            }

            if (score <= 0) null
            else SearchResult(item, score, reasons.distinct().take(3).joinToString(" · "))
        }.sortedWith(compareByDescending<SearchResult> { it.score }.thenByDescending { it.item.dateTakenMs })
            .take(limit)
    }

    private fun parseTimeWindow(query: String, nowMs: Long): Triple<Long, Long, String>? {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfToday = cal.timeInMillis

        return when {
            query.contains("aaj") || query.contains("today") ->
                Triple(startOfToday, nowMs, "Today")
            query.contains("kal") || query.contains("yesterday") ->
                Triple(startOfToday - DAY_MS, startOfToday - 1L, "Yesterday")
            query.contains("pichle hafte") || query.contains("last week") || query.contains("this week") ->
                Triple(nowMs - 7L * DAY_MS, nowMs, "Last 7 days")
            query.contains("last month") || query.contains("pichle mahine") ->
                Triple(nowMs - 30L * DAY_MS, nowMs, "Last 30 days")
            else -> null
        }
    }
}
