package com.jarvis.assistant.core.governor.registry

/**
 * Provider-agnostic data models for F.R.I.D.A.Y.'s Plug-and-Play Smart API Cost & Token Governor.
 * Zero provider names are hardcoded in routing logic — everything is driven by capabilities,
 * cost tiers, quotas, cooldowns, and adapter types.
 */
enum class ProviderCapability {
    FAST_JSON,
    GENERAL_CHAT,
    DEEP_REASONING,
    VISION,
    LIVE_AUDIO,
    WEB_SEARCH,
    TOOL_CALLING
}

enum class CostTier(val weight: Int, val label: String) {
    LOCAL_FREE(0, "LOCAL"),
    FREE_CLOUD(1, "FREE"),
    LOW_COST(2, "LOW"),
    PREMIUM(3, "PREMIUM")
}

enum class AdapterType(val label: String) {
    GEMINI_NATIVE("Gemini Native"),
    OPENAI_COMPATIBLE("OpenAI Compatible"),
    TAVILY_SEARCH("Tavily Search"),
    CUSTOM_REST("Custom REST")
}

enum class ProviderHealthStatus(val label: String) {
    ACTIVE("ACTIVE"),
    WARN_80("80% WARN"),
    COOLDOWN("COOLDOWN"),
    EXHAUSTED("LIMIT HIT"),
    DISABLED("OFF")
}

enum class CacheDomain(val defaultTtlMs: Long) {
    STOCKS(5 * 60_000L),      // 5 min
    WEATHER(20 * 60_000L),    // 20 min
    NEWS(30 * 60_000L),       // 30 min
    STATIC_FACT(24 * 3_600_000L), // 24 h
    GENERAL(10 * 60_000L)     // 10 min
}

data class ApiProviderConfig(
    val id: String,
    val displayName: String,
    val adapterType: AdapterType,
    val baseUrl: String,
    val modelName: String,
    val apiKeyAlias: String,
    val capabilities: Set<ProviderCapability>,
    val costTier: CostTier,
    val priority: Int = 50,
    val dailySoftLimitRequests: Int = 100,
    val maxOutputTokens: Int = 700,
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = false
)

data class ProviderUsageStats(
    val providerId: String,
    val dayKey: String,
    val todayRequests: Int = 0,
    val todayTokens: Long = 0L,
    val avgLatencyMs: Long = 0L,
    val cooldownUntilMs: Long = 0L,
    val lastError: String = ""
) {
    fun quotaRatio(softLimit: Int): Float =
        if (softLimit <= 0) 1f else (todayRequests.toFloat() / softLimit.toFloat()).coerceAtLeast(0f)

    fun remainingRatio(softLimit: Int): Float =
        if (softLimit <= 0) 0f else (1f - quotaRatio(softLimit)).coerceIn(0f, 1f)

    fun healthStatus(config: ApiProviderConfig, nowMs: Long): ProviderHealthStatus = when {
        !config.isEnabled -> ProviderHealthStatus.DISABLED
        cooldownUntilMs > nowMs -> ProviderHealthStatus.COOLDOWN
        todayRequests >= config.dailySoftLimitRequests -> ProviderHealthStatus.EXHAUSTED
        quotaRatio(config.dailySoftLimitRequests) >= 0.80f -> ProviderHealthStatus.WARN_80
        else -> ProviderHealthStatus.ACTIVE
    }
}

data class ApiUsageLogEntity(
    val id: Long = 0L,
    val timestampMs: Long,
    val dayKey: String,
    val providerId: String,
    val tier: String, // TIER0_LOCAL | TIER1_CACHE | TIER2_CLOUD | FAILOVER
    val latencyMs: Long,
    val estimatedTokens: Int,
    val success: Boolean,
    val errorCode: String = ""
)

data class CachedResponseEntity(
    val cacheKey: String,
    val domain: String,
    val responseText: String,
    val providerId: String,
    val createdAtMs: Long,
    val expiresAtMs: Long
)

data class GovernedRequest(
    val prompt: String,
    val systemPrompt: String = "",
    val requiredCapability: ProviderCapability = ProviderCapability.GENERAL_CHAT,
    val cacheDomain: CacheDomain? = null,
    val conversationTurns: List<String> = emptyList(),
    val availableTools: List<String> = emptyList(),
    val maxOutputTokens: Int = 700,
    val temperature: Float = 0.25f,
    val timeoutMs: Long = 8_000L,
    val allowLocalTier0: Boolean = true,
    val allowCacheTier1: Boolean = true
)

data class GovernedResponse(
    val text: String,
    val providerId: String,
    val providerName: String,
    val tierUsed: String, // TIER0_LOCAL | TIER1_CACHE | TIER2_CLOUD
    val latencyMs: Long,
    val estimatedTokens: Int = 0,
    val cacheHit: Boolean = false,
    val prunedToolCount: Int = 0,
    val windowTurnCount: Int = 0
)

data class GovernorEfficiencySnapshot(
    val totalTodayCalls: Int = 0,
    val localTier0Calls: Int = 0,
    val cacheTier1Calls: Int = 0,
    val cloudTier2Calls: Int = 0,
    val zeroApiPct: Int = 0,
    val callsSavedToday: Int = 0
)
