package com.jarvis.assistant.core.v12

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.core.v11.SelfDiagnosticEngine

/**
 * #10 Continuous Improvement Coach.
 * Combines recurring failure history (`SelfLearningEngine`) with live diagnostics
 * (`SelfDiagnosticEngine`) to emit top-3 concrete improvement recommendations.
 */
object ContinuousImprovementCoach {

    fun buildReport(context: Context): JsonObject {
        val tips = mutableListOf<String>()

        val problemActions = SelfLearningEngine.getRecurringProblemActions()
        if (problemActions.isNotEmpty()) {
            tips.add("Review recurring failures: ${problemActions.take(2).joinToString(", ")}.")
        }

        val diag = SelfDiagnosticEngine.runDiagnostics(context)
        diag.checks.filter { !it.healthy && it.recommendation.isNotBlank() }.forEach { c ->
            tips.add("${c.component}: ${c.recommendation}")
        }

        if (tips.isEmpty()) {
            tips.add("System running cleanly — keep periodic charging/idle audits enabled.")
        }

        return JsonObject().apply {
            addProperty("tip_count", tips.size.coerceAtMost(3))
            add("tips", JsonArray().apply { tips.take(3).forEach { add(it) } })
            addProperty("summary", tips.first())
        }
    }
}
