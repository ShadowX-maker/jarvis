package com.jarvis.assistant.accessibility.perception

/**
 * Incremental screen diffing engine that caches the last compact snapshot + signature
 * and emits:
 * - `"SCREEN_UNCHANGED"` when nothing changed (saves tokens + triggers retry/loop breaker)
 * - Compact delta (`~MOD`, `+ADD`, `-REM`) on minor updates (<= 50% changed)
 * - Full compact screen on major navigation (> 50% changed or new package)
 */
object ScreenDiffEngine {

    data class CompactElement(
        val index: Int,
        val role: String,
        val label: String,
        val zone: String,
        val flags: String
    ) {
        fun format(): String = buildString {
            append('[').append(index).append("] ")
            append(role).append(" \"")
            append(label.replace("\"", "'").take(60))
            append("\" (").append(zone).append(')')
            if (flags.isNotBlank()) append(" {").append(flags).append('}')
        }

        fun key(): String = "$role|$label|$zone"
    }

    data class DiffOutput(
        val mode: String, // FULL | DELTA | UNCHANGED
        val text: String,
        val changeRatio: Float
    )

    @Volatile
    private var lastPackage: String = ""
    @Volatile
    private var lastSignature: String = ""
    @Volatile
    private var lastElements: List<CompactElement> = emptyList()

    fun reset() {
        lastPackage = ""
        lastSignature = ""
        lastElements = emptyList()
    }

    fun diffAndStore(
        packageName: String,
        signature: String,
        elements: List<CompactElement>
    ): DiffOutput {
        val out = computeDiff(lastPackage, lastSignature, lastElements, packageName, signature, elements)
        lastPackage = packageName
        lastSignature = signature
        lastElements = elements
        return out
    }

    /** Pure diff calculator directly testable on JVM without Android runtime. */
    fun computeDiff(
        prevPackage: String,
        prevSignature: String,
        prevElements: List<CompactElement>,
        currPackage: String,
        currSignature: String,
        currElements: List<CompactElement>
    ): DiffOutput {
        if (prevPackage.isNotEmpty() && prevPackage == currPackage && prevSignature == currSignature) {
            return DiffOutput("UNCHANGED", "SCREEN_UNCHANGED", 0f)
        }
        if (prevPackage.isEmpty() || prevPackage != currPackage || prevElements.isEmpty()) {
            val full = currElements.joinToString("\n") { it.format() }
            return DiffOutput("FULL", full, 1f)
        }

        val prevByKey = prevElements.associateBy { it.key() }
        val currByKey = currElements.associateBy { it.key() }
        val added = currElements.filter { it.key() !in prevByKey }
        val removed = prevElements.filter { it.key() !in currByKey }
        val modified = currElements.filter { el ->
            val old = prevByKey[el.key()]
            old != null && (old.flags != el.flags || old.index != el.index)
        }
        val denom = maxOf(prevElements.size, currElements.size, 1).toFloat()
        val changeRatio = ((added.size + removed.size + modified.size * 0.5f) / denom).coerceIn(0f, 1f)

        return if (changeRatio > 0.50f) {
            DiffOutput("FULL", currElements.joinToString("\n") { it.format() }, changeRatio)
        } else {
            val delta = buildString {
                if (added.isNotEmpty()) {
                    appendLine("+ADD:")
                    added.take(15).forEach { appendLine("  + ${it.format()}") }
                }
                if (modified.isNotEmpty()) {
                    appendLine("~MOD:")
                    modified.take(15).forEach { appendLine("  ~ ${it.format()}") }
                }
                if (removed.isNotEmpty()) {
                    appendLine("-REM:")
                    removed.take(10).forEach { appendLine("  - [${it.index}] ${it.role} \"${it.label.take(40)}\"") }
                }
            }.trim().ifBlank { "SCREEN_UNCHANGED" }
            DiffOutput(if (delta == "SCREEN_UNCHANGED") "UNCHANGED" else "DELTA", delta, changeRatio)
        }
    }
}
