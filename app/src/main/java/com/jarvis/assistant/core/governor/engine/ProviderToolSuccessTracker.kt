package com.jarvis.assistant.core.governor.engine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Dynamic per-provider tool-call success & latency scorer for `ApiGovernor`.
 * Automatically penalizes providers with elevated schema errors or timeouts.
 */
object ProviderToolSuccessTracker {

    private data class Stats(
        val successCount: Int = 0,
        val failureCount: Int = 0,
        val avgLatencyMs: Double = 0.0
    ) {
        val total: Int get() = successCount + failureCount
        val successRate: Double
            get() = if (total == 0) 1.0 else successCount.toDouble() / total.toDouble()
    }

    private val table = ConcurrentHashMap<String, Stats>()

    fun record(providerId: String, success: Boolean, latencyMs: Long) {
        val safeLatency = latencyMs.coerceAtLeast(0L).toDouble()
        table.compute(providerId) { _, prev ->
            val p = prev ?: Stats()
            val newAvg = if (p.total == 0) safeLatency else (p.avgLatencyMs * 0.75) + (safeLatency * 0.25)
            Stats(
                successCount = p.successCount + if (success) 1 else 0,
                failureCount = p.failureCount + if (!success) 1 else 0,
                avgLatencyMs = newAvg
            )
        }
    }

    /**
     * Composite routing score in `0.0..1.0` (higher is better).
     */
    fun scoreProvider(providerId: String): Double {
        val s = table[providerId] ?: return 0.90
        val reliability = s.successRate
        val speedFactor = (1.0 - (s.avgLatencyMs / 8_000.0).coerceIn(0.0, 0.5))
        return (reliability * 0.8 + speedFactor * 0.2).coerceIn(0.0, 1.0)
    }

    fun pickBest(providerIds: List<String>): String? =
        providerIds.maxByOrNull { scoreProvider(it) }

    fun snapshotJson(): JsonObject = JsonObject().apply {
        val arr = JsonArray()
        table.entries.sortedByDescending { scoreProvider(it.key) }.forEach { (id, s) ->
            arr.add(JsonObject().apply {
                addProperty("provider", id)
                addProperty("success_rate", s.successRate)
                addProperty("avg_latency_ms", s.avgLatencyMs.toLong())
                addProperty("score", scoreProvider(id))
            })
        }
        add("providers", arr)
    }

    fun clearForTest() {
        table.clear()
    }
}
