package com.jarvis.assistant.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telecom.TelecomManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.R
import java.util.Locale

/**
 * Lightweight offline caller-name announcer + optional hands-free Voice Answer/Reject
 * backed by built-in Android TextToSpeech, SpeechRecognizer, and TelecomManager (0 KB bloat).
 * - Respects Silent/Vibrate mode (speaks on silent ONLY when Bluetooth earbuds/headset/car is connected).
 * - After announcing, optionally listens ~6s for "uthao/answer" or "kaato/reject" or "chup/silent".
 * - Stops immediately on OFFHOOK (answered) or IDLE (ended/declined) and auto-shuts down safely.
 */
class CallAnnounceService : Service(), TextToSpeech.OnInitListener {

    enum class CallVoiceAction { ANSWER, REJECT, SILENCE, NONE }

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var pendingText: String? = null
    private var voiceAnswerEnabled: Boolean = false
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var actionHandled = false

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val stopWatchdog = Runnable { stopCleanly() }
    private val listenTimeout = Runnable { stopCleanly() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action.orEmpty()
        if (action == ACTION_STOP_ANNOUNCE) {
            stopCleanly()
            return START_NOT_STICKY
        }

        ensureChannel()
        val callerName = intent?.getStringExtra(EXTRA_CALLER_NAME).orEmpty()
        val notif = buildSilentNotification(callerName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        val isVip = intent?.getBooleanExtra(EXTRA_IS_VIP, false) ?: false
        val language = intent?.getStringExtra(EXTRA_LANGUAGE).orEmpty()
        voiceAnswerEnabled = intent?.getBooleanExtra(EXTRA_VOICE_ANSWER, false) ?: false
        actionHandled = false

        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager = am
        val ringerNormal = am.ringerMode == AudioManager.RINGER_MODE_NORMAL
        val btConnected = isBluetoothAudioConnected(am)

        if (!ringerNormal && !btConnected) {
            stopCleanly()
            return START_NOT_STICKY
        }

        val canListenForAction = voiceAnswerEnabled &&
            hasPerm(Manifest.permission.RECORD_AUDIO) &&
            hasPerm(Manifest.permission.ANSWER_PHONE_CALLS)

        pendingText = formatAnnouncement(callerName, isVip, language, askVoiceAction = canListenForAction)

        mainHandler.removeCallbacks(stopWatchdog)
        mainHandler.postDelayed(stopWatchdog, if (canListenForAction) MAX_RUNTIME_WITH_LISTEN_MS else MAX_RUNTIME_MS)

        if (tts == null) {
            tts = TextToSpeech(applicationContext, this)
        } else {
            speakPending()
        }
        return START_NOT_STICKY
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            android.util.Log.w("CallAnnounce", "TTS init failed with status=$status")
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
        engine.setSpeechRate(1.03f)
        val btConnected = audioManager?.let { isBluetoothAudioConnected(it) } ?: false
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(if (btConnected) AudioAttributes.USAGE_ASSISTANT else AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                android.util.Log.d("CallAnnounce", "TTS started speaking")
            }
            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    val canListen = voiceAnswerEnabled &&
                        hasPerm(Manifest.permission.RECORD_AUDIO) &&
                        hasPerm(Manifest.permission.ANSWER_PHONE_CALLS) &&
                        !actionHandled
                    if (canListen) startVoiceDecisionListen() else stopCleanly()
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                android.util.Log.w("CallAnnounce", "TTS utterance error id=$utteranceId")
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
        val btConnected = audioManager?.let { isBluetoothAudioConnected(it) } ?: false
        val params = Bundle().apply {
            putInt(
                TextToSpeech.Engine.KEY_PARAM_STREAM,
                if (btConnected) AudioManager.STREAM_MUSIC else AudioManager.STREAM_RING
            )
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val res = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, UTTERANCE_ID)
        android.util.Log.d("CallAnnounce", "TTS speak queued res=$res stream=${if (btConnected) "MUSIC" else "RING"} text='$text'")
    }

    private fun startVoiceDecisionListen() {
        if (!SpeechRecognizer.isRecognitionAvailable(applicationContext)) {
            stopCleanly()
            return
        }
        runCatching {
            destroyRecognizer()
            val sr = SpeechRecognizer.createSpeechRecognizer(applicationContext)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    stopCleanly()
                }
                override fun onResults(results: Bundle?) {
                    handleRecognizerBundle(results, finalResult = true)
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    handleRecognizerBundle(partialResults, finalResult = false)
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            }
            mainHandler.removeCallbacks(listenTimeout)
            mainHandler.postDelayed(listenTimeout, LISTEN_WINDOW_MS)
            sr.startListening(intent)
        }.onFailure {
            stopCleanly()
        }
    }

    private fun handleRecognizerBundle(bundle: Bundle?, finalResult: Boolean) {
        if (actionHandled) return
        val candidates = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        for (text in candidates) {
            val action = parseVoiceCallAction(text)
            if (action != CallVoiceAction.NONE) {
                actionHandled = true
                executeCallAction(action)
                stopCleanly()
                return
            }
        }
        if (finalResult) stopCleanly()
    }

    @SuppressLint("MissingPermission")
    private fun executeCallAction(action: CallVoiceAction) {
        if (!hasPerm(Manifest.permission.ANSWER_PHONE_CALLS)) return
        val tm = getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return
        runCatching {
            when (action) {
                CallVoiceAction.ANSWER -> tm.acceptRingingCall()
                CallVoiceAction.REJECT -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        @Suppress("DEPRECATION")
                        tm.endCall()
                    }
                }
                CallVoiceAction.SILENCE, CallVoiceAction.NONE -> Unit
            }
        }
    }

    private fun hasPerm(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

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

    private fun destroyRecognizer() {
        mainHandler.removeCallbacks(listenTimeout)
        runCatching { speechRecognizer?.stopListening() }
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun stopCleanly() {
        mainHandler.removeCallbacks(stopWatchdog)
        destroyRecognizer()
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        abandonDuckFocus()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(stopWatchdog)
        destroyRecognizer()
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
        const val EXTRA_VOICE_ANSWER = "voice_answer"

        private const val CHANNEL_ID = "friday_call_announce_channel"
        private const val NOTIF_ID = 6105
        private const val UTTERANCE_ID = "friday_call_announce_utt"
        private const val MAX_RUNTIME_MS = 10_000L
        private const val MAX_RUNTIME_WITH_LISTEN_MS = 18_000L
        private const val LISTEN_WINDOW_MS = 6_000L

        /** Pure announcement formatter safe for JVM unit tests. */
        fun formatAnnouncement(
            callerName: String,
            isVip: Boolean,
            language: String = "auto",
            askVoiceAction: Boolean = false
        ): String {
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

            val base = when {
                isVip && englishOnly -> "Boss, VIP call from $clean."
                isVip -> "Boss, VIP call. $clean ka call aa raha hai."
                englishOnly -> "Boss, incoming call from $clean."
                else -> "Boss, $clean ka call aa raha hai."
            }
            if (!askVoiceAction) return base
            val question = if (englishOnly) " Answer or reject?" else " Uthana hai ya kaatna hai?"
            return base + question
        }

        /**
         * Pure Hinglish/Hindi/English/Gujarati voice intent parser for incoming call decisions.
         * Deliberately strict so vague background chatter returns [CallVoiceAction.NONE].
         */
        fun parseVoiceCallAction(transcript: String): CallVoiceAction {
            val lower = transcript.lowercase(Locale.US).trim()
            if (lower.isBlank()) return CallVoiceAction.NONE

            val answerWords = listOf(
                "uthao", "utha lo", "utha de", "utha", "answer", "pick up", "pickup",
                "accept", "receive", "haan", "han", "yes", "upado", "उठाओ", "आंसर"
            )
            val rejectWords = listOf(
                "kaato", "kaat do", "kaat de", "kat do", "kato", "cut", "decline",
                "reject", "disconnect", "nahi", "nahin", "no", "cancel", "end call",
                "muko", "काटो", "काट दो"
            )
            val silenceWords = listOf("chup", "silent", "mute", "quiet", "shant", "चुप")

            return when {
                rejectWords.any { matchesWord(lower, it) } -> CallVoiceAction.REJECT
                answerWords.any { matchesWord(lower, it) } -> CallVoiceAction.ANSWER
                silenceWords.any { matchesWord(lower, it) } -> CallVoiceAction.SILENCE
                else -> CallVoiceAction.NONE
            }
        }

        private fun matchesWord(haystack: String, phrase: String): Boolean {
            if (phrase.contains(' ')) return haystack.contains(phrase)
            return Regex("""(?:^|\s)${Regex.escape(phrase)}(?:$|\s|[.,!?])""").containsMatchIn(haystack)
        }
    }
}
