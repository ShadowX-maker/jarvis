package com.jarvis.assistant.tools

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.Locale

/**
 * #1 Multi-Step Goal Chainer (Macro Executor).
 * Executes curated preset chains or custom safe step lists (max 8 steps),
 * blocking sensitive/irreversible tools so they always require explicit verbal confirmation.
 */
object GoalChainer {

    data class ChainStep(val tool: String, val args: JsonObject)

    private const val MAX_CHAIN_STEPS = 8

    val BLOCKED_SENSITIVE_TOOLS: Set<String> = setOf(
        "call_contact",
        "whatsapp_call",
        "send_sms",
        "send_whatsapp_message",
        "delete_alarm",
        "delete_task",
        "delete_note",
        "forget_fact",
        "delete_skill",
        "delete_mode",
        "cancel_skill_schedule"
    )

    fun presetSteps(rawGoal: String): List<ChainStep>? {
        val key = rawGoal.trim().lowercase(Locale.US).replace(Regex("""[\s-]+"""), "_")
        return when (key) {
            "study_setup", "study", "study_mode" -> listOf(
                ChainStep("start_focus_mode", obj("minutes" to 45, "label" to "Study Session")),
                ChainStep("set_volume", obj("percent" to 25)),
                ChainStep("get_current_time", JsonObject()),
                ChainStep("list_tasks", obj("include_done" to false))
            )
            "morning_launch", "morning", "morning_briefing", "start_my_day" -> listOf(
                ChainStep("get_current_time", JsonObject()),
                ChainStep("get_device_status", JsonObject()),
                ChainStep("get_weather", JsonObject()),
                ChainStep("get_calendar_events", obj("days_ahead" to 1)),
                ChainStep("list_reminders", JsonObject()),
                ChainStep("list_tasks", obj("include_done" to false))
            )
            "work_focus", "deep_work", "work_mode" -> listOf(
                ChainStep("start_focus_mode", obj("minutes" to 60, "label" to "Deep Work")),
                ChainStep("set_volume", obj("percent" to 20)),
                ChainStep("list_tasks", obj("include_done" to false))
            )
            "night_winddown", "night", "sleep", "night_mode" -> listOf(
                ChainStep("stop_focus_mode", JsonObject()),
                ChainStep("set_volume", obj("percent" to 15)),
                ChainStep("list_reminders", JsonObject()),
                ChainStep("get_calendar_events", obj("days_ahead" to 1))
            )
            "commute_ready", "driving", "drive", "driving_mode" -> listOf(
                ChainStep("set_driving_mode", obj("enabled" to true)),
                ChainStep("set_volume", obj("percent" to 75)),
                ChainStep("get_device_status", JsonObject()),
                ChainStep("list_reminders", JsonObject())
            )
            else -> null
        }
    }

    fun availablePresetNames(): List<String> = listOf(
        "study_setup",
        "morning_launch",
        "work_focus",
        "night_winddown",
        "commute_ready"
    )

    fun runChain(
        goalName: String,
        customSteps: List<ChainStep>?,
        runner: (tool: String, args: JsonObject) -> JsonObject
    ): JsonObject {
        val steps = customSteps?.take(MAX_CHAIN_STEPS) ?: presetSteps(goalName)
            ?: return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "unknown_goal_preset")
                addProperty(
                    "hint",
                    "Use one of: ${availablePresetNames().joinToString(", ")}, or pass custom steps JSON."
                )
            }

        if (steps.isEmpty()) {
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "empty_chain")
                addProperty("hint", "Provide at least 1 step for run_goal_chain.")
            }
        }

        val resultsArr = JsonArray()
        var succeeded = 0
        var blocked = 0
        var failed = 0

        for ((idx, step) in steps.withIndex()) {
            val toolName = step.tool.trim()
            if (toolName.isEmpty() || toolName == "run_goal_chain") continue

            if (toolName in BLOCKED_SENSITIVE_TOOLS) {
                blocked++
                resultsArr.add(
                    JsonObject().apply {
                        addProperty("step", idx + 1)
                        addProperty("tool", toolName)
                        addProperty("status", "needs_confirmation")
                        addProperty("hint", "Sensitive action blocked inside chain. Ask Boss for explicit confirmation before calling '$toolName' directly.")
                    }
                )
                continue
            }

            val res = runner(toolName, step.args)
            val ok = res.get("ok")?.asBoolean ?: false
            if (ok) succeeded++ else failed++
            resultsArr.add(
                JsonObject().apply {
                    addProperty("step", idx + 1)
                    addProperty("tool", toolName)
                    addProperty("status", if (ok) "ok" else "failed")
                    val detail = res.get("message")?.asString
                        ?: res.get("hint")?.asString
                        ?: res.get("error")?.asString
                        ?: ""
                    if (detail.isNotBlank()) addProperty("detail", detail.take(160))
                }
            )
        }

        return JsonObject().apply {
            addProperty("ok", succeeded > 0 || blocked > 0)
            addProperty("goal", goalName.ifBlank { "custom_chain" })
            addProperty("total_steps", resultsArr.size())
            addProperty("succeeded", succeeded)
            addProperty("failed", failed)
            addProperty("blocked_for_confirmation", blocked)
            add("steps", resultsArr)
            addProperty(
                "message",
                "Goal chain finished: $succeeded ok, $failed failed, $blocked awaiting confirmation."
            )
        }
    }

    private fun obj(vararg pairs: Pair<String, Any>): JsonObject {
        return JsonObject().apply {
            for ((k, v) in pairs) {
                when (v) {
                    is String -> addProperty(k, v)
                    is Number -> addProperty(k, v)
                    is Boolean -> addProperty(k, v)
                }
            }
        }
    }
}
