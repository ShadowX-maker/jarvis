package com.jarvis.assistant.live

import android.content.Context
import android.os.SystemClock
import com.google.gson.JsonObject
import com.jarvis.assistant.audio.AudioSessionRouter
import com.jarvis.assistant.audio.ChimePlayer
import com.jarvis.assistant.audio.MicRecorder
import com.jarvis.assistant.audio.PcmPlayer
import com.jarvis.assistant.data.AutoMemoryExtractor
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.data.JarvisSkillStore
import com.jarvis.assistant.data.RecentConversationStore
import com.jarvis.assistant.data.StyleLearnerStore
import com.jarvis.assistant.data.TranscriptBuffer
import com.jarvis.assistant.core.governor.engine.ToolSchemaPruner
import com.jarvis.assistant.tools.ToolDispatcher
import com.jarvis.assistant.ui.orb.OrbState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages one live Gemini voice conversation, audio routing, tool loop, 10s silence timeout,
 * voice-switch reconnection, and up to 2 transient reconnect retries.
 */
class LiveVoiceSession(
    private val context: Context,
    private val prefs: JarvisPreferences,
    private val memoryStore: JarvisMemoryStore,
    private val skillStore: JarvisSkillStore,
    private val toolDispatcher: ToolDispatcher,
    private val onStateChanged: (OrbState) -> Unit,
    private val onAudioLevel: (Float) -> Unit,
    private val onPhoneTaskRunning: (Boolean) -> Unit,
    private val onTranscriptChunk: (TranscriptBuffer.Speaker, String) -> Unit = { _, _ -> },
    private val onTurnFinished: () -> Unit = {},
    private val onActiveToolChanged: (String?) -> Unit = {},
    private val onError: (String) -> Unit,
    private val onSessionFinished: () -> Unit,
    private val recentConversationStore: RecentConversationStore? = null,
    private val styleLearnerStore: StyleLearnerStore? = null
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioRouter = AudioSessionRouter(context)
    private val micRecorder = MicRecorder()
    private val pcmPlayer = PcmPlayer(
        onLevel = { level ->
            if (currentState == OrbState.SPEAKING) {
                onAudioLevel(level)
            }
        },
        onPlaybackStateChanged = { playing ->
            if (playing) {
                markActivity()
                updateState(OrbState.SPEAKING)
            } else if (currentState == OrbState.SPEAKING && !toolRunning.get()) {
                markActivity()
                updateState(OrbState.LISTENING)
            }
        }
    )

    private val active = AtomicBoolean(false)
    private val toolRunning = AtomicBoolean(false)
    private val pendingVoiceReconnect = AtomicBoolean(false)
    private val micMuted = AtomicBoolean(false)
    @Volatile
    private var speakerEnabled = true

    @Volatile
    private var currentState: OrbState = OrbState.LISTENING
    @Volatile
    private var lastActivityMs: Long = SystemClock.elapsedRealtime()
    @Volatile
    private var reconnectCount = 0
    @Volatile
    private var setupCompleted = false
    @Volatile
    private var googleSearchEnabled = true
    @Volatile
    private var triedSearchFallback = false
    @Volatile
    private var sharedContext: String? = null
    @Volatile
    private var currentModelId: String = JarvisConstants.GEMINI_MODEL
    private val exhaustedModels = HashSet<String>()

    private var client: GeminiLiveClient? = null
    private var silenceWatchJob: Job? = null

    private val memoryLock = Any()
    private var currentUserTurnText = ""
    private var currentAssistantTurnText = ""
    private var memorySavedThisTurn = false
    private val pendingMemoryTurns = ArrayList<AutoMemoryExtractor.TurnRecord>()

    fun start(
        initialMicMuted: Boolean = false,
        initialSpeakerEnabled: Boolean = true,
        initialSharedContext: String? = null
    ) {
        if (!active.compareAndSet(false, true)) return
        micMuted.set(initialMicMuted)
        speakerEnabled = initialSpeakerEnabled
        sharedContext = initialSharedContext?.trim()?.ifBlank { null }
        synchronized(exhaustedModels) { exhaustedModels.clear() }
        currentModelId = JarvisConstants.resolveInitialLiveModel(prefs.getGeminiLiveModel())
        googleSearchEnabled = true
        triedSearchFallback = false
        val apiKey = prefs.getApiKey()
        if (apiKey.isNullOrBlank()) {
            onError("add your api key in settings")
            stopInternal(notify = true)
            return
        }

        toolDispatcher.resetTaskState()
        com.jarvis.assistant.security.sovereign.CyberBrainRuntime.clearSessionTaint()
        audioRouter.acquire()
        if (!initialSpeakerEnabled) {
            audioRouter.setSpeakerEnabled(false)
        }
        ChimePlayer.playConnectChime()
        pcmPlayer.start()
        updateState(OrbState.LISTENING)
        markActivity()

        val micStarted = micRecorder.start(
            onChunk = { pcm ->
                if (active.get() && setupCompleted && !micMuted.get() && !toolRunning.get()) {
                    client?.sendAudioChunk(pcm)
                }
            },
            onLevel = { level ->
                val effectiveLevel = if (micMuted.get()) 0f else level
                if (effectiveLevel > SPEECH_ACTIVITY_THRESHOLD) {
                    markActivity()
                }
                if (currentState == OrbState.LISTENING) {
                    onAudioLevel(effectiveLevel)
                }
            },
            onError = { err ->
                onError(err)
                stopInternal(notify = true)
            }
        )

        if (!micStarted) {
            stopInternal(notify = true)
            return
        }

        connectSocket(apiKey)
        startSilenceWatchdog()
    }

    fun setMicMuted(muted: Boolean) {
        micMuted.set(muted)
        if (muted && currentState == OrbState.LISTENING) {
            onAudioLevel(0f)
        }
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        speakerEnabled = enabled
        if (active.get()) {
            audioRouter.setSpeakerEnabled(enabled)
        }
    }

    fun stop() {
        toolDispatcher.cancel()
        stopInternal(notify = true)
    }

    fun requestVoiceReconnect() {
        pendingVoiceReconnect.set(true)
    }

    private fun connectSocket(apiKey: String) {
        if (!active.get()) return
        setupCompleted = false
        val newClient = GeminiLiveClient()
        client = newClient
        toolDispatcher.setImageSender { jpegBytes ->
            if (active.get() && setupCompleted) {
                newClient.sendImageChunk(jpegBytes)
            }
        }

        val windowedTurns = com.jarvis.assistant.core.governor.engine.ContextSlidingWindow.slice(
            turns = recentConversationStore?.getFormattedTurnsForPrompt().orEmpty(),
            maxTurns = 6,
            maxCharsPerTurn = 320
        ).activeTurns

        val prompt = PromptBuilder.build(
            userName = prefs.getUserName(),
            language = prefs.getLanguage(),
            rememberedFacts = memoryStore.getFormattedFactsForPrompt(),
            noteCount = memoryStore.getNotes().size,
            persona = prefs.getPersona(),
            savedSkills = skillStore.getSkills().map { it.name },
            sharedContext = sharedContext,
            drivingMode = prefs.isDrivingModeEnabled(),
            recentConversation = windowedTurns,
            styleProfile = styleLearnerStore?.formatForPrompt().orEmpty()
        )

        val liveToolSet = if (prefs.isDrivingModeEnabled()) {
            ToolSchemaPruner.DRIVING_SAFE_TOOLS
        } else {
            ToolSchemaPruner.CORE_LIVE_TOOLS
        }

        newClient.connect(
            apiKey = apiKey,
            voiceName = prefs.getVoice(),
            systemInstruction = prompt,
            includeTools = true,
            enableGoogleSearch = googleSearchEnabled,
            modelId = currentModelId,
            allowedToolNames = liveToolSet,
            listener = object : GeminiLiveClient.Listener {
                override fun onSetupComplete() {
                    setupCompleted = true
                    reconnectCount = 0
                    markActivity()
                    if (!pcmPlayer.isPlaying() && !toolRunning.get()) {
                        updateState(OrbState.LISTENING)
                    }
                }

                override fun onAudioChunk(pcmBytes: ByteArray) {
                    if (!active.get()) return
                    markActivity()
                    pcmPlayer.enqueue(pcmBytes)
                }

                override fun onInterrupted() {
                    markActivity()
                    finalizeTurnForMemory(forceFlush = false)
                    onTurnFinished()
                    pcmPlayer.interrupt()
                    if (pendingVoiceReconnect.getAndSet(false)) {
                        reconnectQuietly()
                        return
                    }
                    if (!toolRunning.get()) {
                        updateState(OrbState.LISTENING)
                    }
                }

                override fun onTurnComplete() {
                    markActivity()
                    finalizeTurnForMemory(forceFlush = false)
                    onTurnFinished()
                    if (pendingVoiceReconnect.getAndSet(false)) {
                        scope.launch {
                            pcmPlayer.awaitDrain(6_000L)
                            if (active.get()) reconnectQuietly()
                        }
                    }
                }

                override fun onInputTranscription(text: String) {
                    markActivity()
                    synchronized(memoryLock) {
                        currentUserTurnText = AutoMemoryExtractor.mergeTranscriptChunk(currentUserTurnText, text)
                    }
                    onTranscriptChunk(TranscriptBuffer.Speaker.USER, text)
                }

                override fun onOutputTranscription(text: String) {
                    markActivity()
                    synchronized(memoryLock) {
                        currentAssistantTurnText = AutoMemoryExtractor.mergeTranscriptChunk(currentAssistantTurnText, text)
                    }
                    onTranscriptChunk(TranscriptBuffer.Speaker.JARVIS, text)
                }

                override fun onToolCalls(calls: List<GeminiLiveClient.FunctionCallItem>) {
                    handleToolCalls(calls)
                }

                override fun onGoAway() {
                    if (active.get()) reconnectQuietly()
                }

                override fun onClosed(code: Int, reason: String) {
                    if (!active.get()) return
                    val switchReason = JarvisConstants.formatModelSwitchReason(code, reason)
                    val definiteQuotaOrMissing = JarvisConstants.isDefiniteQuotaOrMissingModel(code, reason)
                    if (definiteQuotaOrMissing && trySwitchFallbackModel(switchReason)) {
                        return
                    }
                    val lowerReason = reason.lowercase()
                    val isSearchError = lowerReason.contains("search")
                    if (googleSearchEnabled && !triedSearchFallback && code != 1000 && (!setupCompleted || isSearchError || code == 1011)) {
                        googleSearchEnabled = false
                        triedSearchFallback = true
                        onError("${JarvisConstants.shortLabelForModel(currentModelId)}: retrying without search")
                        scope.launch {
                            delay(250L)
                            if (active.get()) reconnectQuietly()
                        }
                        return
                    }
                    if (JarvisConstants.shouldSwitchModelOnError(code, reason) && trySwitchFallbackModel(switchReason)) {
                        return
                    }
                    if (code != 1000 && code != 1001) {
                        onError(formatCloseError(code, reason))
                    }
                    stopInternal(notify = true)
                }

                override fun onFailure(errorSummary: String, isTransient: Boolean) {
                    if (!active.get()) return
                    val switchReason = JarvisConstants.formatModelSwitchReason(0, errorSummary)
                    if (JarvisConstants.isDefiniteQuotaOrMissingModel(0, errorSummary) && trySwitchFallbackModel(switchReason)) {
                        return
                    }
                    if (!setupCompleted && googleSearchEnabled && !triedSearchFallback) {
                        googleSearchEnabled = false
                        triedSearchFallback = true
                        scope.launch {
                            delay(250L)
                            if (active.get()) reconnectQuietly()
                        }
                        return
                    }
                    if (JarvisConstants.shouldSwitchModelOnError(0, errorSummary) && trySwitchFallbackModel(switchReason)) {
                        return
                    }
                    if (isTransient && reconnectCount < MAX_RECONNECTS) {
                        reconnectCount++
                        val backoffMs = computeReconnectBackoffMs(reconnectCount)
                        scope.launch {
                            delay(backoffMs)
                            if (active.get()) reconnectQuietly()
                        }
                    } else {
                        onError(errorSummary)
                        stopInternal(notify = true)
                    }
                }
            }
        )
    }

    private fun trySwitchFallbackModel(reasonLabel: String): Boolean {
        val fromLabel = JarvisConstants.shortLabelForModel(currentModelId)
        val nextModel = synchronized(exhaustedModels) {
            exhaustedModels.add(currentModelId)
            JarvisConstants.nextFallbackModel(
                currentModel = currentModelId,
                exhaustedModels = exhaustedModels,
                autoFallbackEnabled = prefs.isAutoModelFallbackEnabled()
            )
        } ?: return false
        currentModelId = nextModel
        googleSearchEnabled = true
        triedSearchFallback = false
        reconnectCount = 0
        onError("$fromLabel ($reasonLabel) → ${JarvisConstants.shortLabelForModel(nextModel)}")
        scope.launch {
            delay(250L)
            if (active.get()) reconnectQuietly()
        }
        return true
    }

    private fun formatCloseError(code: Int, reason: String): String {
        val lower = reason.lowercase()
        val label = JarvisConstants.shortLabelForModel(currentModelId)
        return when {
            lower.contains("quota") || lower.contains("billing") || lower.contains("resource has been exhausted") ->
                if (prefs.isAutoModelFallbackEnabled()) "all voice models hit quota limit"
                else "$label quota exceeded · check settings"
            lower.contains("api key") || lower.contains("unauthorized") || code == 1008 ->
                "invalid api key or model access ($label)"
            reason.isNotBlank() ->
                "ws $code ${reason.take(48).lowercase().trim()}"
            else ->
                "ws $code"
        }
    }

    private fun handleToolCalls(calls: List<GeminiLiveClient.FunctionCallItem>) {
        scope.launch {
            toolRunning.set(true)
            markActivity()
            updateState(OrbState.THINKING)

            val hasPhoneTask = calls.any { toolDispatcher.isPhoneTaskTool(it.name) }
            if (hasPhoneTask) {
                onPhoneTaskRunning(true)
            }

            val responses = ArrayList<Pair<GeminiLiveClient.FunctionCallItem, JsonObject>>(calls.size)
            try {
                if (calls.size > 1 && calls.all { isParallelSafeTool(it.name) }) {
                    onActiveToolChanged("${calls.size} tools in parallel")
                    val parallelResults = coroutineScope {
                        calls.map { call ->
                            async(Dispatchers.IO) {
                                call to toolDispatcher.dispatch(call.name, call.args)
                            }
                        }.awaitAll()
                    }
                    responses.addAll(parallelResults)
                    markActivity()
                } else {
                    for (call in calls) {
                        if (!active.get()) break
                        onActiveToolChanged(TranscriptBuffer.formatToolLabel(call.name))
                        val result = toolDispatcher.dispatch(call.name, call.args)
                        if ((call.name == "remember_fact" || call.name == "save_note") &&
                            result.get("ok")?.asBoolean == true
                        ) {
                            synchronized(memoryLock) { memorySavedThisTurn = true }
                        }
                        responses.add(call to result)
                        markActivity()
                    }
                }
            } finally {
                onActiveToolChanged(null)
                toolRunning.set(false)
                if (hasPhoneTask) {
                    onPhoneTaskRunning(false)
                }
            }

            if (active.get() && responses.isNotEmpty()) {
                client?.sendToolResponses(responses)
                if (!pcmPlayer.isPlaying()) {
                    updateState(OrbState.LISTENING)
                }
            }
        }
    }

    private fun reconnectQuietly() {
        finalizeTurnForMemory(forceFlush = true)
        val apiKey = prefs.getApiKey() ?: return
        client?.close(1000, "reconnect")
        client = null
        if (active.get()) {
            connectSocket(apiKey)
        }
    }

    private fun startSilenceWatchdog() {
        silenceWatchJob?.cancel()
        silenceWatchJob = scope.launch {
            while (isActive && active.get()) {
                delay(500L)
                val idleMs = SystemClock.elapsedRealtime() - lastActivityMs
                val timeoutMs = prefs.getSilenceTimeoutSec() * 1_000L
                val busy = pcmPlayer.isPlaying() || toolRunning.get()
                if (!busy && idleMs >= timeoutMs) {
                    stopInternal(notify = true)
                    break
                }
            }
        }
    }

    private fun stopInternal(notify: Boolean) {
        if (!active.getAndSet(false)) return
        finalizeTurnForMemory(forceFlush = true)
        toolDispatcher.setImageSender(null)
        onActiveToolChanged(null)
        onTurnFinished()
        silenceWatchJob?.cancel()
        silenceWatchJob = null
        runCatching { client?.close(1000, "session_end") }
        client = null
        micRecorder.stop()
        pcmPlayer.stop()
        audioRouter.release()
        onPhoneTaskRunning(false)
        onAudioLevel(0f)
        if (notify) {
            onSessionFinished()
        }
    }

    private fun finalizeTurnForMemory(forceFlush: Boolean) {
        val batchToExtract: List<AutoMemoryExtractor.TurnRecord>?
        val explicitUserText: String?
        val turnToPersist: Pair<String, String>?
        synchronized(memoryLock) {
            val uText = currentUserTurnText.trim()
            val aText = currentAssistantTurnText.trim()
            val alreadySaved = memorySavedThisTurn
            currentUserTurnText = ""
            currentAssistantTurnText = ""
            memorySavedThisTurn = false

            turnToPersist = if (uText.isNotEmpty() || aText.isNotEmpty()) {
                uText to aText
            } else {
                null
            }

            if (uText.isNotEmpty()) {
                explicitUserText = if (!alreadySaved) uText else null
                pendingMemoryTurns.add(AutoMemoryExtractor.TurnRecord(uText, aText))
            } else {
                explicitUserText = null
            }

            batchToExtract = if (pendingMemoryTurns.isNotEmpty() &&
                (forceFlush || pendingMemoryTurns.size >= AUTO_EXTRACT_TURN_BATCH)
            ) {
                ArrayList(pendingMemoryTurns).also { pendingMemoryTurns.clear() }
            } else {
                null
            }
        }

        if (turnToPersist != null) {
            runCatching { recentConversationStore?.recordTurn(turnToPersist.first, turnToPersist.second) }
            if (turnToPersist.first.isNotBlank()) {
                runCatching { styleLearnerStore?.observeUserTurn(turnToPersist.first) }
            }
        }

        if (explicitUserText != null) {
            runCatching { AutoMemoryExtractor.trySaveExplicitFallback(explicitUserText, memoryStore) }
        }

        if (batchToExtract != null) {
            val geminiKey = prefs.getApiKey()
            val groqKey = prefs.getGroqApiKey()
            val existingFacts = memoryStore.getFacts()
            scope.launch {
                runCatching {
                    AutoMemoryExtractor.extractAndPersist(
                        turns = batchToExtract,
                        existingFacts = existingFacts,
                        geminiApiKey = geminiKey,
                        groqApiKey = groqKey,
                        memoryStore = memoryStore
                    )
                }
            }
        }
    }

    private fun markActivity() {
        lastActivityMs = SystemClock.elapsedRealtime()
    }

    private fun updateState(newState: OrbState) {
        currentState = newState
        onStateChanged(newState)
    }

    companion object {
        private const val SILENCE_TIMEOUT_MS = 10_000L
        private const val SPEECH_ACTIVITY_THRESHOLD = 0.06f
        private const val MAX_RECONNECTS = 3
        private const val AUTO_EXTRACT_TURN_BATCH = 3

        /** Pure-Kotlin allowlist of read-only/idempotent tools safe to run concurrently in a single turn. */
        private val PARALLEL_SAFE_TOOLS: Set<String> = setOf(
            "get_current_time",
            "get_weather",
            "get_device_status",
            "get_current_location",
            "get_notifications",
            "get_daily_digest",
            "get_active_context_mode",
            "get_call_log",
            "get_recent_conversation",
            "search_memory",
            "search_doc_brain",
            "tavily_search",
            "find_local_file",
            "gmail_read",
            "drive_search",
            "calendar_list_events",
            "list_reminders",
            "list_tasks",
            "list_notes",
            "list_skills",
            "list_modes",
            "lookup_contact",
            "summarize_whatsapp_unread",
            "sentry_status",
            "check_focus_status",
            "check_app_integrity"
        )

        fun isParallelSafeTool(name: String): Boolean = name in PARALLEL_SAFE_TOOLS

        /** Exponential backoff (400ms -> 1000ms -> 2000ms) for transient socket drops. */
        fun computeReconnectBackoffMs(attempt: Int): Long = when {
            attempt <= 1 -> 400L
            attempt == 2 -> 1_000L
            else -> 2_000L
        }
    }
}
