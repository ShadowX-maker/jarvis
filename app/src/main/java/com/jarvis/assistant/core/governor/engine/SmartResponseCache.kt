package com.jarvis.assistant.core.governor.engine

import android.content.Context
import com.jarvis.assistant.core.governor.registry.CacheDomain
import com.jarvis.assistant.core.governor.registry.CachedResponseEntity
import com.jarvis.assistant.core.governor.registry.GovernorDatabase
import java.security.MessageDigest
import java.util.Locale

/**
 * Tier-1 normalized SQLite TTL response cache (0 API tokens on hit).
 * TTLs: Weather 20m, Stocks 5m, News 30m, Static facts 24h, General 10m.
 * Supports 2x TTL multiplier when a provider crosses 80% of its daily soft quota.
 */
class SmartResponseCache(context: Context) {

    private val db = GovernorDatabase.getInstance(context)

    fun get(prompt: String, domain: CacheDomain): CachedResponseEntity? {
        val key = buildCacheKey(prompt, domain)
        return db.getCachedResponse(key)
    }

    fun put(
        prompt: String,
        domain: CacheDomain,
        responseText: String,
        providerId: String,
        doubleTtlForHighQuota: Boolean = false
    ) {
        if (responseText.isBlank()) return
        val now = System.currentTimeMillis()
        val ttl = computeEffectiveTtlMs(domain, doubleTtlForHighQuota)
        val key = buildCacheKey(prompt, domain)
        db.putCachedResponse(
            CachedResponseEntity(
                cacheKey = key,
                domain = domain.name,
                responseText = responseText,
                providerId = providerId,
                createdAtMs = now,
                expiresAtMs = now + ttl
            )
        )
    }

    fun clearExpired() = db.clearExpiredCache()

    companion object {
        /** Pure normalized key builder safe for JVM unit tests. */
        fun buildCacheKey(prompt: String, domain: CacheDomain): String {
            val normalized = prompt.lowercase(Locale.US)
                .replace("'", "")
                .replace("’", "")
                .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            val raw = "${domain.name}|$normalized"
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }.take(32)
        }

        fun computeEffectiveTtlMs(domain: CacheDomain, doubleTtl: Boolean): Long =
            if (doubleTtl) domain.defaultTtlMs * 2L else domain.defaultTtlMs

        fun inferDomain(prompt: String): CacheDomain {
            val lower = prompt.lowercase(Locale.US)
            return when {
                lower.contains("weather") || lower.contains("temperature") || lower.contains("mausam") || lower.contains("aqi") -> CacheDomain.WEATHER
                lower.contains("stock") || lower.contains("nifty") || lower.contains("sensex") || lower.contains("share price") || lower.contains("ipo") -> CacheDomain.STOCKS
                lower.contains("news") || lower.contains("headline") || lower.contains("khabar") -> CacheDomain.NEWS
                lower.startsWith("what is") || lower.startsWith("define ") || lower.contains("capital of") || lower.contains("meaning of") -> CacheDomain.STATIC_FACT
                else -> CacheDomain.GENERAL
            }
        }
    }
}
