package com.jarvis.assistant.wake

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import com.google.gson.JsonParser
import com.jarvis.assistant.data.JarvisConstants
import org.vosk.Model
import org.vosk.Recognizer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Offline wake-word listener using Vosk constrained grammar on a custom 16 kHz AudioRecord.
 * Upgraded with hardware NoiseSuppressor + AutomaticGainControl, RMS silence filter,
 * smart multi-word partialResult wake detection, and 2.5s PCM16 ring buffer for live Voice ID.
 */
class WakeWordEngine(private val context: Context) {

    private val running = AtomicBoolean(false)
    private val micLeaseHeld = AtomicBoolean(false)
    private val lock = Any()

    private var recordThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var recognizer: Recognizer? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var gainControl: AutomaticGainControl? = null

    @Volatile
    private var lastTriggerMs: Long = 0L

    fun start(onWakeDetected: () -> Unit, onError: (String) -> Unit): Boolean {
        synchronized(lock) {
            if (running.get()) return true

            val model: Model = try {
                VoskModelLoader.loadOrGet(context)
            } catch (_: Throwable) {
                onError("wake model failed")
                return false
            }

            val grammar = """["hey friday","ok friday","friday","a friday","[unk]"]"""
            val rec = try {
                Recognizer(model, SAMPLE_RATE.toFloat(), grammar)
            } catch (_: Throwable) {
                onError("wake init failed")
                return false
            }

            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                runCatching { rec.close() }
                onError("mic unavailable")
                return false
            }
            val bufferSize = maxOf(minBuf, READ_BYTES * 4)

            val record = openAndStartRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, bufferSize)
                ?: openAndStartRecord(MediaRecorder.AudioSource.MIC, bufferSize)

            if (record == null) {
                runCatching { rec.close() }
                onError("wake mic failed")
                return false
            }

            enableAudioEffects(record.audioSessionId)
            recognizer = rec
            audioRecord = record
            running.set(true)
            if (micLeaseHeld.compareAndSet(false, true)) {
                com.jarvis.assistant.security.telemetry.FridayMediaLease.acquireMic()
            }

            val multiWordPhrases = JarvisConstants.WAKE_PHRASES.filter { it.contains(' ') }
            val wakePhraseSet = JarvisConstants.WAKE_PHRASES.toHashSet()

            val thread = Thread({
                val buffer = ByteArray(READ_BYTES)
                val ringBytes = ByteArray(RING_BUFFER_BYTES)
                var ringWrite = 0
                var ringFilled = 0
                while (running.get()) {
                    val read = record.read(buffer, 0, buffer.size)
                    if (read <= 0) {
                        if (running.get()) Thread.sleep(10)
                        continue
                    }
                    // Fast bulk wrap-around copy into rolling 2.5s PCM16 ring buffer
                    val firstPart = minOf(read, ringBytes.size - ringWrite)
                    System.arraycopy(buffer, 0, ringBytes, ringWrite, firstPart)
                    val remaining = read - firstPart
                    if (remaining > 0) {
                        System.arraycopy(buffer, firstPart, ringBytes, 0, remaining)
                    }
                    ringWrite = (ringWrite + read) % ringBytes.size
                    ringFilled = minOf(ringFilled + read, ringBytes.size)

                    // Sqrt-free energy check (skips dead silence cleanly)
                    if (computeMeanSquare(buffer, read) < SILENCE_MEAN_SQ_FLOOR) {
                        continue
                    }

                    val now = System.currentTimeMillis()
                    val acceptedFinal = rec.acceptWaveForm(buffer, read)
                    val matched = if (acceptedFinal) {
                        val text = extractField(rec.result, "text")
                        text in wakePhraseSet
                    } else {
                        // Smart partial match strictly on multi-word phrases so continuous speech never misses
                        val partial = extractField(rec.partialResult, "partial")
                        partial.contains(' ') && multiWordPhrases.any { phrase ->
                            partial == phrase || partial.endsWith(" $phrase")
                        }
                    }

                    if (matched && (now - lastTriggerMs) > WAKE_COOLDOWN_MS) {
                        lastTriggerMs = now
                        val pcm = extractRingPcm16(ringBytes, ringWrite, ringFilled)
                        runCatching {
                            com.jarvis.assistant.security.voiceid.ml.ActiveSpeakerGate
                                .verifyAndRecordPcm(context, pcm)
                        }
                        running.set(false)
                        onWakeDetected()
                        break
                    }
                }
            }, "JarvisWakeWord")
            recordThread = thread
            thread.start()
            return true
        }
    }

    /**
     * Synchronously stops and releases AudioRecord, effects, and Recognizer before returning.
     */
    fun stopSync() {
        val threadToJoin: Thread?
        synchronized(lock) {
            running.set(false)
            runCatching { audioRecord?.stop() }
            threadToJoin = recordThread
            recordThread = null
        }

        if (threadToJoin != null && threadToJoin != Thread.currentThread()) {
            runCatching { threadToJoin.join(1000) }
        }

        synchronized(lock) {
            runCatching { noiseSuppressor?.release() }
            noiseSuppressor = null
            runCatching { gainControl?.release() }
            gainControl = null
            runCatching { audioRecord?.release() }
            audioRecord = null
            runCatching { recognizer?.close() }
            recognizer = null
            if (micLeaseHeld.compareAndSet(true, false)) {
                com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseMic()
            }
        }
    }

    fun isRunning(): Boolean = running.get()

    private fun enableAudioEffects(sessionId: Int) {
        if (NoiseSuppressor.isAvailable()) {
            runCatching {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
        }
        if (AutomaticGainControl.isAvailable()) {
            runCatching {
                gainControl = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openAndStartRecord(source: Int, bufferSize: Int): AudioRecord? {
        val candidate = runCatching {
            AudioRecord(
                source,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        }.getOrNull() ?: return null

        if (candidate.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { candidate.release() }
            return null
        }

        val started = runCatching {
            candidate.startRecording()
            candidate.recordingState == AudioRecord.RECORDSTATE_RECORDING
        }.getOrDefault(false)

        if (!started) {
            runCatching { candidate.stop() }
            runCatching { candidate.release() }
            return null
        }
        return candidate
    }

    private fun computeMeanSquare(pcm: ByteArray, length: Int): Double {
        val samples = length ushr 1
        if (samples <= 0) return 0.0
        var sumSq = 0.0
        var i = 0
        while (i + 1 < length) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val s = ((hi shl 8) or lo).toShort().toDouble()
            sumSq += s * s
            i += 2
        }
        return sumSq / samples
    }

    private fun extractField(jsonResult: String?, key: String): String {
        if (jsonResult.isNullOrBlank()) return ""
        return runCatching {
            JsonParser.parseString(jsonResult).asJsonObject
                .get(key)?.asString?.trim()?.lowercase().orEmpty()
        }.getOrDefault("")
    }

    private fun extractRingPcm16(ring: ByteArray, writePos: Int, filled: Int): ShortArray {
        val sampleCount = filled ushr 1
        val out = ShortArray(sampleCount)
        val size = ring.size
        var pos = if (filled == size) writePos else 0
        for (i in 0 until sampleCount) {
            val lo = ring[pos].toInt() and 0xFF
            val next = if (pos + 1 == size) 0 else pos + 1
            val hi = ring[next].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
            pos = if (next + 1 == size) 0 else next + 1
        }
        return out
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val READ_BYTES = 3200 // 100 ms @ 16 kHz mono 16-bit
        private const val RING_BUFFER_BYTES = 80_000 // 2.5 s @ 16 kHz mono 16-bit
        private const val WAKE_COOLDOWN_MS = 2_000L
        private const val SILENCE_MEAN_SQ_FLOOR = 65.0 * 65.0
    }
}
