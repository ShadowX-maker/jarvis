package com.jarvis.assistant.security.sentry

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Overrides Silent/Vibrate using AudioAttributes.USAGE_ALARM to emit a crisp warning siren
 * and optional spoken TTS warning ("Warning! Yeh Boss ka phone hai. Turant neeche rakh do!").
 */
class SentryAlarmPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var alarmJob: Job? = null
    private var previousAlarmVolume: Int? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    fun playAlert(volumePct: Int, voiceWarningEnabled: Boolean) {
        stop()
        boostAlarmVolume(volumePct)

        if (voiceWarningEnabled) {
            speakWarning()
        }

        alarmJob = scope.launch {
            val sampleRate = 22_050
            val chunkSamples = sampleRate / 2 // 0.5s sweep
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val bufBytes = AudioTrack.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(chunkSamples * 2)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            val pcm = ShortArray(chunkSamples)
            var highTone = true
            try {
                track.play()
                // Repeat alternating warning siren for up to ~20s or until disarmed
                repeat(28) {
                    if (!isActive) return@launch
                    val freq = if (highTone) 1_180.0 else 760.0
                    highTone = !highTone
                    for (i in 0 until chunkSamples) {
                        val s = sin(2.0 * PI * freq * i / sampleRate)
                        pcm[i] = (s * 24_000.0).toInt().toShort()
                    }
                    track.write(pcm, 0, pcm.size)
                    delay(80L)
                }
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
                restoreAlarmVolume()
            }
        }
    }

    fun speakMessage(text: String) {
        val engine = tts
        if (engine != null && ttsReady) {
            dispatchSpeak(engine, text)
            return
        }
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    val loc = Locale("en", "IN")
                    tts?.language = loc
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    tts?.let { dispatchSpeak(it, text) }
                }
            }
        }
    }

    private fun speakWarning() {
        speakMessage("Warning! Yeh Boss ka phone hai. Turant neeche rakh do!")
    }

    private fun dispatchSpeak(engine: TextToSpeech, text: String) {
        runCatching {
            val params = Bundle().apply {
                putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_ALARM)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, "friday_sentry_warn")
            } else {
                @Suppress("DEPRECATION")
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null)
            }
        }
    }

    private fun boostAlarmVolume(volumePct: Int) {
        runCatching {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            if (previousAlarmVolume == null) previousAlarmVolume = curVol
            val target = ((volumePct.coerceIn(10, 100) / 100f) * maxVol).toInt().coerceIn(1, maxVol)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
        }
    }

    private fun restoreAlarmVolume() {
        previousAlarmVolume?.let { prev ->
            runCatching {
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, prev, 0)
            }
            previousAlarmVolume = null
        }
    }

    fun stop() {
        alarmJob?.cancel()
        alarmJob = null
        runCatching { tts?.stop() }
        restoreAlarmVolume()
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }
}
