package com.jarvis.assistant.core.governor.registry

import android.content.Context
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Dynamic, plug-and-play registry of LLM & Search providers backed by GovernorDatabase
 * and GovernorKeyVault. Pre-seeds Gemini, Groq, and Tavily defaults on first run and
 * supports adding any future provider (NVIDIA NIM, DeepSeek, OpenRouter, Together, etc.)
 * purely through configuration with zero router code changes.
 */
class ProviderRegistry(context: Context) {

    private val db = GovernorDatabase.getInstance(context)
    val keyVault = GovernorKeyVault(context)

    val providers: StateFlow<List<ApiProviderConfig>> = db.providersFlow
    val usageStats: StateFlow<Map<String, ProviderUsageStats>> = db.usageStatsFlow
    val efficiency: StateFlow<GovernorEfficiencySnapshot> = db.efficiencyFlow

    init {
        seedDefaultsIfEmpty()
    }

    private fun seedDefaultsIfEmpty() {
        if (db.getProviders().isNotEmpty()) return
        db.upsertProvider(
            ApiProviderConfig(
                id = "groq",
                displayName = "Groq (Llama 3.1)",
                adapterType = AdapterType.OPENAI_COMPATIBLE,
                baseUrl = "https://api.groq.com/openai",
                modelName = "llama-3.1-8b-instant",
                apiKeyAlias = "groq_default",
                capabilities = setOf(
                    ProviderCapability.FAST_JSON,
                    ProviderCapability.GENERAL_CHAT,
                    ProviderCapability.TOOL_CALLING
                ),
                costTier = CostTier.FREE_CLOUD,
                priority = 10,
                dailySoftLimitRequests = 500,
                maxOutputTokens = 700,
                isEnabled = true,
                isBuiltIn = true
            )
        )
        db.upsertProvider(
            ApiProviderConfig(
                id = "gemini",
                displayName = "Google Gemini",
                adapterType = AdapterType.GEMINI_NATIVE,
                baseUrl = "https://generativelanguage.googleapis.com",
                modelName = "gemini-2.0-flash",
                apiKeyAlias = "gemini_default",
                capabilities = setOf(
                    ProviderCapability.FAST_JSON,
                    ProviderCapability.GENERAL_CHAT,
                    ProviderCapability.DEEP_REASONING,
                    ProviderCapability.VISION,
                    ProviderCapability.LIVE_AUDIO,
                    ProviderCapability.TOOL_CALLING
                ),
                costTier = CostTier.FREE_CLOUD,
                priority = 20,
                dailySoftLimitRequests = 300,
                maxOutputTokens = 1000,
                isEnabled = true,
                isBuiltIn = true
            )
        )
        db.upsertProvider(
            ApiProviderConfig(
                id = "tavily",
                displayName = "Tavily Web Search",
                adapterType = AdapterType.TAVILY_SEARCH,
                baseUrl = "https://api.tavily.com",
                modelName = "basic",
                apiKeyAlias = "tavily_default",
                capabilities = setOf(ProviderCapability.WEB_SEARCH),
                costTier = CostTier.FREE_CLOUD,
                priority = 15,
                dailySoftLimitRequests = 100,
                maxOutputTokens = 500,
                isEnabled = true,
                isBuiltIn = true
            )
        )
    }

    fun addOrUpdateProvider(config: ApiProviderConfig, rawApiKey: String? = null) {
        val cleanId = config.id.trim().lowercase(Locale.US).replace(Regex("""[^a-z0-9_]+"""), "_")
            .ifBlank { "custom_${System.currentTimeMillis()}" }
        val alias = config.apiKeyAlias.ifBlank { "${cleanId}_key" }
        val normalized = config.copy(id = cleanId, apiKeyAlias = alias)
        if (!rawApiKey.isNullOrBlank()) {
            keyVault.setApiKey(alias, rawApiKey)
        }
        db.upsertProvider(normalized)
    }

    fun toggleProvider(id: String, enabled: Boolean) = db.setProviderEnabled(id, enabled)

    fun removeProvider(id: String) {
        val existing = db.getProviders().firstOrNull { it.id == id } ?: return
        if (!existing.isBuiltIn) {
            keyVault.deleteApiKey(existing.apiKeyAlias)
        }
        db.deleteProvider(id)
    }

    fun recordCall(
        providerId: String,
        tier: String,
        latencyMs: Long,
        estimatedTokens: Int,
        success: Boolean,
        errorCode: String = ""
    ) {
        db.logUsage(
            ApiUsageLogEntity(
                timestampMs = System.currentTimeMillis(),
                dayKey = GovernorDatabase.currentDayKey(),
                providerId = providerId,
                tier = tier,
                latencyMs = latencyMs,
                estimatedTokens = estimatedTokens,
                success = success,
                errorCode = errorCode
            )
        )
        if (success && tier == "TIER2_CLOUD") {
            db.clearCooldown(providerId)
        }
    }

    fun putOnCooldown(providerId: String, durationMs: Long = 60_000L, reason: String) {
        db.setCooldown(providerId, System.currentTimeMillis() + durationMs, reason)
    }

    companion object {
        @Volatile
        private var instance: ProviderRegistry? = null

        fun getInstance(context: Context): ProviderRegistry = instance ?: synchronized(this) {
            instance ?: ProviderRegistry(context).also { instance = it }
        }
    }
}
