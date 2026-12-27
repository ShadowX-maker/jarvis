package com.jarvis.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.R
import java.util.Locale

/**
 * Lightweight offline caller-name announcer backed by built-in Android TextToSpeech (0 KB bloat).
 * - Respects Silent/Vibrate mode (speaks on silent ONLY when Bluetooth earbuds/headset/car is connected).
 * - Ducks ringtone briefly via transient audio focus while announcing.
 * - Stops immediately on OFFHOOK (answered) or IDLE (ended/declined) and auto-shuts down after <= 10s.
 */
class CallAnnounceService : Service(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var pendingText: String? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val stopWatchdog = Runnable { stopCleanly() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action.orEmpty()
        if (action == ACTION_STOP_ANNOUNCE) {
            stopCleanly()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notif = buildSilentNotification(intent?.getStringExtra(EXTRA_CALLER_NAME).orEmpty())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        val callerName = intent?.getStringExtra(EXTRA_CALLER_NAME).orEmpty()
        val isVip = intent?.getBooleanExtra(EXTRA_IS_VIP, false) ?: false
        val language = intent?.getStringExtra(EXTRA_LANGUAGE).orEmpty()

        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager = am
        val ringerNormal = am.ringerMode == AudioManager.RINGER_MODE_NORMAL
        val btConnected = isBluetoothAudioConnected(am)

        if (!ringerNormal && !btConnected) {
            // Respect Silent/Vibrate when no Bluetooth headset/earbuds/car audio is active.
            stopCleanly()
            return START_NOT_STICKY
        }

        val text = formatAnnouncement(callerName, isVip, language)
        pendingText = text

        mainHandler.removeCallbacks(stopWatchdog)
        mainHandler.postDelayed(stopWatchdog, MAX_RUNTIME_MS)

        if (tts == null) {
            tts = TextToSpeech(applicationContext, this)
        } else {
            speakPending()
        }
        return START_NOT_STICKY
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            stopCleanly()
            return
        }
        val engine = tts ?: run {
            stopCleanly()
            return
        }
        val langResult = engine.setLanguage(Locale("en", "IN"))
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.language = Locale.US
        }
        engine.setSpeechRate(1.02f)
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                mainHandler.post { stopCleanly() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post { stopCleanly() }
            }
        })
        speakPending()
    }

    private fun speakPending() {
        val text = pendingText ?: run {
            stopCleanly()
            return
        }
        pendingText = null
        requestTransientDuckFocus()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
    }

    private fun requestTransientDuckFocus() {
        val am = audioManager ?: return
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { }
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        }
    }

    private fun abandonDuckFocus() {
        val am = audioManager ?: return
        val req = focusRequest ?: return
        runCatching { am.abandonAudioFocusRequest(req) }
        focusRequest = null
    }

    private fun stopCleanly() {
        mainHandler.removeCallbacks(stopWatchdog)
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        abandonDuckFocus()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(stopWatchdog)
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        abandonDuckFocus()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun isBluetoothAudioConnected(am: AudioManager): Boolean = runCatching {
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        devices.any { d ->
            d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && d.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
    }.getOrDefault(false)

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Friday Call Announcer",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setShowBadge(false)
                    setSound(null, null)
                }
            )
        }
    }

    private fun buildSilentNotification(caller: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Incoming Call")
            .setContentText(if (caller.isNotBlank()) "Announcing $caller" else "Announcing caller")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    companion object {
        const val ACTION_START_ANNOUNCE = "com.jarvis.assistant.CALL_ANNOUNCE_START"
        const val ACTION_STOP_ANNOUNCE = "com.jarvis.assistant.CALL_ANNOUNCE_STOP"
        const val EXTRA_CALLER_NAME = "caller_name"
        const val EXTRA_IS_VIP = "is_vip"
        const val EXTRA_LANGUAGE = "language"

        private const val CHANNEL_ID = "friday_call_announce_channel"
        private const val NOTIF_ID = 6105
        private const val UTTERANCE_ID = "friday_call_announce_utt"
        private const val MAX_RUNTIME_MS = 10_000L

        /** Pure announcement formatter safe for JVM unit tests. */
        fun formatAnnouncement(callerName: String, isVip: Boolean, language: String = "auto"): String {
            val raw = callerName.trim()
            val clean = if (raw.isBlank()) {
                "Unknown caller"
            } else if (raw.all { it.isDigit() || it == '+' || it == '-' || it == ' ' }) {
                "unknown number ending in ${raw.filter(Char::isDigit).takeLast(4).toCharArray().joinToString(" ")}"
            } else {
                raw
            }
            val englishOnly = language.trim().equals("en", ignoreCase = true) ||
                language.trim().equals("english", ignoreCase = true)

            return when {
                isVip && englishOnly -> "Boss, VIP call from $clean."
                isVip -> "Boss, VIP call. $clean ka call aa raha hai."
                englishOnly -> "Boss, incoming call from $clean."
                else -> "Boss, $clean ka call aa raha hai."
            }
        }
    }
}
