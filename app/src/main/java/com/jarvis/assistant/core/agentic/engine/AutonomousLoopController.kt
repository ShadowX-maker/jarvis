package com.jarvis.assistant.core.agentic.engine

import android.content.Context
import com.google.gson.JsonObject
import com.jarvis.assistant.core.agentic.memory.EpisodicMemoryManager
import com.jarvis.assistant.core.agentic.models.AgenticRunSnapshot
import com.jarvis.assistant.core.agentic.models.ExecutionTrace
import com.jarvis.assistant.core.agentic.models.SubTaskNode
import com.jarvis.assistant.core.agentic.models.TaskStatus
import com.jarvis.assistant.core.governor.engine.LocalIntentRouter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Autonomous PLAN -> ACT -> VERIFY -> RECOVER state machine with:
 * - CrossAppContextBus output piping across dependent steps
 * - Automatic 1-step self-healing recovery on failure/empty output
 * - Explicit WAITING_CONFIRM gate for sensitive actions (WhatsApp/Gmail/Ride/Delete)
 * - Pause / Resume / Abort controls + hard safety budgets (6 steps, 2 retries/step, 90s cap)
 */
class AutonomousLoopController private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val planner = GoalPlanner(appContext)
    private val memory = EpisodicMemoryManager(appContext)
    private val localRouter = LocalIntentRouter(appContext)

    private val _snapshot = MutableStateFlow<AgenticRunSnapshot?>(null)
    val snapshot: StateFlow<AgenticRunSnapshot?> = _snapshot.asStateFlow()

    @Volatile
    private var paused = false
    private var activeJob: Job? = null
    private var pendingConfirmation: CompletableDeferred<Boolean>? = null

    fun startGoal(
        userGoal: String,
        toolExecutor: (toolName: String, args: JsonObject) -> JsonObject
    ) {
        abort()
        paused = false
        activeJob = scope.launch {
            val startedAt = System.currentTimeMillis()
            val bus = CrossAppContextBus()
            val plan = planner.plan(userGoal)
            val steps = plan.steps.take(MAX_PLAN_STEPS).toMutableList()
            val traces = mutableListOf<ExecutionTrace>()

            _snapshot.value = AgenticRunSnapshot(
                goalId = plan.goalId,
                userGoal = userGoal,
                steps = steps.toList(),
                activeStepIndex = 0
            )

            val doneIds = mutableSetOf<String>()
            var completedOk = 0
            var failedCount = 0

            for (idx in steps.indices) {
                while (paused) {
                    delay(200L)
                }
                if (System.currentTimeMillis() - startedAt > MAX_TOTAL_RUNTIME_MS) {
                    steps[idx] = steps[idx].copy(status = TaskStatus.CANCELLED, error = "Total 90s budget reached")
                    traces.add(ExecutionTrace(steps[idx].id, steps[idx].toolName, "ACT", TaskStatus.CANCELLED, "Runtime budget exceeded"))
                    continue
                }

                var node = steps[idx]
                // Check dependency readiness
                val depsFailed = node.dependsOn.any { it !in doneIds }
                if (depsFailed) {
                    node = node.copy(status = TaskStatus.CANCELLED, error = "Dependency incomplete")
                    steps[idx] = node
                    pushSnapshot(idx, steps, traces)
                    continue
                }

                // Sovereign Zero-Trust Gate + Dynamic Scope Limiter check before confirmation & ACT
                val argTaint = bus.taintForArgs(node.args)
                val highTaint = bus.highestTaint()
                val busTaint = if (argTaint.severityRank >= highTaint.severityRank) argTaint else highTaint
                val preGate = com.jarvis.assistant.security.sovereign.CyberBrainRuntime.evaluateDispatchGatePolicy(
                    toolName = node.toolName,
                    posture = com.jarvis.assistant.security.agi.AdaptiveTrustEngine.state.value.posture,
                    busTaint = busTaint,
                    sessionTaint = com.jarvis.assistant.security.sovereign.CyberBrainRuntime.activeSessionTaint(),
                    userConfirmed = false
                )
                if (!preGate.allowed && preGate.errorCode == "scope_locked") {
                    val denied = com.jarvis.assistant.security.sovereign.CyberBrainRuntime.evaluateDispatchPolicy(
                        context = appContext,
                        toolName = node.toolName,
                        userConfirmed = false,
                        busTaint = busTaint
                    )
                    failedCount++
                    node = node.copy(status = TaskStatus.FAILED, error = denied.reason, outputSummary = denied.reason)
                    steps[idx] = node
                    traces.add(ExecutionTrace(node.id, node.toolName, "LOCKED", TaskStatus.FAILED, denied.reason))
                    pushSnapshot(idx, steps, traces)
                    continue
                }

                // Confirmation gate before sensitive, tainted, or CAUTION-mode actions
                var bossConfirmed = false
                if (node.requiresConfirmation || !preGate.allowed) {
                    val resolvedPreview = bus.resolveArgs(node.args).entries.joinToString(", ") { "${it.key}=${it.value.take(60)}" }
                    val gateNote = if (!preGate.allowed) " [${preGate.module}]" else ""
                    val prompt = "Confirm '${node.title}'$gateNote ($resolvedPreview)?"
                    node = node.copy(status = TaskStatus.WAITING_CONFIRM)
                    steps[idx] = node
                    val deferred = CompletableDeferred<Boolean>()
                    pendingConfirmation = deferred
                    traces.add(ExecutionTrace(node.id, node.toolName, "CONFIRM", TaskStatus.WAITING_CONFIRM, prompt))
                    _snapshot.update {
                        it?.copy(
                            steps = steps.toList(),
                            activeStepIndex = idx,
                            awaitingConfirmationStepId = node.id,
                            confirmationPrompt = prompt,
                            traces = traces.toList()
                        )
                    }
                    val approved = withTimeoutOrNull(60_000L) { deferred.await() } ?: false
                    pendingConfirmation = null
                    _snapshot.update { it?.copy(awaitingConfirmationStepId = null, confirmationPrompt = null) }
                    if (!approved) {
                        node = node.copy(status = TaskStatus.CANCELLED, outputSummary = "Skipped by Boss")
                        steps[idx] = node
                        pushSnapshot(idx, steps, traces)
                        continue
                    }
                    bossConfirmed = true
                }

                // Final policy enforcement right before tool execution
                val finalGate = com.jarvis.assistant.security.sovereign.CyberBrainRuntime.evaluateDispatchPolicy(
                    context = appContext,
                    toolName = node.toolName,
                    userConfirmed = bossConfirmed,
                    busTaint = busTaint
                )
                if (!finalGate.allowed) {
                    failedCount++
                    node = node.copy(status = TaskStatus.FAILED, error = finalGate.reason, outputSummary = finalGate.reason)
                    steps[idx] = node
                    traces.add(ExecutionTrace(node.id, node.toolName, "BLOCKED", TaskStatus.FAILED, finalGate.reason))
                    pushSnapshot(idx, steps, traces)
                    continue
                }

                // ACT -> VERIFY -> RECOVER loop
                node = node.copy(status = TaskStatus.RUNNING, attempts = 1)
                steps[idx] = node
                pushSnapshot(idx, steps, traces)

                val t0 = System.currentTimeMillis()
                val resolvedArgs = bus.resolveArgs(node.args).toMutableMap().apply {
                    if (bossConfirmed) put("user_confirmed", "true")
                }
                var resultObj = executeSingleStep(node.toolName, resolvedArgs, toolExecutor)
                traces.add(ExecutionTrace(node.id, node.toolName, "ACT", TaskStatus.RUNNING, compactSummary(resultObj)))

                var verified = verifyResult(resultObj)
                var status = if (verified) TaskStatus.DONE else TaskStatus.FAILED

                // Self-healing RECOVER (1 alternate attempt, respects MAX_RETRIES_PER_STEP = 2)
                if (!verified && node.attempts < MAX_RETRIES_PER_STEP) {
                    val altTool = pickFallbackTool(node.toolName)
                    traces.add(ExecutionTrace(node.id, altTool, "RECOVER", TaskStatus.RUNNING, "Retrying via $altTool"))
                    node = node.copy(attempts = node.attempts + 1)
                    steps[idx] = node
                    pushSnapshot(idx, steps, traces)
                    resultObj = executeSingleStep(altTool, resolvedArgs, toolExecutor)
                    verified = verifyResult(resultObj)
                    status = if (verified) TaskStatus.RECOVERED else TaskStatus.FAILED
                }

                var summary = compactSummary(resultObj)
                val shield = com.jarvis.assistant.security.sovereign.CyberBrainRuntime.inspectExternalToolOutput(
                    context = appContext,
                    toolName = node.toolName,
                    outputText = summary
                )
                if (shield?.blocked == true) {
                    summary = "[Sanitized external output blocked by AdversarialPromptShield: ${shield.attackType}]"
                }
                val elapsed = System.currentTimeMillis() - t0
                node = node.copy(
                    status = status,
                    outputSummary = summary,
                    error = if (verified) null else summary,
                    elapsedMs = elapsed
                )
                steps[idx] = node

                if (verified) {
                    doneIds.add(node.id)
                    completedOk++
                    bus.put("${node.id}.output", summary, origin = node.toolName)
                    bus.put(node.toolName, summary, origin = node.toolName)
                } else {
                    failedCount++
                }
                traces.add(ExecutionTrace(node.id, node.toolName, "VERIFY", status, summary))
                pushSnapshot(idx, steps, traces)
            }

            val finalMsg = when {
                failedCount == 0 && completedOk > 0 -> "Done Boss — $completedOk/${steps.size} steps completed."
                completedOk > 0 -> "Completed $completedOk/${steps.size} steps ($failedCount need attention)."
                else -> "Could not complete the plan — please review failed step."
            }
            // Zero-token episodic distillation
            runCatching { memory.distillFromGoal(userGoal, finalMsg) }

            _snapshot.update {
                it?.copy(
                    steps = steps.toList(),
                    activeStepIndex = -1,
                    isFinished = true,
                    finalSummary = finalMsg,
                    traces = traces.toList()
                )
            }
        }
    }

    private suspend fun executeSingleStep(
        toolName: String,
        args: Map<String, String>,
        toolExecutor: (String, JsonObject) -> JsonObject
    ): JsonObject {
        if (toolName == "local_intent") {
            val prompt = args["prompt"].orEmpty()
            val local = runCatching { localRouter.tryHandle(prompt) }.getOrNull()
            return JsonObject().apply {
                addProperty("ok", local != null)
                addProperty("summary", local?.text ?: "No local handler matched.")
            }
        }
        val jsonArgs = JsonObject().apply {
            args.forEach { (k, v) -> addProperty(k, v) }
        }
        return runCatching {
            withTimeoutOrNull(25_000L) { toolExecutor(toolName, jsonArgs) }
                ?: JsonObject().apply {
                    addProperty("ok", false)
                    addProperty("error", "Step timed out after 25s")
                }
        }.getOrElse { err ->
            JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", err.message ?: "Execution failed")
            }
        }
    }

    fun confirmActiveStep(approve: Boolean) {
        pendingConfirmation?.complete(approve)
    }

    fun togglePause() {
        paused = !paused
        _snapshot.update { it?.copy(isPaused = paused) }
    }

    fun abort() {
        paused = false
        pendingConfirmation?.complete(false)
        pendingConfirmation = null
        activeJob?.cancel()
        activeJob = null
        _snapshot.update {
            it?.copy(isFinished = true, isPaused = false, awaitingConfirmationStepId = null, finalSummary = "Plan stopped by Boss.")
        }
    }

    fun dismiss() {
        if (_snapshot.value?.isFinished == true) {
            _snapshot.value = null
        }
    }

    private fun pushSnapshot(activeIdx: Int, steps: List<SubTaskNode>, traces: List<ExecutionTrace>) {
        _snapshot.update {
            it?.copy(
                steps = steps.toList(),
                activeStepIndex = activeIdx,
                traces = traces.toList()
            )
        }
    }

    companion object {
        const val MAX_PLAN_STEPS = 6
        const val MAX_RETRIES_PER_STEP = 2
        const val MAX_TOTAL_RUNTIME_MS = 90_000L

        @Volatile
        private var cachedInstance: AutonomousLoopController? = null

        fun getInstance(context: Context): AutonomousLoopController =
            cachedInstance ?: synchronized(this) {
                cachedInstance ?: AutonomousLoopController(context.applicationContext).also { cachedInstance = it }
            }

        /** Pure-Kotlin verifier checking that a tool JSON actually succeeded with non-empty output. */
        fun verifyResult(result: JsonObject): Boolean {
            if (result.has("ok") && !result.get("ok").asBoolean) return false
            if (result.has("error") && result.get("error").isJsonPrimitive && result.get("error").asString.isNotBlank()) return false
            return result.toString().length > 4
        }

        fun pickFallbackTool(primary: String): String = when (primary) {
            "find_local_file" -> "search_files"
            "drive_search" -> "find_local_file"
            "calendar_list_events" -> "get_calendar_events"
            "control_music" -> "media_control"
            else -> primary
        }

        private fun compactSummary(result: JsonObject): String {
            for (k in listOf("summary", "message", "text", "error", "result")) {
                val el = result.get(k)
                if (el != null && el.isJsonPrimitive && el.asJsonPrimitive.isString) {
                    val s = el.asString.trim()
                    if (s.isNotEmpty()) return s.take(180)
                }
            }
            return result.toString().take(180)
        }
    }
}
