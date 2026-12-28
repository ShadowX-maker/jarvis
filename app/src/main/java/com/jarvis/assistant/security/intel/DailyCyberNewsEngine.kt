package com.jarvis.assistant.security.intel

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.agents.PromptGuardAgent
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.tools.TavilySearchHelper
import java.util.Locale
import java.util.UUID

/**
 * Fetches, deduplicates, sanitizes, and caches daily global cybersecurity intelligence
 * (CVEs, zero-days, Android threats, India CERT-In advisories) with a 6-hour SQLite cache.
 */
object DailyCyberNewsEngine {

    const val CACHE_TTL_MS = 6 * 60 * 60_000L
    private const val PREFS_NAME = "friday_cyber_news_meta"
    private const val KEY_LAST_FETCH_MS = "last_fetch_ms"

    fun isCacheFresh(lastFetchMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        lastFetchMs > 0L && (nowMs - lastFetchMs) in 0L until CACHE_TTL_MS

    fun getNews(
        context: Context,
        prefs: JarvisPreferences,
        category: String = "all",
        limit: Int = 5,
        forceRefresh: Boolean = false
    ): JsonObject {
        val dao = CyberNewsDao.getInstance(context)
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastFetch = sp.getLong(KEY_LAST_FETCH_MS, 0L)
        val cachedAll = dao.getAll("all", 20)

        val shouldRefresh = forceRefresh || cachedAll.isEmpty() || !isCacheFresh(lastFetch)
        if (shouldRefresh) {
            val fetched = fetchFromTavily(prefs)
            if (fetched.isNotEmpty()) {
                dao.replaceAll(fetched)
                sp.edit().putLong(KEY_LAST_FETCH_MS, System.currentTimeMillis()).apply()
            } else if (cachedAll.isEmpty()) {
                dao.replaceAll(curatedOfflineDefaults())
            }
        }

        val items = dao.getAll(category, limit.coerceIn(1, 15))
        val arr = JsonArray()
        items.forEach { n ->
            arr.add(JsonObject().apply {
                addProperty("id", n.id)
                addProperty("title", n.title)
                addProperty("source", n.source)
                addProperty("category", n.category)
                addProperty("severity", n.severity)
                addProperty("summary", n.shortSummary)
                addProperty("why_it_matters", n.whyItMatters)
                addProperty("url", n.url)
            })
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", items.size)
            addProperty("cached_6h", !shouldRefresh)
            add("items", arr)
            addProperty(
                "message",
                if (items.isEmpty()) "No cybersecurity advisories found for '$category'."
                else "Top ${items.size} cyber intel item(s): ${items.take(3).joinToString(" | ") { "${it.severity}: ${it.title}" }}"
            )
        }
    }

    private fun fetchFromTavily(prefs: JarvisPreferences): List<CyberNewsDao.CyberNewsItem> {
        val queries = listOf(
            "latest critical CVE zero day cybersecurity news" to "ZERO_DAY",
            "Android security bulletin malware APK threat" to "ANDROID",
            "CERT-In India cybersecurity advisory UPI scam" to "INDIA_CERT"
        )
        val collected = mutableListOf<CyberNewsDao.CyberNewsItem>()
        val now = System.currentTimeMillis()
        for ((q, cat) in queries) {
            val obj = runCatching { TavilySearchHelper.search(prefs, q, includeImages = false) }.getOrNull() ?: continue
            if (obj.get("ok")?.asBoolean != true) continue
            obj.getAsJsonArray("results")?.take(3)?.forEach { el ->
                val r = el.asJsonObject
                val title = PromptGuardAgent.sanitize(r.get("title")?.asString.orEmpty(), "cyber_news", 140).text
                val snippet = PromptGuardAgent.sanitize(r.get("snippet")?.asString.orEmpty(), "cyber_news", 220).text
                val url = r.get("url")?.asString.orEmpty()
                if (title.isNotBlank()) {
                    collected.add(
                        CyberNewsDao.CyberNewsItem(
                            id = UUID.nameUUIDFromBytes("$title|$url".toByteArray()).toString().take(12),
                            title = title,
                            source = url.substringAfter("://").substringBefore("/").ifBlank { "Threat Intel" },
                            category = cat,
                            severity = inferSeverity("$title $snippet"),
                            shortSummary = snippet.ifBlank { title },
                            whyItMatters = actionTipForCategory(cat),
                            url = url,
                            publishedAtMs = now
                        )
                    )
                }
            }
        }
        return collected.distinctBy { it.title.lowercase(Locale.US) }
    }

    fun inferSeverity(text: String): String {
        val lower = text.lowercase(Locale.US)
        return when {
            listOf("zero-day", "zero day", "actively exploited", "critical", "rce", "kev").any { lower.contains(it) } -> "CRITICAL"
            listOf("high", "malware", "breach", "ransomware", "cert-in", "scam", "apk").any { lower.contains(it) } -> "HIGH"
            else -> "INFO"
        }
    }

    private fun actionTipForCategory(cat: String): String = when (cat) {
        "ANDROID" -> "Keep Google Play Protect ON and avoid sideloaded APKs."
        "INDIA_CERT" -> "Never share OTP/screen-share; verify advisories on cert-in.org.in."
        "ZERO_DAY" -> "Update affected software/OS immediately when vendor patch drops."
        else -> "Monitor accounts and rotate passwords if impacted."
    }

    fun curatedOfflineDefaults(): List<CyberNewsDao.CyberNewsItem> {
        val now = System.currentTimeMillis()
        return listOf(
            CyberNewsDao.CyberNewsItem(
                id = "offline_1",
                title = "Always Verify CISA KEV & Patch Critical Browser/OS Flaws",
                source = "Offline Briefing",
                category = "ZERO_DAY",
                severity = "HIGH",
                shortSummary = "Actively exploited vulnerabilities are prioritized in CISA's Known Exploited Vulnerabilities catalog.",
                whyItMatters = "Keep Chrome, Android, and router firmware updated to block drive-by attacks.",
                url = "https://www.cisa.gov/known-exploited-vulnerabilities-catalog",
                publishedAtMs = now
            ),
            CyberNewsDao.CyberNewsItem(
                id = "offline_2",
                title = "Watch for Fake .pdf.apk & Accessibility Spyware Campaigns",
                source = "Offline Briefing",
                category = "ANDROID",
                severity = "CRITICAL",
                shortSummary = "Attackers disguise Android banking trojans as wedding invites, challans, or KYC PDFs.",
                whyItMatters = "Never grant Accessibility permission to sideloaded apps; scan suspicious links first.",
                url = "https://source.android.com/docs/security/bulletin",
                publishedAtMs = now - 60_000L
            ),
            CyberNewsDao.CyberNewsItem(
                id = "offline_3",
                title = "CERT-In Alert Reminder: Digital Arrest & UPI Collect Scams",
                source = "Offline Briefing",
                category = "INDIA_CERT",
                severity = "HIGH",
                shortSummary = "No police/CBI/ED officer conducts arrest interrogations over video call or demands money transfers.",
                whyItMatters = "Disconnect immediately and report cyber fraud at cybercrime.gov.in or 1930.",
                url = "https://www.cert-in.org.in",
                publishedAtMs = now - 120_000L
            )
        )
    }
}
