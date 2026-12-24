package com.jarvis.assistant.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * Plays subtle synthetic sound cues for session connect, wake word, task done, cancel, and error.
 */
object ChimePlayer {

    private const val SAMPLE_RATE = 24_000

    @Volatile
    var enabled: Boolean = true

    fun playConnectChime() {
        playSequence(
            listOf(
                Tone(freqHz = 587.33, durationMs = 70, gain = 0.14),
                Tone(freqHz = 880.0, durationMs = 95, gain = 0.14)
            ),
            gapMs = 25
        )
    }

    fun playWakeChime() {
        playSequence(
            listOf(Tone(freqHz = 740.0, durationMs = 65, gain = 0.12)),
            gapMs = 0
        )
    }

    fun playDoneChime() {
        playSequence(
            listOf(
                Tone(freqHz = 659.25, durationMs = 60, gain = 0.11),
                Tone(freqHz = 987.77, durationMs = 90, gain = 0.12)
            ),
            gapMs = 20
        )
    }

    fun playCancelChime() {
        playSequence(
            listOf(Tone(freqHz = 440.0, durationMs = 75, gain = 0.10)),
            gapMs = 0
        )
    }

    fun playErrorChime() {
        playSequence(
            listOf(
                Tone(freqHz = 392.0, durationMs = 80, gain = 0.12),
                Tone(freqHz = 293.66, durationMs = 110, gain = 0.12)
            ),
            gapMs = 30
        )
    }

    private data class Tone(val freqHz: Double, val durationMs: Int, val gain: Double)

    private fun playSequence(tones: List<Tone>, gapMs: Int) {
        if (!enabled || tones.isEmpty()) return
        Thread({
            val gap = if (gapMs > 0) ByteArray((SAMPLE_RATE * gapMs) / 1000 * 2) else ByteArray(0)
            var totalBytes = 0
            val parts = ArrayList<ByteArray>(tones.size * 2)
            tones.forEachIndexed { idx, tone ->
                if (idx > 0 && gap.isNotEmpty()) {
                    parts.add(gap)
                    totalBytes += gap.size
                }
                val bytes = renderTone(tone.freqHz, tone.durationMs, tone.gain)
                parts.add(bytes)
                totalBytes += bytes.size
            }

            val pcm = ByteArray(totalBytes)
            var offset = 0
            for (part in parts) {
                System.arraycopy(part, 0, pcm, offset, part.size)
                offset += part.size
            }

            val totalMs = tones.sumOf { it.durationMs } + (tones.size - 1).coerceAtLeast(0) * gapMs + 60
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val format = AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(pcm.size)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            }.getOrNull() ?: return@Thread

            runCatching {
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(totalMs.toLong())
                track.stop()
                track.release()
            }
        }, "JarvisChime").start()
    }

    private fun renderTone(freqHz: Double, durationMs: Int, gain: Double): ByteArray {
        val sampleCount = (SAMPLE_RATE * durationMs) / 1000
        val out = ByteArray(sampleCount * 2)
        val fadeSamples = (sampleCount * 0.2).toInt().coerceAtLeast(1)

        for (i in 0 until sampleCount) {
            val env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i > sampleCount - fadeSamples -> (sampleCount - i).toDouble() / fadeSamples
                else -> 1.0
            }
            val value = sin(2.0 * PI * freqHz * i / SAMPLE_RATE) * gain * env
            val s = (value * 32767.0).toInt().coerceIn(-32768, 32767)
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return out
    }
}
