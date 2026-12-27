package com.jarvis.assistant.agents.swarm

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.agents.SpeedRouterAgent
import com.jarvis.assistant.core.AgentResult
import com.jarvis.assistant.data.JarvisPreferences
import java.util.Locale

/**
 * Decomposes multi-part voice/text commands into 2–6 atomic SwarmTask DAG nodes
 * using Groq API (fast JSON mode) with automatic Gemini fallback and topological
 * cycle validation.
 */
class SwarmTaskPlanner(private val prefs: JarvisPreferences) {

    private val speedRouter = SpeedRouterAgent(prefs)

    suspend fun plan(userCommand: String): List<SwarmTask> {
        val systemPrompt = """
            You are F.R.I.D.A.Y.'s Parallel Swarm DAG Planner.
            Decompose the user's command into 2 to 6 atomic tasks.
            Allowed agentType values ONLY:
            RESEARCH, DOCUMENT, FILE_FINDER, WHATSAPP, GOOGLE_WORKSPACE, SYSTEM, MEDIA, RIDE_BOOKING, MEMORY.
            Return ONLY valid JSON:
            {"tasks":[{"id":"t1","title":"Short title","agentType":"MEDIA","parameters":{"action":"pause"},"dependsOn":[],"priority":5,"timeoutMs":12000}]}
            Safety rule: Never set user_confirmed=true for WhatsApp send, Gmail send, ride confirm, or file delete.
            Use dependsOn ONLY when a task genuinely needs the previous task's output.
        """.trimIndent()

        val aiRes = speedRouter.execute(
            SpeedRouterAgent.PromptRequest(
                systemPrompt = systemPrompt,
                userPrompt = userCommand,
                maxTokens = 750,
                temperature = 0.1f,
                preferFastGroq = true,
                timeoutMs = 5_000L
            )
        )

        val raw = (aiRes as? AgentResult.Success)?.data
        val parsed = if (!raw.isNullOrBlank()) parseDagJson(raw) else emptyList()
        val valid = if (parsed.isNotEmpty() && isAcyclic(parsed)) parsed else emptyList()
        return if (valid.isNotEmpty()) valid else deterministicFallback(userCommand)
    }

    internal fun parseDagJson(rawJson: String): List<SwarmTask> = runCatching {
        val cleaned = rawJson.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val s = cleaned.indexOf('{')
        val e = cleaned.lastIndexOf('}')
        if (s < 0 || e <= s) return emptyList()
        val root = JsonParser.parseString(cleaned.substring(s, e + 1)).asJsonObject
        val arr = root.getAsJsonArray("tasks") ?: return emptyList()
        val rawTasks = arr.mapNotNull { el ->
            runCatching {
                val o = el.asJsonObject
                val id = o.get("id")?.asString?.trim().orEmpty()
                val title = o.get("title")?.asString?.trim().orEmpty()
                val typeStr = o.get("agentType")?.asString?.trim()?.uppercase(Locale.US).orEmpty()
                val type = runCatching { SwarmAgentType.valueOf(typeStr) }.getOrNull() ?: return@mapNotNull null
                if (id.isBlank() || title.isBlank()) return@mapNotNull null
                val params = o.getAsJsonObject("parameters") ?: JsonObject()
                val deps = o.getAsJsonArray("dependsOn")?.mapNotNull { d -> d.asString?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()
                val priority = o.get("priority")?.asInt?.coerceIn(1, 10) ?: 5
                val timeout = o.get("timeoutMs")?.asLong?.coerceIn(3_000L, 45_000L) ?: 15_000L
                SwarmTask(id = id, title = title, agentType = type, parameters = params, dependsOn = deps, priority = priority, timeoutMs = timeout)
            }.getOrNull()
        }.take(6)

        val validIds = rawTasks.map { it.id }.toSet()
        rawTasks.map { task ->
            task.copy(dependsOn = task.dependsOn.filter { it in validIds && it != task.id }.distinct())
        }
    }.getOrDefault(emptyList())

    fun isAcyclic(tasks: List<SwarmTask>): Boolean = Companion.isAcyclic(tasks)

    companion object {
        /**
         * Kahn's algorithm topological cycle check. Returns true iff the DAG has zero cycles.
         */
        fun isAcyclic(tasks: List<SwarmTask>): Boolean {
            val idSet = tasks.map { it.id }.toSet()
            val inDegree = mutableMapOf<String, Int>()
            val adj = mutableMapOf<String, MutableList<String>>()
            tasks.forEach { t ->
                inDegree[t.id] = 0
                adj[t.id] = mutableListOf()
            }
            tasks.forEach { t ->
                t.dependsOn.filter { it in idSet }.forEach { dep ->
                    adj[dep]?.add(t.id)
                    inDegree[t.id] = (inDegree[t.id] ?: 0) + 1
                }
            }
            val queue = ArrayDeque(inDegree.filterValues { it == 0 }.keys)
            var visited = 0
            while (queue.isNotEmpty()) {
                val u = queue.removeFirst()
                visited++
                adj[u].orEmpty().forEach { v ->
                    val next = (inDegree[v] ?: 1) - 1
                    inDegree[v] = next
                    if (next == 0) queue.addLast(v)
                }
            }
            return visited == tasks.size
        }
    }

    /** Heuristic offline fallback when Groq/Gemini keys are unavailable. */
    private fun deterministicFallback(command: String): List<SwarmTask> {
        val lower = command.lowercase(Locale.US)
        val tasks = mutableListOf<SwarmTask>()
        var idx = 1
        fun nextId() = "t${idx++}"

        if (lower.contains("music") || lower.contains("spotify") || lower.contains("gaana") || lower.contains("song")) {
            tasks += SwarmTask(nextId(), "Control Music", SwarmAgentType.MEDIA, JsonObject().apply {
                addProperty("query", command)
                addProperty("action", if (lower.contains("pause") || lower.contains("band")) "pause" else "status")
            })
        }
        if (lower.contains("pdf") || lower.contains("file") || lower.contains("notes") || lower.contains("resume")) {
            val fileTaskId = nextId()
            tasks += SwarmTask(fileTaskId, "Find Local File", SwarmAgentType.FILE_FINDER, JsonObject().apply {
                addProperty("query", command)
            })
            if (lower.contains("whatsapp")) {
                tasks += SwarmTask(nextId(), "Prepare WhatsApp Share", SwarmAgentType.WHATSAPP, JsonObject().apply {
                    addProperty("query", command)
                    addProperty("user_confirmed", false)
                }, dependsOn = listOf(fileTaskId))
            }
        } else if (lower.contains("whatsapp")) {
            tasks += SwarmTask(nextId(), "WhatsApp Unread Check", SwarmAgentType.WHATSAPP, JsonObject().apply {
                addProperty("action", "unread")
            })
        }
        if (lower.contains("gmail") || lower.contains("email") || lower.contains("mail") || lower.contains("drive") || lower.contains("calendar")) {
            tasks += SwarmTask(nextId(), "Google Workspace Sync", SwarmAgentType.GOOGLE_WORKSPACE, JsonObject().apply {
                addProperty("query", command)
            })
        }
        if (lower.contains("uber") || lower.contains("ola") || lower.contains("rapido") || lower.contains("ride")) {
            tasks += SwarmTask(nextId(), "Prepare Ride Options", SwarmAgentType.RIDE_BOOKING, JsonObject().apply {
                addProperty("query", command)
                addProperty("compare_prices", lower.contains("sasti") || lower.contains("cheapest") || lower.contains("compare"))
            })
        }
        if (lower.contains("research") || lower.contains("search")) {
            tasks += SwarmTask(nextId(), "Web Research", SwarmAgentType.RESEARCH, JsonObject().apply {
                addProperty("topic", command)
            })
        }
        if (tasks.isEmpty()) {
            tasks += SwarmTask(nextId(), "System Dispatch", SwarmAgentType.SYSTEM, JsonObject().apply {
                addProperty("query", command)
            })
        }
        return tasks.take(6)
    }
}
