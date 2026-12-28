package com.jarvis.assistant.security.telemetry

import android.content.Context
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.telephony.TelephonyManager
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.sovereign.CyberBrainRuntime
import com.jarvis.assistant.security.ui.SecurityViewModel
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Zero-root, event-driven live sensor watchdog (CameraManager.AvailabilityCallback +
 * AudioManager.AudioRecordingCallback). Detects unauthorized external camera or microphone
 * activation while screen is OFF and neither F.R.I.D.A.Y. nor an active phone call owns it.
 */
object SilentMicCamWatch {

    private const val COOLDOWN_MS = 5 * 60_000L

    private val started = AtomicBoolean(false)
    private val lastCamAlertMs = AtomicLong(0L)
    private val lastMicAlertMs = AtomicLong(0L)

    private var watchThread: HandlerThread? = null
    private var watchHandler: Handler? = null
    private var cameraCallback: CameraManager.AvailabilityCallback? = null
    private var audioCallback: AudioManager.AudioRecordingCallback? = null

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val ht = HandlerThread("friday-mic-cam-watch").apply {
            isDaemon = true
            start()
        }
        val handler = Handler(ht.looper)
        watchThread = ht
        watchHandler = handler

        runCatching {
            val cm = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            val camCb = object : CameraManager.AvailabilityCallback() {
                override fun onCameraUnavailable(cameraId: String) {
                    val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    if (pm?.isInteractive != false) return
                    if (FridayMediaLease.isCameraHeldOrRecent()) return
                    if (isCallActive(appContext)) return

                    // Brief 350ms settle check to rule out display-sleep transitions
                    handler.postDelayed({
                        val pm2 = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                        if (pm2?.isInteractive == false &&
                            !FridayMediaLease.isCameraHeldOrRecent() &&
                            !isCallActive(appContext)
                        ) {
                            logSensorEvent(
                                context = appContext,
                                isCamera = true,
                                title = "Screen-off camera access (ID $cameraId)",
                                details = "External app opened camera while screen was OFF outside F.R.I.D.A.Y. (camera screen_off)",
                                signalType = "camera screen_off"
                            )
                        }
                    }, 350L)
                }
            }
            cm?.registerAvailabilityCallback(camCb, handler)
            cameraCallback = camCb
        }

        runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val recCb = object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                    val currentCount = countSuspiciousConfigs(configs.orEmpty())
                    if (!shouldFlagMic(currentCount, appContext)) return

                    // Wait 1.2s and re-verify sustained external recording with screen still OFF
                    handler.postDelayed({
                        val live = runCatching { am?.activeRecordingConfigurations.orEmpty() }.getOrDefault(emptyList())
                        val verifiedCount = countSuspiciousConfigs(live)
                        if (shouldFlagMic(verifiedCount, appContext)) {
                            logSensorEvent(
                                context = appContext,
                                isCamera = false,
                                title = "Screen-off microphone recording",
                                details = "Detected $verifiedCount active external mic stream(s) while screen was OFF (microphone silent_mic screen_off)",
                                signalType = "microphone silent_mic screen_off"
                            )
                        }
                    }, 1_200L)
                }
            }
            am?.registerAudioRecordingCallback(recCb, handler)
            audioCallback = recCb
        }
    }

    fun stop(context: Context) {
        if (!started.compareAndSet(true, false)) return
        val appContext = context.applicationContext
        cameraCallback?.let { cb ->
            runCatching {
                val cm = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                cm?.unregisterAvailabilityCallback(cb)
            }
        }
        audioCallback?.let { cb ->
            runCatching {
                val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.unregisterAudioRecordingCallback(cb)
            }
        }
        cameraCallback = null
        audioCallback = null
        watchHandler?.removeCallbacksAndMessages(null)
        runCatching { watchThread?.quitSafely() }
        watchThread = null
        watchHandler = null
    }

    private fun countSuspiciousConfigs(configs: List<AudioRecordingConfiguration>): Int {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
            return configs.size
        }
        return configs.count { cfg ->
            val src = cfg.clientAudioSource
            src != MediaRecorder.AudioSource.VOICE_CALL &&
                src != MediaRecorder.AudioSource.VOICE_DOWNLINK &&
                src != MediaRecorder.AudioSource.VOICE_UPLINK &&
                src != MediaRecorder.AudioSource.REMOTE_SUBMIX
        }
    }

    private fun shouldFlagMic(observedExternalCount: Int, context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        if (pm.isInteractive) return false
        if (FridayMediaLease.isMicRecentGrace()) return false
        if (isCallActive(context)) return false
        return evaluateMicAnomaly(observedExternalCount, FridayMediaLease.expectedMicCount(), screenOff = true)
    }

    private fun isCallActive(context: Context): Boolean = runCatching {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        @Suppress("DEPRECATION")
        tm != null && tm.callState != TelephonyManager.CALL_STATE_IDLE
    }.getOrDefault(false)

    private fun logSensorEvent(
        context: Context,
        isCamera: Boolean,
        title: String,
        details: String,
        signalType: String
    ) {
        val now = System.currentTimeMillis()
        val ref = if (isCamera) lastCamAlertMs else lastMicAlertMs
        val prev = ref.get()
        if (now - prev < COOLDOWN_MS) return
        if (!ref.compareAndSet(prev, now)) return

        SecurityDatabase.getInstance(context).dao.insertLog(
            SecurityLogEntity(
                timestamp = now,
                category = SecurityCategory.PERMISSION,
                severity = SecuritySeverity.HIGH,
                title = title,
                details = details,
                isResolved = false
            )
        )
        runCatching { SecurityViewModel.getInstance(context).recomputeScore() }
        CyberBrainRuntime.refreshTrustAndCorrelateAsync(
            context = context,
            extraSignalType = signalType,
            extraDetail = details,
            extraSeverity = SecuritySeverity.HIGH
        )
    }

    /** Pure-Kotlin mic stream delta evaluator safe for JVM unit tests. */
    fun evaluateMicAnomaly(observedCount: Int, expectedFridayMicCount: Int, screenOff: Boolean): Boolean {
        return screenOff && observedCount > expectedFridayMicCount.coerceAtLeast(0)
    }
}
