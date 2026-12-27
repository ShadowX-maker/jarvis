package com.jarvis.assistant.core.agentic.engine

import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe structured context bus that pipes outputs between chained agentic sub-tasks.
 * Example: Step 1 (gmail_read / find_local_file) -> puts "step1.output", "last_file"
 *          Step 2 (create_document / send_whatsapp_message) -> resolves "{{step1.output}}".
 */
class CrossAppContextBus {

    private val values = ConcurrentHashMap<String, String>()

    fun put(key: String, value: String) {
        if (key.isNotBlank() && value.isNotBlank()) {
            values[key.trim()] = value.trim()
            values["last_output"] = value.trim()
        }
    }

    fun get(key: String): String? = values[key.trim()]

    fun snapshot(): Map<String, String> = values.toMap()

    fun clear() = values.clear()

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
