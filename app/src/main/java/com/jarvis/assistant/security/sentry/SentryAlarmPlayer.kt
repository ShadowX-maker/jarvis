package com.jarvis.assistant.security.sentry

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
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
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.sin

/**
 * Plays Friday's OWN cached voice clips (from SentryVoiceCache) over AudioAttributes.USAGE_ALARM
 * so alerts override Silent/Vibrate without robotic overlap. Sequences voice warning FIRST, then
 * alternating siren pulses. Falls back gracefully to native Android TTS only if uncached/offline.
 */
class SentryAlarmPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var alarmJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var previousAlarmVolume: Int? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    fun playAlert(volumePct: Int, voiceWarningEnabled: Boolean) {
        stop()
        boostAlarmVolume(volumePct)

        alarmJob = scope.launch {
            try {
                // Step 1: Speak Friday's OWN warning cleanly FIRST (no harsh siren overlap)
                if (voiceWarningEnabled) {
                    val cached = SentryVoiceCache.getCachedClip(appContext, SentryVoiceCache.ClipKey.WARN)
                    if (cached != null) {
                        playWavFileAwait(cached)
                    } else {
                        speakFallbackTts("Warning! Yeh Boss ka phone hai. Turant neeche rakh do!")
                        delay(2_600L)
                    }
                    if (!isActive) return@launch
                }

                // Step 2: Emit alternating siren sweep pulses, repeating voice warning periodically
                val sampleRate = 22_050
                val chunkSamples = sampleRate / 2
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
                    repeat(20) { cycle ->
                        if (!isActive) return@launch
                        if (voiceWarningEnabled && cycle > 0 && cycle % 6 == 0) {
                            val clip = SentryVoiceCache.getCachedClip(appContext, SentryVoiceCache.ClipKey.WARN)
                            if (clip != null) {
                                runCatching { track.pause() }
                                playWavFileAwait(clip)
                                if (!isActive) return@launch
                                runCatching { track.play() }
                            }
                        }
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
                }
            } finally {
                restoreAlarmVolume()
            }
        }
    }

    /**
     * Plays a cached Friday voice clip if available; otherwise falls back cleanly to Android TTS.
     */
    fun speakClipOrFallback(clip: SentryVoiceCache.ClipKey, fallbackText: String) {
        val file = SentryVoiceCache.getCachedClip(appContext, clip)
        if (file != null) {
            scope.launch {
                playWavFileAwait(file)
            }
        } else {
            speakFallbackTts(fallbackText)
        }
    }

    fun speakMessage(text: String) = speakFallbackTts(text)

    private suspend fun playWavFileAwait(file: File): Boolean = suspendCancellableCoroutine { cont ->
        val mp = MediaPlayer()
        mediaPlayer = mp
        fun finish(ok: Boolean) {
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
            if (mediaPlayer === mp) mediaPlayer = null
            if (cont.isActive) cont.resume(ok)
        }
        cont.invokeOnCancellation { finish(false) }

        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { finish(true) }
            mp.setOnErrorListener { _, _, _ ->
                finish(false)
                true
            }
            mp.prepare()
            mp.start()
        }.onFailure {
            finish(false)
        }
    }

    private fun speakFallbackTts(text: String) {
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
        runCatching {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        mediaPlayer = null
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
