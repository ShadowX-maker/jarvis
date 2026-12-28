package com.jarvis.assistant.security.sentry

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.sentry.data.SentryEventDao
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

/**
 * Central state machine for F.R.I.D.A.Y. Natural-Language Intruder / Anti-Touch Sentry Guard.
 *
 * Lifecycle:
 * DISARMED -> ARMING_GRACE (8s) -> ARMED -> TRIGGERED (4s cooldown between captures) -> DISARMED
 */
class SentryGuardController private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dao = SentryEventDao.getInstance(appContext)
    private val alarmPlayer = SentryAlarmPlayer(appContext)

    private val prefs: SharedPreferences by lazy {
        runCatching {
            val mk = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                PREFS_NAME,
                mk,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            appContext.getSharedPreferences("${PREFS_NAME}_fb", Context.MODE_PRIVATE)
        }
    }

    private val _snapshot = MutableStateFlow(SentrySnapshot(config = loadConfig()))
    val snapshot: StateFlow<SentrySnapshot> = _snapshot.asStateFlow()

    private val _events = MutableStateFlow<List<IntruderEventEntity>>(emptyList())
    val events: StateFlow<List<IntruderEventEntity>> = _events.asStateFlow()

    private val sensorMonitor = SentrySensorMonitor(
        context = appContext,
        onTrigger = { reason -> handleTrigger(reason) },
        onAccelDelta = { delta ->
            _snapshot.update { it.copy(liveAccelDelta = delta) }
        }
    )

    private var graceJob: Job? = null
    private var lastShotAtMs = 0L
    private val volDownTimestamps = ArrayDeque<Long>()

    init {
        refreshEvents()
        refreshVoiceCacheStatus()
    }

    fun refreshVoiceCacheStatus() {
        _snapshot.update { it.copy(voiceCacheStatus = SentryVoiceCache.getStatusSummary(appContext)) }
    }

    fun syncFridayVoice(forceRefresh: Boolean = false, onDone: (String) -> Unit = {}) {
        _snapshot.update { it.copy(voiceCacheStatus = "Syncing Friday's voice clips...") }
        scope.launch {
            val (count, err) = SentryVoiceCache.warmCache(appContext, forceRefresh)
            val status = if (count == SentryVoiceCache.ClipKey.entries.size) {
                SentryVoiceCache.getStatusSummary(appContext)
            } else {
                err ?: SentryVoiceCache.getStatusSummary(appContext)
            }
            _snapshot.update { it.copy(voiceCacheStatus = status) }
            onDone(status)
        }
    }

    fun refreshEvents() {
        scope.launch {
            _events.value = runCatching { dao.getAll() }.getOrDefault(emptyList())
        }
    }

    fun updateConfig(transform: (SentryConfig) -> SentryConfig) {
        val next = transform(_snapshot.value.config)
        saveConfig(next)
        _snapshot.update { it.copy(config = next) }
        if (_snapshot.value.state == SentryState.ARMED) {
            sensorMonitor.startMonitoring(next, _snapshot.value.isChargingAtArm)
        }
    }

    fun startLiveMeterPreview() {
        if (_snapshot.value.state == SentryState.DISARMED) {
            sensorMonitor.startPreviewMeter()
        }
    }

    fun stopLiveMeterPreviewIfDisarmed() {
        if (_snapshot.value.state == SentryState.DISARMED || _snapshot.value.state == SentryState.ARMING_GRACE) {
            sensorMonitor.stopAll()
        }
    }

    /**
     * Arms Sentry Guard with an 8-second grace period so Boss can place the phone down or plug it in.
     */
    fun arm(speakAck: Boolean = true): String {
        val cfg = _snapshot.value.config
        if (_snapshot.value.state == SentryState.ARMED) {
            return "Sentry Guard pehle se active hai, Boss."
        }
        graceJob?.cancel()
        val grace = cfg.graceSeconds.coerceIn(3, 15)
        val chargingNow = sensorMonitor.isCurrentlyCharging()
        _snapshot.update {
            it.copy(
                state = SentryState.ARMING_GRACE,
                graceRemainingSec = grace,
                lastTriggerReason = null,
                eventsSinceArm = 0,
                returnSummary = null,
                isChargingAtArm = chargingNow
            )
        }

        val ack = "Theek hai Boss, $grace second mein Sentry Guard on kar rahi hoon. Aaram se jao."
        if (speakAck && !cfg.silentCaptureOnly) {
            alarmPlayer.speakClipOrFallback(SentryVoiceCache.ClipKey.ARM, ack)
        }

        graceJob = scope.launch {
            for (sec in grace downTo 1) {
                _snapshot.update { it.copy(graceRemainingSec = sec) }
                delay(1_000L)
            }
            val latestCfg = _snapshot.value.config
            val chargingFinal = sensorMonitor.isCurrentlyCharging()
            _snapshot.update {
                it.copy(
                    state = SentryState.ARMED,
                    graceRemainingSec = 0,
                    isChargingAtArm = chargingFinal
                )
            }
            sensorMonitor.startMonitoring(latestCfg, chargingFinal)
            logSecurityCenter("Sentry Guard armed", "Triggers: motion=${latestCfg.motionEnabled}, unplug=${latestCfg.unplugEnabled}, touch=${latestCfg.touchEnabled}")
        }
        return ack
    }

    /**
     * Called by AccessibilityService / TouchGuard when an unexpected screen touch occurs.
     */
    fun onScreenInteraction() {
        val snap = _snapshot.value
        if (snap.state == SentryState.ARMED && snap.config.touchEnabled) {
            handleTrigger(TriggerReason.TOUCH)
        }
    }

    /**
     * Handles hardware Volume Down x3 within 1 second as an emergency disarm shortcut.
     * Returns true if Sentry was disarmed by this press.
     */
    fun onVolumeDownPressed(nowMs: Long = System.currentTimeMillis()): Boolean {
        val snap = _snapshot.value
        if (!snap.config.volumeDownEmergencyDisarm) return false
        if (snap.state == SentryState.DISARMED) return false

        if (isTriplePress(volDownTimestamps, nowMs, windowMs = 1_000L)) {
            volDownTimestamps.clear()
            disarm(by = "volume_down_x3")
            return true
        }
        return false
    }

    fun triggerManualTest() {
        handleTrigger(TriggerReason.MANUAL_TEST, forceBypassArmed = true)
    }

    private fun handleTrigger(reason: TriggerReason, forceBypassArmed: Boolean = false) {
        val snap = _snapshot.value
        if (!forceBypassArmed && snap.state != SentryState.ARMED && snap.state != SentryState.TRIGGERED) {
            return
        }
        val now = System.currentTimeMillis()
        if (!forceBypassArmed && now - lastShotAtMs < SHOT_COOLDOWN_MS) {
            return
        }
        lastShotAtMs = now

        val cfg = snap.config
        if (!forceBypassArmed) {
            _snapshot.update {
                it.copy(
                    state = SentryState.TRIGGERED,
                    lastTriggerReason = reason,
                    eventsSinceArm = it.eventsSinceArm + 1
                )
            }
        }

        if (!cfg.silentCaptureOnly) {
            alarmPlayer.playAlert(cfg.alarmVolumePct, cfg.voiceWarningEnabled)
        }

        scope.launch {
            val (photo1, photo2) = SilentIntruderCamera.captureFrontAndBackPhotos(
                context = appContext,
                captureBackCamera = cfg.captureBackCamera,
                doubleShot = cfg.doubleShotEnabled && !forceBypassArmed
            )
            dao.insert(
                IntruderEventEntity(
                    timestamp = now,
                    reason = reason.label,
                    photoPath = photo1?.absolutePath,
                    secondaryPhotoPath = photo2?.absolutePath
                )
            )
            refreshEvents()
            val lensInfo = listOfNotNull(
                photo1?.let { SilentIntruderCamera.lensLabelFromPath(it.absolutePath) },
                photo2?.let { SilentIntruderCamera.lensLabelFromPath(it.absolutePath) }
            ).joinToString("+").ifBlank { "none" }
            logSecurityCenter(
                title = "Sentry Alert: ${reason.label}",
                details = "Captured: $lensInfo, silentMode=${cfg.silentCaptureOnly}",
                severity = if (reason == TriggerReason.MANUAL_TEST) "INFO" else "HIGH"
            )
        }
    }

    /**
     * Disarms Sentry Guard, stops siren/sensors immediately, and builds a Boss return summary.
     */
    fun disarm(by: String = "manual"): String {
        graceJob?.cancel()
        graceJob = null
        alarmPlayer.stop()
        sensorMonitor.stopAll()

        val prevCount = _snapshot.value.eventsSinceArm
        val lastReason = _snapshot.value.lastTriggerReason
        val summary = formatReturnSummary(prevCount, lastReason)

        _snapshot.update {
            it.copy(
                state = SentryState.DISARMED,
                graceRemainingSec = 0,
                eventsSinceArm = 0,
                returnSummary = summary
            )
        }
        if (prevCount == 0 && by != "volume_down_x3") {
            alarmPlayer.speakClipOrFallback(SentryVoiceCache.ClipKey.DISARM_CLEAN, summary)
        }
        scope.launch {
            if (prevCount > 0) dao.markUndismissedAsDismissed()
            refreshEvents()
            logSecurityCenter("Sentry Guard disarmed", "Method: $by, events=$prevCount", "INFO")
        }
        return summary
    }

    fun deleteEvent(id: Long) {
        scope.launch {
            dao.deleteById(id)
            refreshEvents()
        }
    }

    fun clearAllEvents() {
        scope.launch {
            dao.clearAll()
            refreshEvents()
        }
    }

    private fun loadConfig(): SentryConfig = SentryConfig(
        motionEnabled = prefs.getBoolean("motion", true),
        unplugEnabled = prefs.getBoolean("unplug", true),
        touchEnabled = prefs.getBoolean("touch", true),
        silentCaptureOnly = prefs.getBoolean("silent_only", false),
        voiceWarningEnabled = prefs.getBoolean("voice_warn", true),
        doubleShotEnabled = prefs.getBoolean("double_shot", true),
        captureBackCamera = prefs.getBoolean("capture_back", true),
        sensitivity = runCatching {
            SentrySensitivity.valueOf(prefs.getString("sensitivity", SentrySensitivity.MEDIUM.name)!!)
        }.getOrDefault(SentrySensitivity.MEDIUM),
        alarmVolumePct = prefs.getInt("alarm_vol", 90).coerceIn(10, 100),
        graceSeconds = prefs.getInt("grace_sec", 8).coerceIn(3, 15),
        volumeDownEmergencyDisarm = prefs.getBoolean("vol_disarm", true)
    )

    private fun saveConfig(cfg: SentryConfig) {
        prefs.edit()
            .putBoolean("motion", cfg.motionEnabled)
            .putBoolean("unplug", cfg.unplugEnabled)
            .putBoolean("touch", cfg.touchEnabled)
            .putBoolean("silent_only", cfg.silentCaptureOnly)
            .putBoolean("voice_warn", cfg.voiceWarningEnabled)
            .putBoolean("double_shot", cfg.doubleShotEnabled)
            .putBoolean("capture_back", cfg.captureBackCamera)
            .putString("sensitivity", cfg.sensitivity.name)
            .putInt("alarm_vol", cfg.alarmVolumePct)
            .putInt("grace_sec", cfg.graceSeconds)
            .putBoolean("vol_disarm", cfg.volumeDownEmergencyDisarm)
            .apply()
    }

    private fun logSecurityCenter(title: String, details: String, severity: String = "INFO") {
        runCatching {
            SecurityDatabase.getInstance(appContext).dao.insertLog(
                SecurityLogEntity(
                    timestamp = System.currentTimeMillis(),
                    category = "SENTRY",
                    severity = severity,
                    title = title,
                    details = details
                )
            )
            if (severity == "HIGH" || severity == "CRITICAL") {
                com.jarvis.assistant.security.sovereign.CyberBrainRuntime.refreshTrustAndCorrelateAsync(
                    context = appContext,
                    extraSignalType = "sentry_trigger unexpected_wake",
                    extraDetail = "$title $details",
                    extraSeverity = severity
                )
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "friday_sentry_vault"
        const val SHOT_COOLDOWN_MS = 4_000L

        @Volatile
        private var instance: SentryGuardController? = null

        fun getInstance(context: Context): SentryGuardController =
            instance ?: synchronized(this) {
                instance ?: SentryGuardController(context.applicationContext).also { instance = it }
            }

        /** Pure-Kotlin triple-press detector (safe for JVM unit tests). */
        fun isTriplePress(timestamps: ArrayDeque<Long>, nowMs: Long, windowMs: Long = 1_000L): Boolean {
            timestamps.addLast(nowMs)
            while (timestamps.isNotEmpty() && nowMs - timestamps.first() > windowMs) {
                timestamps.removeFirst()
            }
            return timestamps.size >= 3
        }

        /** Pure-Kotlin Boss return summary formatter. */
        fun formatReturnSummary(eventCount: Int, lastReason: TriggerReason?): String = when {
            eventCount <= 0 -> "Sentry Guard band ho gaya, Boss. Koi intruder activity nahi mili."
            lastReason == TriggerReason.UNPLUGGED ->
                "Boss, aapke jaane ke baad $eventCount baar phone ka charger nikala gaya tha. Photo save kar li hai, dikhaun?"
            lastReason == TriggerReason.TOUCH ->
                "Boss, aapke jaane ke baad $eventCount baar phone ki screen chhui gayi thi. Photo save kar li hai, dikhaun?"
            else ->
                "Boss, aapke jaane ke baad $eventCount baar phone hilaya gaya tha. Photo save kar li hai, dikhaun?"
        }
    }
}
