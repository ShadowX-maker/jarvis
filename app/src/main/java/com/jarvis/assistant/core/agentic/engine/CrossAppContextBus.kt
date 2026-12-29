package com.jarvis.assistant.core.agentic.engine

import com.jarvis.assistant.security.sovereign.SwarmTrustGate
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe structured context bus that pipes outputs and zero-trust taint labels
 * between chained agentic sub-tasks.
 * Example: Step 1 (gmail_read / find_local_file) -> puts "step1.output" with origin="gmail_read" (UNTRUSTED_EXTERNAL)
 *          Step 2 (send_whatsapp_message) -> SwarmTrustGate requires explicit confirmation before firing.
 */
class CrossAppContextBus {

    private val values = ConcurrentHashMap<String, String>()
    private val taints = ConcurrentHashMap<String, SwarmTrustGate.TaintLevel>()
    @Volatile
    var activeTaskState: com.jarvis.assistant.core.agentic.CrossAppTaskState? = null

    fun put(key: String, value: String, origin: String = "local") {
        if (key.isNotBlank() && value.isNotBlank()) {
            val k = key.trim()
            val v = value.trim()
            val taint = SwarmTrustGate.classifyOrigin(origin)
            values[k] = v
            taints[k] = taint
            values["last_output"] = v
            taints["last_output"] = taint
        }
    }

    fun get(key: String): String? = values[key.trim()]

    fun getTaint(key: String): SwarmTrustGate.TaintLevel =
        taints[key.trim()] ?: SwarmTrustGate.TaintLevel.TRUSTED_LOCAL

    fun taintForArgs(args: Map<String, String>): SwarmTrustGate.TaintLevel {
        var maxTaint = SwarmTrustGate.TaintLevel.TRUSTED_USER
        for (raw in args.values) {
            if (!raw.contains("{{")) continue
            TEMPLATE_REGEX.findAll(raw).forEach { match ->
                val refKey = match.groupValues[1].trim()
                val t = getTaint(refKey)
                if (t.severityRank > maxTaint.severityRank) {
                    maxTaint = t
                }
            }
        }
        return if (maxTaint == SwarmTrustGate.TaintLevel.TRUSTED_USER && !args.values.any { it.contains("{{") }) {
            SwarmTrustGate.TaintLevel.TRUSTED_LOCAL
        } else {
            maxTaint
        }
    }

    fun highestTaint(): SwarmTrustGate.TaintLevel =
        taints.values.maxByOrNull { it.severityRank } ?: SwarmTrustGate.TaintLevel.TRUSTED_LOCAL

    fun snapshot(): Map<String, String> = values.toMap()

    fun clear() {
        values.clear()
        taints.clear()
    }

    /**
     * Replaces {{key}} tokens inside tool arguments with structured values produced by prior steps.
     */
    fun resolveTemplate(raw: String): String {
        if (!raw.contains("{{")) return raw
        return TEMPLATE_REGEX.replace(raw) { match ->
            val key = match.groupValues[1].trim()
            values[key] ?: match.value
        }
    }

    fun resolveArgs(args: Map<String, String>): Map<String, String> =
        args.mapValues { (_, v) -> resolveTemplate(v) }

    companion object {
        private val TEMPLATE_REGEX = Regex("""\{\{\s*([a-zA-Z0-9_.\-]+)\s*\}\}""")
    }
}
