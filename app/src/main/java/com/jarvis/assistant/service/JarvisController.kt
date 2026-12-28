package com.jarvis.assistant.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.audio.ChimePlayer
import com.jarvis.assistant.data.BrainBackupManager
import com.jarvis.assistant.data.JarvisContactStore
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.data.JarvisModeStore
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.data.JarvisReminderStore
import com.jarvis.assistant.data.JarvisSkillScheduleStore
import com.jarvis.assistant.data.JarvisSkillStore
import com.jarvis.assistant.data.JarvisTaskStore
import com.jarvis.assistant.data.RecentConversationStore
import com.jarvis.assistant.data.StyleLearnerStore
import com.jarvis.assistant.data.TranscriptBuffer
import com.jarvis.assistant.live.LiveVoiceSession
import com.jarvis.assistant.tools.ClipboardHelper
import com.jarvis.assistant.tools.DiagnosticsHelper
import com.jarvis.assistant.tools.OfflineCommandRouter
import com.jarvis.assistant.tools.ToolDispatcher
import com.jarvis.assistant.ui.orb.OrbState
import com.jarvis.assistant.wake.WakeWordEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Serializes all microphone transitions so only WakeWordEngine OR LiveVoiceSession owns the mic.
 */
class JarvisController private constructor(context: Context) {

    private val appContext = context.applicationContext
    val prefs = JarvisPreferences(appContext)
    val memoryStore = JarvisMemoryStore(appContext)
    val reminderStore = JarvisReminderStore(appContext)
    val taskStore = JarvisTaskStore(appContext)
    val skillStore = JarvisSkillStore(appContext)
    val skillScheduleStore = JarvisSkillScheduleStore(appContext)
    val contactStore = JarvisContactStore(appContext)
    val modeStore = JarvisModeStore(appContext)
    val recentConversationStore = RecentConversationStore(appContext)
    val styleLearnerStore = StyleLearnerStore(appContext)
    private val transcriptBuffer = TranscriptBuffer()

    init {
        ChimePlayer.enabled = prefs.isSoundFxEnabled()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val micExecutor = Executors.newSingleThreadExecutor()

    private val wakeWordEngine = WakeWordEngine(appContext)
    private val toolDispatcher = ToolDispatcher(
        context = appContext,
        prefs = prefs,
        memoryStore = memoryStore,
        reminderStore = reminderStore,
        taskStore = taskStore,
        skillStore = skillStore,
        skillScheduleStore = skillScheduleStore,
        contactStore = contactStore,
        modeStore = modeStore,
        recentConversationStore = recentConversationStore,
        styleLearnerStore = styleLearnerStore,
        onVoiceSwitched = {
            activeSession?.requestVoiceReconnect()
        }
    )

    private val _orbState = MutableStateFlow(OrbState.STANDBY)
    val orbState: StateFlow<OrbState> = _orbState.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _transientError = MutableStateFlow<String?>(null)
    val transientError: StateFlow<String?> = _transientError.asStateFlow()

    private val _phoneTaskRunning = MutableStateFlow(false)
    val phoneTaskRunning: StateFlow<Boolean> = _phoneTaskRunning.asStateFlow()

    private val _liveCaption = MutableStateFlow("")
    val liveCaption: StateFlow<String> = _liveCaption.asStateFlow()

    private val _activeToolLabel = MutableStateFlow<String?>(null)
    val activeToolLabel: StateFlow<String?> = _activeToolLabel.asStateFlow()

    private val _transcriptEntries = MutableStateFlow<List<TranscriptBuffer.TranscriptEntry>>(emptyList())
    val transcriptEntries: StateFlow<List<TranscriptBuffer.TranscriptEntry>> = _transcriptEntries.asStateFlow()

    private val _sessionActive = MutableStateFlow(false)
    val sessionActive: StateFlow<Boolean> = _sessionActive.asStateFlow()

    private val _micMuted = MutableStateFlow(false)
    val micMuted: StateFlow<Boolean> = _micMuted.asStateFlow()

    private val _speakerEnabled = MutableStateFlow(true)
    val speakerEnabled: StateFlow<Boolean> = _speakerEnabled.asStateFlow()

    private val _sharedItem = MutableStateFlow<ClipboardHelper.SharedItem?>(null)
    val sharedItem: StateFlow<ClipboardHelper.SharedItem?> = _sharedItem.asStateFlow()

    @Volatile
    private var activeSession: LiveVoiceSession? = null
    private var errorClearJob: Job? = null

    fun syncWakeWordServiceState() {
        val shouldRun = prefs.isWakeWordEnabled() && hasRecordAudioPermission()
        if (shouldRun) {
            val intent = Intent(appContext, JarvisForegroundService::class.java)
            ContextCompat.startForegroundService(appContext, intent)
            ensureWakeListeningIfStandby()
        } else {
            stopWakeWordOnly()
            if (activeSession == null) {
                appContext.stopService(Intent(appContext, JarvisForegroundService::class.java))
            }
        }
    }

    fun ensureWakeListeningIfStandby() {
        micExecutor.execute {
            if (activeSession != null) return@execute
            if (!prefs.isWakeWordEnabled() || !hasRecordAudioPermission()) {
                wakeWordEngine.stopSync()
                return@execute
            }
            if (!wakeWordEngine.isRunning()) {
                wakeWordEngine.start(
                    onWakeDetected = { onWakePhraseDetected() },
                    onError = { err -> showTransientError(err) }
                )
            }
        }
    }

    fun stopWakeWordOnly() {
        micExecutor.execute {
            wakeWordEngine.stopSync()
        }
    }

    fun toggleManualSession() {
        micExecutor.execute {
            val running = activeSession
            if (running != null) {
                running.stop()
                return@execute
            }
            if (!hasRecordAudioPermission()) {
                showTransientError("mic permission needed")
                return@execute
            }
            if (prefs.getApiKey().isNullOrBlank()) {
                showTransientError("add your api key in settings")
                return@execute
            }
            wakeWordEngine.stopSync()
            startLiveSessionInternal()
        }
    }

    fun toggleMicMute() {
        val next = !_micMuted.value
        _micMuted.value = next
        activeSession?.setMicMuted(next)
    }

    fun toggleSpeaker() {
        val next = !_speakerEnabled.value
        _speakerEnabled.value = next
        activeSession?.setSpeakerEnabled(next)
    }

    fun runQuickRoutine(routineKey: String) {
        scope.launch(Dispatchers.IO) {
            val args = com.google.gson.JsonObject().apply {
                addProperty("routine", routineKey)
            }
            val result = toolDispatcher.dispatch("run_routine", args)
            val ok = result.get("ok")?.asBoolean ?: false
            if (!ok) {
                showTransientError(result.get("hint")?.asString ?: "routine failed")
                return@launch
            }
            ChimePlayer.playDoneChime()
            val summary = when (routineKey) {
                "morning_briefing" -> {
                    val batt = runCatching {
                        result.getAsJsonObject("device_status")?.get("battery_percent")?.asString?.toIntOrNull()
                    }.getOrNull()
                    val rem = runCatching {
                        result.getAsJsonObject("reminders")?.get("count")?.asInt
                    }.getOrNull() ?: 0
                    val notif = runCatching {
                        result.getAsJsonObject("notifications")?.get("count")?.asInt
                    }.getOrNull() ?: 0
                    val battText = if (batt != null && batt >= 0) "$batt% battery · " else ""
                    "Morning: ${battText}$rem reminders · $notif alerts"
                }
                else -> result.get("message")?.asString ?: "Routine completed."
            }
            _liveCaption.value = summary
        }
    }

    fun runSavedSkill(skillName: String) {
        scope.launch(Dispatchers.IO) {
            val args = com.google.gson.JsonObject().apply {
                addProperty("name", skillName)
            }
            val result = toolDispatcher.dispatch("run_skill", args)
            val ok = result.get("ok")?.asBoolean ?: false
            if (ok) {
                ChimePlayer.playDoneChime()
                _liveCaption.value = "Ran skill: $skillName"
            } else {
                showTransientError(result.get("hint")?.asString ?: "skill '$skillName' failed")
            }
        }
    }

    fun runOfflineCommand(rawText: String) {
        val action = OfflineCommandRouter.parse(rawText)
        if (action == null) {
            showTransientError("try: flashlight on/off, volume 50, battery, timer 5 min, open youtube")
            return
        }
        scope.launch(Dispatchers.IO) {
            val result = toolDispatcher.dispatch(action.tool, action.args)
            val ok = result.get("ok")?.asBoolean ?: false
            if (!ok) {
                showTransientError(result.get("hint")?.asString ?: "offline command failed")
                return@launch
            }
            ChimePlayer.playDoneChime()
            val msg = when (action.tool) {
                "list_tasks" -> "Pending tasks: ${result.get("count")?.asInt ?: 0}"
                "get_daily_digest" -> result.get("summary")?.asString ?: "Digest ready."
                "run_skill" -> "Ran skill: ${result.get("skill")?.asString.orEmpty()}"
                else -> result.get("message")?.asString ?: "Done."
            }
            _liveCaption.value = msg
        }
    }

    fun sendMediaAction(action: String) {
        scope.launch(Dispatchers.IO) {
            val result = com.jarvis.assistant.tools.DirectTools(appContext, contactStore).mediaControl(action)
            val ok = result.get("ok")?.asBoolean ?: false
            if (!ok) {
                showTransientError(result.get("hint")?.asString ?: "media action failed")
            }
        }
    }

    fun runWorkflowTemplate(templateId: String) {
        val args = com.google.gson.JsonObject().apply { addProperty("template_id", templateId) }
        scope.launch(Dispatchers.IO) {
            runCatching { toolDispatcher.dispatch("run_workflow_template", args) }
        }
    }

    fun indexPersonalRagNow(): Int = runCatching {
        val res = com.jarvis.assistant.agi.PersonalRagEngine.getInstance(appContext).indexNotesAndFridayDocs(memoryStore)
        res.get("chunks_indexed")?.asInt ?: 0
    }.getOrDefault(0)

    fun setSharedItem(rawText: String, imageUri: String? = null, sourceLabel: String = "Shared") {
        val scrubbed = ClipboardHelper.scrubSharedText(rawText)
        if (scrubbed.isEmpty() && imageUri.isNullOrBlank()) return
        _sharedItem.value = ClipboardHelper.SharedItem(
            text = scrubbed.ifEmpty { "Shared image attached — open live voice or save a note." },
            imageUri = imageUri,
            sourceLabel = sourceLabel
        )
    }

    fun pullClipboardToCard() {
        val res = ClipboardHelper.readClipboard(appContext)
        val ok = res.get("ok")?.asBoolean ?: false
        if (!ok) {
            showTransientError(res.get("hint")?.asString ?: "clipboard unavailable")
            return
        }
        val text = res.get("text")?.asString.orEmpty()
        setSharedItem(text, sourceLabel = "Clipboard")
    }

    fun clearSharedItem() {
        _sharedItem.value = null
    }

    fun saveSharedAsNote() {
        val item = _sharedItem.value ?: return
        memoryStore.saveNote(item.text).onSuccess {
            ChimePlayer.playDoneChime()
            _liveCaption.value = "Saved shared item as note #${it.id}."
            _sharedItem.value = null
        }.onFailure {
            showTransientError(it.message ?: "could not save note")
        }
    }

    fun saveSharedAsTask() {
        val item = _sharedItem.value ?: return
        taskStore.addTask(item.text.take(160), rawGoal = "Shared").onSuccess {
            ChimePlayer.playDoneChime()
            _liveCaption.value = "Added task #${it.id} from shared item."
            _sharedItem.value = null
        }.onFailure {
            showTransientError(it.message ?: "could not add task")
        }
    }

    fun toggleDrivingMode() {
        val next = !prefs.isDrivingModeEnabled()
        prefs.setDrivingModeEnabled(next)
        _liveCaption.value = if (next) {
            "Driving Mode ON — hands-free mode active."
        } else {
            "Driving Mode OFF."
        }
    }

    fun runDiagnosticsSummary(): String {
        val report = DiagnosticsHelper.runDiagnostics(appContext)
        return report.get("summary")?.asString ?: "Diagnostics complete."
    }

    fun exportBrainBackup(passphrase: String): Result<String> {
        return BrainBackupManager.exportEncrypted(
            passphrase = passphrase,
            memoryStore = memoryStore,
            taskStore = taskStore,
            contactStore = contactStore,
            modeStore = modeStore
        )
    }

    fun importBrainBackup(envelopeJson: String, passphrase: String): Result<String> {
        return BrainBackupManager.importEncrypted(
            envelopeJson = envelopeJson,
            passphrase = passphrase,
            memoryStore = memoryStore,
            taskStore = taskStore,
            contactStore = contactStore,
            modeStore = modeStore
        )
    }

    fun setSoundFxEnabled(enabled: Boolean) {
        prefs.setSoundFxEnabled(enabled)
        ChimePlayer.enabled = enabled
    }

    fun cancelActiveTask() {
        toolDispatcher.cancel()
        ChimePlayer.playCancelChime()
        _phoneTaskRunning.value = false
        JarvisForegroundService.updateNotificationState(appContext, taskRunning = false)
    }

    fun stopAll() {
        micExecutor.execute {
            activeSession?.stop()
            activeSession = null
            _sessionActive.value = false
            wakeWordEngine.stopSync()
            _orbState.value = OrbState.STANDBY
            _audioLevel.value = 0f
            _phoneTaskRunning.value = false
        }
    }

    private fun onWakePhraseDetected() {
        micExecutor.execute {
            wakeWordEngine.stopSync()
            ChimePlayer.playWakeChime()
            if (prefs.getApiKey().isNullOrBlank()) {
                showTransientError("add your api key in settings")
                if (prefs.isWakeWordEnabled() && hasRecordAudioPermission()) {
                    wakeWordEngine.start(
                        onWakeDetected = { onWakePhraseDetected() },
                        onError = { err -> showTransientError(err) }
                    )
                }
                return@execute
            }
            startLiveSessionInternal()
        }
    }

    private fun startLiveSessionInternal() {
        if (activeSession != null) return
        val session = LiveVoiceSession(
            context = appContext,
            prefs = prefs,
            memoryStore = memoryStore,
            skillStore = skillStore,
            toolDispatcher = toolDispatcher,
            onStateChanged = { state -> _orbState.value = state },
            onAudioLevel = { level -> _audioLevel.value = level },
            onPhoneTaskRunning = { running ->
                _phoneTaskRunning.value = running
                if (prefs.isWakeWordEnabled()) {
                    JarvisForegroundService.updateNotificationState(appContext, taskRunning = running)
                }
            },
            onTranscriptChunk = { speaker, chunk ->
                val updated = transcriptBuffer.appendChunk(speaker, chunk)
                _transcriptEntries.value = updated
                _liveCaption.value = updated.firstOrNull()?.text.orEmpty()
            },
            onTurnFinished = {
                transcriptBuffer.closeTurn()
            },
            onActiveToolChanged = { label ->
                _activeToolLabel.value = label
            },
            onError = { err -> showTransientError(err) },
            onSessionFinished = { handleSessionFinished() },
            recentConversationStore = recentConversationStore,
            styleLearnerStore = styleLearnerStore
        )
        activeSession = session
        _sessionActive.value = true
        session.start(
            initialMicMuted = _micMuted.value,
            initialSpeakerEnabled = _speakerEnabled.value,
            initialSharedContext = _sharedItem.value?.text
        )
    }

    fun getAuditSnapshot(): List<ToolDispatcher.AuditEntry> = toolDispatcher.getAuditSnapshot()

    fun clearHistory() {
        transcriptBuffer.clear()
        recentConversationStore.clear()
        _transcriptEntries.value = emptyList()
        _liveCaption.value = ""
        toolDispatcher.clearAuditLog()
    }

    private fun handleSessionFinished() {
        micExecutor.execute {
            activeSession = null
            _sessionActive.value = false
            _orbState.value = OrbState.STANDBY
            _audioLevel.value = 0f
            _phoneTaskRunning.value = false
            _activeToolLabel.value = null
            _liveCaption.value = ""
            transcriptBuffer.closeTurn()
            if (prefs.isWakeWordEnabled() && hasRecordAudioPermission()) {
                JarvisForegroundService.updateNotificationState(appContext, taskRunning = false)
                wakeWordEngine.start(
                    onWakeDetected = { onWakePhraseDetected() },
                    onError = { err -> showTransientError(err) }
                )
            }
        }
    }

    private fun showTransientError(message: String) {
        ChimePlayer.playErrorChime()
        scope.launch {
            errorClearJob?.cancel()
            _transientError.value = message.lowercase()
            errorClearJob = launch {
                delay(4_500L)
                _transientError.value = null
            }
        }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        @Volatile
        private var instance: JarvisController? = null

        fun getInstance(context: Context): JarvisController {
            return instance ?: synchronized(this) {
                instance ?: JarvisController(context.applicationContext).also { instance = it }
            }
        }
    }
}
