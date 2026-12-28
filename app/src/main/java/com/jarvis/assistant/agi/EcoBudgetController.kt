package com.jarvis.assistant.agi

import android.content.Context
import com.google.gson.JsonObject
import com.jarvis.assistant.core.governor.registry.ProviderRegistry

/**
 * #8 Eco Mode Auto-Throttle & Weekly Friday Report Card (0 API tokens).
 * Tracks daily token-budget pressure, auto-recommends Eco Mode above 75% usage,
 * and compiles a crisp weekly automation & API-savings report.
 */
object EcoBudgetController {

    private const val PREFS_NAME = "friday_eco_budget"
    private const val KEY_ECO_MANUAL = "eco_manual"
    const val AUTO_ECO_THRESHOLD_PCT = 75

    data class EfficiencyReport(
        val totalCalls: Int,
        val zeroApiOrCachedCalls: Int,
        val cloudCalls: Int,
        val savedPercent: Int,
        val estimatedTokensUsed: Int,
        val ecoActive: Boolean,
        val ragChunks: Int,
        val habitSuggestions: Int,
        val headline: String
    )

    fun isManualEcoEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ECO_MANUAL, false)

    fun setManualEcoEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ECO_MANUAL, enabled).apply()
    }

    /** Pure-Kotlin auto-throttle check safe for JVM unit tests. */
    fun shouldEnableEco(usedRatioPct: Int, manualEco: Boolean): Boolean =
        manualEco || usedRatioPct >= AUTO_ECO_THRESHOLD_PCT

    fun computeSavedPercent(totalCalls: Int, savedCalls: Int): Int =
        if (totalCalls <= 0) 0 else ((savedCalls * 100f) / totalCalls).toInt().coerceIn(0, 100)

    fun buildWeeklyReport(context: Context): EfficiencyReport {
        val registry = runCatching { ProviderRegistry.getInstance(context) }.getOrNull()
        val eff = runCatching { registry?.efficiency?.value }.getOrNull()
        val providers = runCatching { registry?.providers?.value.orEmpty() }.getOrDefault(emptyList())
        val stats = runCatching { registry?.usageStats?.value.orEmpty() }.getOrDefault(emptyMap())

        val total = eff?.totalTodayCalls ?: 0
        val saved = eff?.callsSavedToday ?: ((eff?.localTier0Calls ?: 0) + (eff?.cacheTier1Calls ?: 0))
        val cloud = eff?.cloudTier2Calls ?: (total - saved).coerceAtLeast(0)
        val pct = eff?.zeroApiPct ?: computeSavedPercent(total, saved)
        val estTokens = stats.values.sumOf { it.todayTokens }.toInt()
        val manualEco = isManualEcoEnabled(context)
        val maxRatioPct = providers.maxOfOrNull { p ->
            val used = stats[p.id]?.todayRequests ?: 0
            if (p.dailySoftLimitRequests > 0) (used * 100) / p.dailySoftLimitRequests else 0
        } ?: 0
        val eco = shouldEnableEco(maxRatioPct, manualEco)
        val ragChunks = runCatching { PersonalRagEngine.getInstance(context).getChunkCount() }.getOrDefault(0)
        val habits = runCatching { HabitPatternLearner.getInstance(context).getSuggestions().size }.getOrDefault(0)

        val headline = if (total == 0) {
            "Eco Mode ${if (eco) "ON" else "AUTO"} · RAG $ragChunks chunks · $habits habit suggestion(s)."
        } else {
            "$pct% calls ZERO-API/cached ($saved/$total). Eco Mode ${if (eco) "ACTIVE" else "READY"}."
        }
        return EfficiencyReport(total, saved, cloud, pct, estTokens, eco, ragChunks, habits, headline)
    }

    fun reportJson(context: Context): JsonObject {
        val r = buildWeeklyReport(context)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("total_calls", r.totalCalls)
            addProperty("zero_api_or_cached_calls", r.zeroApiOrCachedCalls)
            addProperty("cloud_calls", r.cloudCalls)
            addProperty("saved_percent", r.savedPercent)
            addProperty("eco_mode_active", r.ecoActive)
            addProperty("rag_chunks", r.ragChunks)
            addProperty("habit_suggestions", r.habitSuggestions)
            addProperty("message", r.headline)
        }
    }
}
