package com.jarvis.assistant.core.governor.engine

import com.jarvis.assistant.core.governor.registry.ApiProviderConfig
import com.jarvis.assistant.core.governor.registry.ProviderCapability
import com.jarvis.assistant.core.governor.registry.ProviderUsageStats

/**
 * Pure-Kotlin dynamic provider filter & ranker (zero hardcoded provider names).
 * Ranking priority:
 * 1. Lowest CostTier weight (LOCAL_FREE -> FREE_CLOUD -> LOW_COST -> PREMIUM)
 * 2. Highest remaining daily quota ratio (balances load across multiple APIs)
 * 3. Lower priority number & lower average latency
 */
object DynamicProviderSelector {

    data class RankedCandidate(
        val config: ApiProviderConfig,
        val stats: ProviderUsageStats,
        val highQuotaGuardActive: Boolean, // >= 80% quota -> double cache TTL + concise tokens
        val effectiveMaxOutputTokens: Int
    )

    fun selectCandidates(
        providers: List<ApiProviderConfig>,
        usageById: Map<String, ProviderUsageStats>,
        requiredCapability: ProviderCapability,
        requestedMaxTokens: Int,
        nowMs: Long = System.currentTimeMillis(),
        hasKey: (ApiProviderConfig) -> Boolean = { true }
    ): List<RankedCandidate> {
        return providers.mapNotNull { cfg ->
            if (!cfg.isEnabled) return@mapNotNull null
            if (requiredCapability !in cfg.capabilities) return@mapNotNull null
            if (!hasKey(cfg)) return@mapNotNull null

            val stats = usageById[cfg.id] ?: ProviderUsageStats(cfg.id, "")
            if (stats.cooldownUntilMs > nowMs) return@mapNotNull null
            if (stats.todayRequests >= cfg.dailySoftLimitRequests) return@mapNotNull null

            val ratio = stats.quotaRatio(cfg.dailySoftLimitRequests)
            val highQuota = ratio >= 0.80f
            val baseMax = minOf(requestedMaxTokens.coerceAtLeast(64), cfg.maxOutputTokens.coerceAtLeast(64))
            val effectiveMax = if (highQuota) (baseMax * 0.6f).toInt().coerceAtLeast(120) else baseMax

            RankedCandidate(
                config = cfg,
                stats = stats,
                highQuotaGuardActive = highQuota,
                effectiveMaxOutputTokens = effectiveMax
            )
        }.sortedWith(
            compareBy<RankedCandidate> { it.config.costTier.weight }
                .thenByDescending { it.stats.remainingRatio(it.config.dailySoftLimitRequests) }
                .thenBy { it.config.priority }
                .thenBy { if (it.stats.avgLatencyMs > 0L) it.stats.avgLatencyMs else Long.MAX_VALUE }
        )
    }
}
