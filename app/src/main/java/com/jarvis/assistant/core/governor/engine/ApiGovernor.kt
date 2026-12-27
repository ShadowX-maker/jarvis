package com.jarvis.assistant.core.governor.engine

import android.content.Context
import com.jarvis.assistant.core.governor.adapters.AdapterFactory
import com.jarvis.assistant.core.governor.adapters.ProviderHttpException
import com.jarvis.assistant.core.governor.registry.CacheDomain
import com.jarvis.assistant.core.governor.registry.GovernedRequest
import com.jarvis.assistant.core.governor.registry.GovernedResponse
import com.jarvis.assistant.core.governor.registry.ProviderRegistry
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * 4-Tier Plug-and-Play Smart API Cost & Token Governor:
 * - Tier-0: LocalIntentRouter (0 tokens, pure Kotlin on-device)
 * - Tier-1: SmartResponseCache (0 tokens, normalized SQLite TTL cache)
 * - Tier-2: DynamicProviderSelector (cost tier -> quota ratio -> priority/latency + auto failover w/ 60s cooldown)
 * - Tier-3: ToolSchemaPruner (3-6 relevant tools) + ContextSlidingWindow (last 4-6 turns) + 80% quota guard
 */
class ApiGovernor(context: Context) {

    private val appContext = context.applicationContext
    val registry = ProviderRegistry.getInstance(appContext)
    val cache = SmartResponseCache(appContext)
    private val localRouter = LocalIntentRouter(appContext)

    suspend fun execute(request: GovernedRequest): Result<GovernedResponse> {
        val domain = request.cacheDomain ?: SmartResponseCache.inferDomain(request.prompt)

        // TIER-0: Pure Kotlin local execution (0 tokens)
        if (request.allowLocalTier0) {
            val localHit = localRouter.tryHandle(request.prompt)
            if (localHit != null) {
                registry.recordCall(
                    providerId = localHit.providerId,
                    tier = "TIER0_LOCAL",
                    latencyMs = localHit.latencyMs,
                    estimatedTokens = 0,
                    success = true
                )
                return Result.success(localHit)
            }
        }

        // TIER-1: Normalized SQLite TTL cache (0 tokens)
        if (request.allowCacheTier1 && request.prompt.isNotBlank()) {
            val cached = cache.get(request.prompt, domain)
            if (cached != null) {
                registry.recordCall(
                    providerId = cached.providerId,
                    tier = "TIER1_CACHE",
                    latencyMs = 1L,
                    estimatedTokens = 0,
                    success = true
                )
                return Result.success(
                    GovernedResponse(
                        text = cached.responseText,
                        providerId = cached.providerId,
                        providerName = "Cache (${cached.providerId})",
                        tierUsed = "TIER1_CACHE",
                        latencyMs = 1L,
                        estimatedTokens = 0,
                        cacheHit = true
                    )
                )
            }
        }

        // TIER-3: Prune tool schemas (3-6) and slice conversation buffer (last 4-6 turns)
        val prunedTools = ToolSchemaPruner.prune(request.prompt, request.availableTools)
        val window = ContextSlidingWindow.slice(request.conversationTurns)
        val enrichedSystem = buildString {
            if (request.systemPrompt.isNotBlank()) appendLine(request.systemPrompt.trim())
            if (prunedTools.isNotEmpty()) {
                append("Active tools (${prunedTools.size}): ").append(prunedTools.joinToString(", "))
            }
            if (window.olderContextAvailable) {
                append("\nNote: ${window.droppedTurnCount} older turn(s) omitted; call search_memory if needed.")
            }
        }.trim()

        val optimizedRequest = request.copy(
            systemPrompt = enrichedSystem,
            conversationTurns = window.activeTurns
        )

        // TIER-2: Dynamic provider ranking & automatic failover
        val candidates = DynamicProviderSelector.selectCandidates(
            providers = registry.providers.value,
            usageById = registry.usageStats.value,
            requiredCapability = request.requiredCapability,
            requestedMaxTokens = request.maxOutputTokens,
            hasKey = { cfg -> registry.keyVault.hasApiKey(cfg.apiKeyAlias) }
        )

        if (candidates.isEmpty()) {
            return Result.failure(
                IllegalStateException("No enabled API provider available for ${request.requiredCapability.name}. Check Settings -> API Keys.")
            )
        }

        var lastError: Throwable? = null
        for (candidate in candidates) {
            val cfg = candidate.config
            val apiKey = registry.keyVault.getApiKey(cfg.apiKeyAlias).orEmpty()
            val adapter = AdapterFactory.get(cfg.adapterType)
            val t0 = System.currentTimeMillis()
            val finalReq = if (candidate.highQuotaGuardActive) {
                optimizedRequest.copy(systemPrompt = "${optimizedRequest.systemPrompt}\nBe ultra-concise (quota >80%).".trim())
            } else optimizedRequest

            val outcome = try {
                withTimeout(request.timeoutMs.coerceIn(2_500L, 30_000L)) {
                    adapter.execute(finalReq, cfg, apiKey, candidate.effectiveMaxOutputTokens)
                }
            } catch (te: TimeoutCancellationException) {
                Result.failure(te)
            }

            if (outcome.isSuccess) {
                val raw = outcome.getOrThrow()
                val finalResp = raw.copy(
                    prunedToolCount = prunedTools.size,
                    windowTurnCount = window.activeTurns.size
                )
                registry.recordCall(
                    providerId = cfg.id,
                    tier = "TIER2_CLOUD",
                    latencyMs = finalResp.latencyMs,
                    estimatedTokens = finalResp.estimatedTokens,
                    success = true
                )
                if (request.allowCacheTier1 && domain != CacheDomain.GENERAL) {
                    cache.put(
                        prompt = request.prompt,
                        domain = domain,
                        responseText = finalResp.text,
                        providerId = cfg.id,
                        doubleTtlForHighQuota = candidate.highQuotaGuardActive
                    )
                }
                return Result.success(finalResp)
            } else {
                val err = outcome.exceptionOrNull()
                lastError = err
                val elapsed = System.currentTimeMillis() - t0
                val errCode = when (err) {
                    is ProviderHttpException -> "http_${err.statusCode}"
                    is TimeoutCancellationException -> "timeout"
                    else -> "provider_error"
                }
                registry.recordCall(
                    providerId = cfg.id,
                    tier = "FAILOVER",
                    latencyMs = elapsed,
                    estimatedTokens = 0,
                    success = false,
                    errorCode = errCode
                )
                val shouldCooldown = err is TimeoutCancellationException ||
                    (err is ProviderHttpException && err.retryable)
                if (shouldCooldown) {
                    registry.putOnCooldown(cfg.id, durationMs = 60_000L, reason = errCode)
                }
            }
        }

        return Result.failure(lastError ?: IllegalStateException("All eligible API providers failed."))
    }

    companion object {
        @Volatile
        private var instance: ApiGovernor? = null

        fun getInstance(context: Context): ApiGovernor = instance ?: synchronized(this) {
            instance ?: ApiGovernor(context).also { instance = it }
        }
    }
}
