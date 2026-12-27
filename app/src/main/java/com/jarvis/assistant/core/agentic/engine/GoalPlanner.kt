package com.jarvis.assistant.core.agentic.engine

import android.content.Context
import com.google.gson.JsonParser
import com.jarvis.assistant.core.agentic.memory.EpisodicMemoryManager
import com.jarvis.assistant.core.agentic.models.GoalTask
import com.jarvis.assistant.core.agentic.models.SubTaskNode
import com.jarvis.assistant.core.governor.engine.ApiGovernor
import com.jarvis.assistant.core.governor.engine.LocalIntentRouter
import com.jarvis.assistant.core.governor.registry.GovernedRequest
import com.jarvis.assistant.core.governor.registry.ProviderCapability
import java.util.Locale
import java.util.UUID

/**
 * Decomposes complex multi-step goals into a minimal DAG of max 6 SubTaskNodes via the cheapest
 * FAST_JSON provider in ApiGovernor (Groq/NVIDIA/DeepSeek before Gemini).
 *
 * Single-step requests bypass GoalPlanner completely and go straight to LocalIntentRouter (0 extra tokens).
 */
class GoalPlanner(context: Context) {

    private val appContext = context.applicationContext
    private val governor = ApiGovernor.getInstance(appContext)
    private val memory = EpisodicMemoryManager(appContext)

    suspend fun plan(userGoal: String): GoalTask {
        val goalId = "goal_${UUID.randomUUID().toString().take(8)}"

        // Fast bypass: single-step local command requires zero LLM planning tokens
        if (LocalIntentRouter.classify(userGoal) != LocalIntentRouter.LocalKind.NONE && !looksMultiStep(userGoal)) {
            return GoalTask(
                goalId = goalId,
                userGoal = userGoal,
                steps = listOf(
                    SubTaskNode(
                        id = "s1",
                        title = userGoal.take(48),
                        toolName = "local_intent",
                        args = mapOf("prompt" to userGoal),
                        fallbackStrategy = "retry_local"
                    )
                )
            )
        }

        val relevantMem = memory.formatCompactBlock(userGoal, maxItems = 3)
        val systemPrompt = buildString {
            appendLine("You are F.R.I.D.A.Y.'s ultra-concise GoalPlanner. Output ONLY valid JSON array of 1 to $MAX_PLAN_STEPS steps.")
            appendLine("Schema: [{\"id\":\"s1\",\"title\":\"...\",\"toolName\":\"...\",\"args\":{\"k\":\"v\"},\"dependsOn\":[],\"requiresConfirmation\":false,\"fallbackStrategy\":\"...\"}]")
            appendLine("Allowed tools: gmail_read, drive_search, find_local_file, tavily_search, get_weather, create_document, summarize_whatsapp_unread, send_whatsapp_message, send_whatsapp_document, gmail_draft_send, prepare_ride, set_alarm, set_reminder, add_task, calendar_list_events, get_device_status, control_music, lock_phone, arm_sentry_guard, disarm_sentry_guard, sentry_status, scan_phishing_url.")
            appendLine("Set requiresConfirmation=true for send_whatsapp_message, send_whatsapp_document, gmail_draft_send, prepare_ride, or delete actions.")
            appendLine("Use {{s1.output}} in args to pass previous step output.")
            if (relevantMem.isNotBlank()) {
                appendLine("Relevant Boss Memories:")
                appendLine(relevantMem)
            }
        }

        val req = GovernedRequest(
            prompt = "Plan this user goal:\n$userGoal",
            systemPrompt = systemPrompt,
            requiredCapability = ProviderCapability.FAST_JSON,
            maxOutputTokens = 550,
            temperature = 0.1f,
            timeoutMs = 7_500L,
            allowLocalTier0 = false,
            allowCacheTier1 = true
        )

        val llmSteps = governor.execute(req).getOrNull()?.text?.let { parsePlanJson(it) }.orEmpty()
        val finalSteps = if (llmSteps.isNotEmpty()) llmSteps else heuristicPlan(userGoal)
        return GoalTask(
            goalId = goalId,
            userGoal = userGoal,
            steps = finalSteps.take(MAX_PLAN_STEPS)
        )
    }

    companion object {
        const val MAX_PLAN_STEPS = 6

        private val SENSITIVE_TOOLS = setOf(
            "send_whatsapp_message", "send_whatsapp_document", "find_and_send_whatsapp",
            "gmail_draft_send", "send_sms", "prepare_ride", "delete_alarm", "delete_task", "delete_note"
        )

        fun looksMultiStep(goal: String): Boolean {
            val lower = goal.lowercase(Locale.US)
            val connectors = listOf(" aur ", " and ", " phir ", " then ", " uske baad ", " bhejo", " summary", " report", ",")
            return connectors.count { lower.contains(it) } >= 1 && goal.split(Regex("""\s+""")).size >= 5
        }

        /** Pure-Kotlin JSON plan parser with cycle guard and safety enforcement. */
        fun parsePlanJson(raw: String): List<SubTaskNode> {
            val cleaned = raw.trim()
                .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val start = cleaned.indexOf('[')
            val end = cleaned.lastIndexOf(']')
            if (start == -1 || end <= start) return emptyList()
            val json = cleaned.substring(start, end + 1)

            return runCatching {
                val arr = JsonParser.parseString(json).asJsonArray
                val nodes = mutableListOf<SubTaskNode>()
                for (i in 0 until minOf(arr.size(), MAX_PLAN_STEPS)) {
                    val obj = arr[i].asJsonObject
                    val tool = obj.get("toolName")?.asString?.trim().orEmpty()
                    if (tool.isBlank()) continue
                    val id = obj.get("id")?.asString?.trim().orEmpty().ifBlank { "s${i + 1}" }
                    val title = obj.get("title")?.asString?.trim().orEmpty().ifBlank { tool }
                    val args = mutableMapOf<String, String>()
                    obj.getAsJsonObject("args")?.entrySet()?.forEach { (k, v) ->
                        if (v.isJsonPrimitive) args[k] = v.asString
                    }
                    val deps = obj.getAsJsonArray("dependsOn")?.mapNotNull {
                        it.takeIf { d -> d.isJsonPrimitive }?.asString
                    } ?: emptyList()
                    val confirm = (obj.get("requiresConfirmation")?.asBoolean == true) || (tool in SENSITIVE_TOOLS)
                    val fallback = obj.get("fallbackStrategy")?.asString.orEmpty()
                    nodes.add(
                        SubTaskNode(
                            id = id,
                            title = title,
                            toolName = tool,
                            args = args,
                            dependsOn = deps.filter { it != id },
                            requiresConfirmation = confirm,
                            fallbackStrategy = fallback
                        )
                    )
                }
                nodes
            }.getOrDefault(emptyList())
        }

        /** Zero-token offline heuristic fallback planner when cloud providers are unavailable. */
        fun heuristicPlan(userGoal: String): List<SubTaskNode> {
            val lower = userGoal.lowercase(Locale.US)
            val steps = mutableListOf<SubTaskNode>()
            if (lower.contains("email") || lower.contains("gmail") || lower.contains("mail")) {
                steps.add(SubTaskNode("s${steps.size + 1}", "Check recent emails", "gmail_read", mapOf("query" to "has:attachment")))
            }
            if (lower.contains("pdf") || lower.contains("file") || lower.contains("notes")) {
                val dep = steps.lastOrNull()?.id?.let { listOf(it) } ?: emptyList()
                steps.add(SubTaskNode("s${steps.size + 1}", "Find local file", "find_local_file", mapOf("query" to userGoal), dep))
            }
            if (lower.contains("research") || lower.contains("search") || lower.contains("news")) {
                steps.add(SubTaskNode("s${steps.size + 1}", "Search web facts", "tavily_search", mapOf("query" to userGoal)))
            }
            if (lower.contains("summary") || lower.contains("report") || lower.contains("document")) {
                val dep = steps.lastOrNull()?.id?.let { listOf(it) } ?: emptyList()
                steps.add(SubTaskNode("s${steps.size + 1}", "Build summary brief", "create_document", mapOf("title" to "Summary", "content" to "{{last_output}}"), dep))
            }
            if (lower.contains("whatsapp")) {
                val dep = steps.lastOrNull()?.id?.let { listOf(it) } ?: emptyList()
                steps.add(
                    SubTaskNode(
                        id = "s${steps.size + 1}",
                        title = "Prepare WhatsApp draft",
                        toolName = "send_whatsapp_message",
                        args = mapOf("message" to "{{last_output}}"),
                        dependsOn = dep,
                        requiresConfirmation = true
                    )
                )
            }
            if (steps.isEmpty()) {
                steps.add(SubTaskNode("s1", "Search & answer", "tavily_search", mapOf("query" to userGoal)))
            }
            return steps.take(MAX_PLAN_STEPS)
        }
    }
}
