package com.jarvis.assistant.agents.swarm

import com.jarvis.assistant.core.AgentResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Dynamic parallel DAG dispatcher running up to 5 concurrent sub-agents via Semaphore(5)
 * and CompletableDeferred dependency edges so dependent tasks fire the millisecond their
 * parents finish without stalling unrelated parallel tasks.
 */
class SwarmDispatcher(
    private val workerRunner: suspend (SwarmTask, Map<String, AgentResult<String>>) -> AgentResult<String>,
    private val maxConcurrency: Int = 5
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _swarmState = MutableStateFlow<SwarmRunSnapshot?>(null)
    val swarmState: StateFlow<SwarmRunSnapshot?> = _swarmState.asStateFlow()

    fun abort() {
        activeJob?.cancel()
        val current = _swarmState.value ?: return
        if (!current.isFinished) {
            val updated = current.workers.map { w ->
                if (w.state == AgentWorkerState.QUEUED || w.state == AgentWorkerState.RUNNING) {
                    w.copy(state = AgentWorkerState.CANCELLED, shortSummary = "Aborted by Boss")
                } else w
            }
            _swarmState.value = current.copy(
                workers = updated,
                isFinished = true
            )
        }
    }

    fun dismiss() {
        if (_swarmState.value?.isFinished == true) {
            _swarmState.value = null
        }
    }

    suspend fun executeDag(
        prompt: String,
        tasks: List<SwarmTask>
    ): Map<String, AgentResult<String>> {
        if (tasks.isEmpty()) return emptyMap()
        val runId = UUID.randomUUID().toString().take(8)
        val statusMap = ConcurrentHashMap<String, SwarmWorkerStatus>()
        tasks.forEach { t ->
            statusMap[t.id] = SwarmWorkerStatus(
                taskId = t.id,
                title = t.title,
                agentType = t.agentType,
                state = AgentWorkerState.QUEUED
            )
        }

        fun publishSnapshot(finished: Boolean = false) {
            val ordered = tasks.mapNotNull { statusMap[it.id] }
            _swarmState.value = SwarmRunSnapshot(
                runId = runId,
                prompt = prompt,
                totalTasks = tasks.size,
                completedCount = ordered.count { it.state == AgentWorkerState.COMPLETED },
                failedCount = ordered.count { it.state == AgentWorkerState.FAILED || it.state == AgentWorkerState.CANCELLED },
                workers = ordered,
                isFinished = finished
            )
        }

        publishSnapshot(false)

        val deferreds = tasks.associate { it.id to CompletableDeferred<AgentResult<String>>() }
        val results = ConcurrentHashMap<String, AgentResult<String>>()
        val semaphore = Semaphore(maxConcurrency.coerceIn(1, 8))

        val parentJob = SupervisorJob()
        activeJob = parentJob

        try {
            coroutineScope {
                val jobs = tasks.sortedBy { it.priority }.map { task ->
                    async(parentJob + Dispatchers.IO) {
                        val depResults = mutableMapOf<String, AgentResult<String>>()
                        var parentFailed: String? = null
                        for (depId in task.dependsOn) {
                            val depDeferred = deferreds[depId] ?: continue
                            val depRes = depDeferred.await()
                            depResults[depId] = depRes
                            if (depRes is AgentResult.Failure) {
                                parentFailed = depId
                            }
                        }

                        if (parentFailed != null) {
                            val fail = AgentResult.Failure("dependency_failed", "Skipped: dependency $parentFailed failed.", false)
                            results[task.id] = fail
                            statusMap[task.id] = statusMap[task.id]!!.copy(
                                state = AgentWorkerState.FAILED,
                                shortSummary = "Blocked by $parentFailed",
                                error = fail.message
                            )
                            deferreds[task.id]?.complete(fail)
                            publishSnapshot(false)
                            return@async
                        }

                        val t0 = System.currentTimeMillis()
                        semaphore.withPermit {
                            statusMap[task.id] = statusMap[task.id]!!.copy(
                                state = AgentWorkerState.RUNNING,
                                shortSummary = "Running..."
                            )
                            publishSnapshot(false)

                            val outcome = try {
                                withTimeoutOrNull(task.timeoutMs) {
                                    workerRunner(task, depResults)
                                } ?: AgentResult.Failure(
                                    code = "timeout",
                                    message = "Timed out after ${task.timeoutMs / 1000}s",
                                    retryable = true,
                                    latencyMs = System.currentTimeMillis() - t0
                                )
                            } catch (ce: CancellationException) {
                                val cancelled = AgentResult.Failure("cancelled", "Cancelled", false, System.currentTimeMillis() - t0)
                                results[task.id] = cancelled
                                statusMap[task.id] = statusMap[task.id]!!.copy(
                                    state = AgentWorkerState.CANCELLED,
                                    elapsedMs = System.currentTimeMillis() - t0,
                                    shortSummary = "Cancelled"
                                )
                                deferreds[task.id]?.complete(cancelled)
                                publishSnapshot(false)
                                throw ce
                            } catch (t: Throwable) {
                                AgentResult.Failure(
                                    code = "worker_error",
                                    message = t.message ?: "Unexpected worker error",
                                    retryable = false,
                                    latencyMs = System.currentTimeMillis() - t0
                                )
                            }

                            val elapsed = System.currentTimeMillis() - t0
                            results[task.id] = outcome
                            statusMap[task.id] = when (outcome) {
                                is AgentResult.Success -> statusMap[task.id]!!.copy(
                                    state = AgentWorkerState.COMPLETED,
                                    elapsedMs = elapsed,
                                    shortSummary = outcome.data.take(80)
                                )
                                is AgentResult.Partial -> statusMap[task.id]!!.copy(
                                    state = AgentWorkerState.COMPLETED,
                                    elapsedMs = elapsed,
                                    shortSummary = outcome.data.take(80)
                                )
                                is AgentResult.Failure -> statusMap[task.id]!!.copy(
                                    state = AgentWorkerState.FAILED,
                                    elapsedMs = elapsed,
                                    shortSummary = if (outcome.code == "timeout") "TIMEOUT" else outcome.message.take(60),
                                    error = outcome.message
                                )
                            }
                            deferreds[task.id]?.complete(outcome)
                            publishSnapshot(false)
                        }
                    }
                }
                jobs.awaitAll()
            }
        } catch (_: CancellationException) {
            tasks.forEach { t ->
                val cur = statusMap[t.id]
                if (cur != null && (cur.state == AgentWorkerState.QUEUED || cur.state == AgentWorkerState.RUNNING)) {
                    statusMap[t.id] = cur.copy(state = AgentWorkerState.CANCELLED, shortSummary = "Aborted")
                }
                deferreds[t.id]?.complete(AgentResult.Failure("cancelled", "Aborted", false))
            }
        } finally {
            publishSnapshot(true)
            if (activeJob === parentJob) activeJob = null
        }

        return results.toMap()
    }

    fun launchAsync(prompt: String, tasks: List<SwarmTask>, onComplete: (Map<String, AgentResult<String>>) -> Unit = {}) {
        scope.launch {
            val res = executeDag(prompt, tasks)
            onComplete(res)
        }
    }
}
