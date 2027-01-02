package com.jarvis.assistant.core.governor.registry

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thread-safe zero-bloat SQLiteOpenHelper backing ApiProviderConfigEntity, ApiUsageLogEntity,
 * and CachedResponseEntity with reactive StateFlows for live Settings/Telemetry HUD updates.
 */
class GovernorDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val lock = Any()

    private val _providersFlow = MutableStateFlow<List<ApiProviderConfig>>(emptyList())
    val providersFlow: StateFlow<List<ApiProviderConfig>> = _providersFlow.asStateFlow()

    private val _usageStatsFlow = MutableStateFlow<Map<String, ProviderUsageStats>>(emptyMap())
    val usageStatsFlow: StateFlow<Map<String, ProviderUsageStats>> = _usageStatsFlow.asStateFlow()

    private val _efficiencyFlow = MutableStateFlow(GovernorEfficiencySnapshot())
    val efficiencyFlow: StateFlow<GovernorEfficiencySnapshot> = _efficiencyFlow.asStateFlow()

    init {
        refreshAll()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS api_providers (
                id TEXT PRIMARY KEY,
                display_name TEXT NOT NULL,
                adapter_type TEXT NOT NULL,
                base_url TEXT NOT NULL,
                model_name TEXT NOT NULL,
                api_key_alias TEXT NOT NULL,
                capabilities TEXT NOT NULL,
                cost_tier TEXT NOT NULL,
                priority INTEGER NOT NULL,
                daily_soft_limit INTEGER NOT NULL,
                max_output_tokens INTEGER NOT NULL,
                is_enabled INTEGER NOT NULL,
                is_built_in INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS api_usage_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp_ms INTEGER NOT NULL,
                day_key TEXT NOT NULL,
                provider_id TEXT NOT NULL,
                tier TEXT NOT NULL,
                latency_ms INTEGER NOT NULL,
                estimated_tokens INTEGER NOT NULL,
                success INTEGER NOT NULL,
                error_code TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS provider_cooldowns (
                provider_id TEXT PRIMARY KEY,
                cooldown_until_ms INTEGER NOT NULL,
                last_error TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cached_responses (
                cache_key TEXT PRIMARY KEY,
                domain TEXT NOT NULL,
                response_text TEXT NOT NULL,
                provider_id TEXT NOT NULL,
                created_at_ms INTEGER NOT NULL,
                expires_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_api_logs_day ON api_usage_logs(day_key, provider_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_cache_exp ON cached_responses(expires_at_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_api_logs_day ON api_usage_logs(day_key, provider_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_cache_exp ON cached_responses(expires_at_ms)")
    }

    fun refreshAll() = synchronized(lock) {
        _providersFlow.value = loadProvidersLocked()
        val today = currentDayKey()
        _usageStatsFlow.value = loadUsageStatsLocked(today)
        _efficiencyFlow.value = loadEfficiencyLocked(today)
    }

    // --- Providers ---
    fun upsertProvider(config: ApiProviderConfig) = synchronized(lock) {
        val cv = ContentValues().apply {
            put("id", config.id)
            put("display_name", config.displayName)
            put("adapter_type", config.adapterType.name)
            put("base_url", config.baseUrl)
            put("model_name", config.modelName)
            put("api_key_alias", config.apiKeyAlias)
            put("capabilities", config.capabilities.joinToString(",") { it.name })
            put("cost_tier", config.costTier.name)
            put("priority", config.priority)
            put("daily_soft_limit", config.dailySoftLimitRequests)
            put("max_output_tokens", config.maxOutputTokens)
            put("is_enabled", if (config.isEnabled) 1 else 0)
            put("is_built_in", if (config.isBuiltIn) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("api_providers", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        _providersFlow.value = loadProvidersLocked()
    }

    fun setProviderEnabled(id: String, enabled: Boolean) = synchronized(lock) {
        val cv = ContentValues().apply { put("is_enabled", if (enabled) 1 else 0) }
        writableDatabase.update("api_providers", cv, "id = ?", arrayOf(id))
        _providersFlow.value = loadProvidersLocked()
    }

    fun deleteProvider(id: String) = synchronized(lock) {
        writableDatabase.delete("api_providers", "id = ?", arrayOf(id))
        writableDatabase.delete("provider_cooldowns", "provider_id = ?", arrayOf(id))
        _providersFlow.value = loadProvidersLocked()
    }

    fun getProviders(): List<ApiProviderConfig> = _providersFlow.value

    // --- Usage Logs & Cooldowns ---
    fun logUsage(entry: ApiUsageLogEntity) = synchronized(lock) {
        val cv = ContentValues().apply {
            put("timestamp_ms", entry.timestampMs)
            put("day_key", entry.dayKey)
            put("provider_id", entry.providerId)
            put("tier", entry.tier)
            put("latency_ms", entry.latencyMs)
            put("estimated_tokens", entry.estimatedTokens)
            put("success", if (entry.success) 1 else 0)
            put("error_code", entry.errorCode)
        }
        writableDatabase.insert("api_usage_logs", null, cv)
        val today = currentDayKey()
        _usageStatsFlow.value = loadUsageStatsLocked(today)
        _efficiencyFlow.value = loadEfficiencyLocked(today)
    }

    fun setCooldown(providerId: String, cooldownUntilMs: Long, error: String) = synchronized(lock) {
        val cv = ContentValues().apply {
            put("provider_id", providerId)
            put("cooldown_until_ms", cooldownUntilMs)
            put("last_error", error.take(120))
        }
        writableDatabase.insertWithOnConflict("provider_cooldowns", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        _usageStatsFlow.value = loadUsageStatsLocked(currentDayKey())
    }

    fun clearCooldown(providerId: String) = synchronized(lock) {
        writableDatabase.delete("provider_cooldowns", "provider_id = ?", arrayOf(providerId))
        _usageStatsFlow.value = loadUsageStatsLocked(currentDayKey())
    }

    fun getUsageStatsMap(): Map<String, ProviderUsageStats> = _usageStatsFlow.value

    // --- Response Cache ---
    fun getCachedResponse(cacheKey: String, nowMs: Long = System.currentTimeMillis()): CachedResponseEntity? =
        synchronized(lock) {
            readableDatabase.rawQuery(
                "SELECT cache_key, domain, response_text, provider_id, created_at_ms, expires_at_ms FROM cached_responses WHERE cache_key = ? LIMIT 1",
                arrayOf(cacheKey)
            ).use { c ->
                if (!c.moveToFirst()) return null
                val expires = c.getLong(5)
                if (expires <= nowMs) {
                    writableDatabase.delete("cached_responses", "cache_key = ?", arrayOf(cacheKey))
                    return null
                }
                CachedResponseEntity(
                    cacheKey = c.getString(0),
                    domain = c.getString(1),
                    responseText = c.getString(2),
                    providerId = c.getString(3),
                    createdAtMs = c.getLong(4),
                    expiresAtMs = expires
                )
            }
        }

    fun putCachedResponse(entry: CachedResponseEntity) = synchronized(lock) {
        val cv = ContentValues().apply {
            put("cache_key", entry.cacheKey)
            put("domain", entry.domain)
            put("response_text", entry.responseText)
            put("provider_id", entry.providerId)
            put("created_at_ms", entry.createdAtMs)
            put("expires_at_ms", entry.expiresAtMs)
        }
        writableDatabase.insertWithOnConflict("cached_responses", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        // Opportunistic prune of stale rows
        writableDatabase.delete("cached_responses", "expires_at_ms <= ?", arrayOf(System.currentTimeMillis().toString()))
    }

    fun clearExpiredCache() = synchronized(lock) {
        writableDatabase.delete("cached_responses", "expires_at_ms <= ?", arrayOf(System.currentTimeMillis().toString()))
    }

    private fun loadProvidersLocked(): List<ApiProviderConfig> {
        val out = mutableListOf<ApiProviderConfig>()
        readableDatabase.rawQuery(
            "SELECT id, display_name, adapter_type, base_url, model_name, api_key_alias, capabilities, cost_tier, priority, daily_soft_limit, max_output_tokens, is_enabled, is_built_in FROM api_providers ORDER BY priority ASC, display_name ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val caps = c.getString(6).split(",").mapNotNull { name ->
                    runCatching { ProviderCapability.valueOf(name.trim()) }.getOrNull()
                }.toSet()
                val adapter = runCatching { AdapterType.valueOf(c.getString(2)) }.getOrDefault(AdapterType.OPENAI_COMPATIBLE)
                val tier = runCatching { CostTier.valueOf(c.getString(7)) }.getOrDefault(CostTier.FREE_CLOUD)
                out += ApiProviderConfig(
                    id = c.getString(0),
                    displayName = c.getString(1),
                    adapterType = adapter,
                    baseUrl = c.getString(3),
                    modelName = c.getString(4),
                    apiKeyAlias = c.getString(5),
                    capabilities = caps,
                    costTier = tier,
                    priority = c.getInt(8),
                    dailySoftLimitRequests = c.getInt(9),
                    maxOutputTokens = c.getInt(10),
                    isEnabled = c.getInt(11) == 1,
                    isBuiltIn = c.getInt(12) == 1
                )
            }
        }
        return out
    }

    private fun loadUsageStatsLocked(dayKey: String): Map<String, ProviderUsageStats> {
        val map = mutableMapOf<String, ProviderUsageStats>()
        readableDatabase.rawQuery(
            "SELECT provider_id, COUNT(*), SUM(estimated_tokens), AVG(latency_ms) FROM api_usage_logs WHERE day_key = ? AND tier = 'TIER2_CLOUD' GROUP BY provider_id",
            arrayOf(dayKey)
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                map[id] = ProviderUsageStats(
                    providerId = id,
                    dayKey = dayKey,
                    todayRequests = c.getInt(1),
                    todayTokens = c.getLong(2),
                    avgLatencyMs = c.getLong(3)
                )
            }
        }
        readableDatabase.rawQuery(
            "SELECT provider_id, cooldown_until_ms, last_error FROM provider_cooldowns",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val cur = map[id] ?: ProviderUsageStats(providerId = id, dayKey = dayKey)
                map[id] = cur.copy(cooldownUntilMs = c.getLong(1), lastError = c.getString(2))
            }
        }
        return map
    }

    private fun loadEfficiencyLocked(dayKey: String): GovernorEfficiencySnapshot {
        var local = 0
        var cache = 0
        var cloud = 0
        readableDatabase.rawQuery(
            "SELECT tier, COUNT(*) FROM api_usage_logs WHERE day_key = ? GROUP BY tier",
            arrayOf(dayKey)
        ).use { c ->
            while (c.moveToNext()) {
                when (c.getString(0)) {
                    "TIER0_LOCAL" -> local = c.getInt(1)
                    "TIER1_CACHE" -> cache = c.getInt(1)
                    "TIER2_CLOUD" -> cloud = c.getInt(1)
                }
            }
        }
        val total = local + cache + cloud
        val saved = local + cache
        val pct = if (total == 0) 0 else ((saved * 100f) / total.toFloat()).toInt().coerceIn(0, 100)
        return GovernorEfficiencySnapshot(
            totalTodayCalls = total,
            localTier0Calls = local,
            cacheTier1Calls = cache,
            cloudTier2Calls = cloud,
            zeroApiPct = pct,
            callsSavedToday = saved
        )
    }

    companion object {
        private const val DB_NAME = "friday_api_governor.db"
        private const val DB_VERSION = 2

        @Volatile
        private var instance: GovernorDatabase? = null

        fun getInstance(context: Context): GovernorDatabase = instance ?: synchronized(this) {
            instance ?: GovernorDatabase(context).also { instance = it }
        }

        fun currentDayKey(nowMs: Long = System.currentTimeMillis()): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
    }
}
