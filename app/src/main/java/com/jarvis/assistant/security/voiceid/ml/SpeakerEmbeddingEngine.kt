package com.jarvis.assistant.security.voiceid.ml

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Lightweight 100% offline speaker embedding engine (zero extra native ONNX runtime bloat).
 * - Captures 16 kHz mono PCM16 audio via AudioRecord (never writes raw .wav files to disk).
 * - Performs RMS/SNR volume quality checks and energy-based silence trimming (VAD).
 * - Computes a 32-dim L2-normalized acoustic spectral-band / pitch / ZCR embedding vector.
 * - Exposes a clean centroid averaging helper for 4-sample voice enrollment.
 */
object SpeakerEmbeddingEngine {

    const val SAMPLE_RATE_HZ = 16_000
    const val EMBEDDING_DIM = 32

    data class SampleQuality(
        val ok: Boolean,
        val rms: Float,
        val activeRatio: Float,
        val message: String
    )

    @SuppressLint("MissingPermission")
    suspend fun recordSamplePcm(
        context: Context,
        durationMs: Long = 2_500L
    ): Result<ShortArray> = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return@withContext Result.failure(SecurityException("Microphone permission required for Voice ID."))
        }
        val targetSamples = ((SAMPLE_RATE_HZ * durationMs) / 1000L).toInt().coerceIn(8_000, 80_000)
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4_096)

        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        }.getOrElse {
            return@withContext Result.failure(it)
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            return@withContext Result.failure(IllegalStateException("AudioRecord failed to initialize."))
        }

        val out = ShortArray(targetSamples)
        var offset = 0
        com.jarvis.assistant.security.telemetry.FridayMediaLease.acquireMic()
        try {
            recorder.startRecording()
            val chunk = ShortArray(1_024)
            val deadline = System.currentTimeMillis() + durationMs + 1_200L
            while (offset < targetSamples && System.currentTimeMillis() < deadline) {
                val read = recorder.read(chunk, 0, minOf(chunk.size, targetSamples - offset))
                if (read > 0) {
                    System.arraycopy(chunk, 0, out, offset, read)
                    offset += read
                }
            }
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseMic()
        }
        val actual = if (offset < out.size) out.copyOf(offset) else out
        Result.success(actual)
    }

    /** Pure SNR/volume check safe for JVM unit tests. */
    fun checkQuality(pcm: ShortArray): SampleQuality {
        if (pcm.size < 4_000) {
            return SampleQuality(false, 0f, 0f, "Sample bahut chhota tha — thoda lamba boliye.")
        }
        var sumSq = 0.0
        var active = 0
        val frameSize = 320
        var frames = 0
        var i = 0
        while (i + frameSize <= pcm.size) {
            var fSum = 0.0
            for (j in i until i + frameSize) {
                val v = pcm[j] / 32768.0
                fSum += v * v
            }
            val fRms = sqrt(fSum / frameSize)
            if (fRms > 0.015) active++
            sumSq += fSum
            frames++
            i += frameSize
        }
        val rms = sqrt(sumSq / pcm.size.coerceAtLeast(1)).toFloat()
        val activeRatio = if (frames == 0) 0f else active.toFloat() / frames.toFloat()
        return when {
            rms < 0.012f || activeRatio < 0.10f ->
                SampleQuality(false, rms, activeRatio, "Aawaz bahut dheemi thi — thoda tez boliye.")
            rms > 0.55f ->
                SampleQuality(false, rms, activeRatio, "Bahut shor ya distortion tha — quiet jagah par boliye.")
            else -> SampleQuality(true, rms, activeRatio, "Sample clear hai.")
        }
    }

    /** Energy-based silence trimmer (VAD) returning voiced segments only. */
    fun trimSilence(pcm: ShortArray, frameSize: Int = 320, threshold: Double = 0.012): ShortArray {
        val voiced = ArrayList<Short>(pcm.size)
        var i = 0
        while (i + frameSize <= pcm.size) {
            var sumSq = 0.0
            for (j in i until i + frameSize) {
                val v = pcm[j] / 32768.0
                sumSq += v * v
            }
            if (sqrt(sumSq / frameSize) >= threshold) {
                for (j in i until i + frameSize) voiced.add(pcm[j])
            }
            i += frameSize
        }
        return if (voiced.size >= 1_600) voiced.toShortArray() else pcm
    }

    /**
     * Pure-Kotlin 32-dim L2-normalized acoustic embedding combining Goertzel band energies,
     * zero-crossing rate statistics, short-time RMS distribution, and spectral tilt.
     */
    fun extractEmbedding(rawPcm: ShortArray): FloatArray {
        val pcm = trimSilence(rawPcm)
        val vec = FloatArray(EMBEDDING_DIM)
        if (pcm.isEmpty()) return vec

        // 24 log-spaced voice frequency bands (100 Hz .. 4000 Hz) via lightweight Goertzel power
        val freqs = FloatArray(24) { idx ->
            (100.0 * Math.pow(40.0, idx / 23.0)).toFloat()
        }
        val windowLen = minOf(pcm.size, 8_000)
        val start = ((pcm.size - windowLen) / 2).coerceAtLeast(0)
        val sample = DoubleArray(windowLen) { i ->
            val hann = 0.5 - 0.5 * cos(2.0 * PI * i / (windowLen - 1).coerceAtLeast(1))
            (pcm[start + i] / 32768.0) * hann
        }

        freqs.forEachIndexed { idx, freq ->
            val k = (0.5 + (windowLen * freq) / SAMPLE_RATE_HZ).toInt().coerceAtLeast(1)
            val w = 2.0 * PI * k / windowLen
            val coeff = 2.0 * cos(w)
            var q1 = 0.0
            var q2 = 0.0
            for (s in sample) {
                val q0 = coeff * q1 - q2 + s
                q2 = q1
                q1 = q0
            }
            val power = (q1 * q1 + q2 * q2 - q1 * q2 * coeff).coerceAtLeast(1e-12)
            vec[idx] = ln(1.0 + sqrt(power)).toFloat()
        }

        // Frame-level ZCR & energy stats (dims 24..31)
        val frame = 320
        var zcrSum = 0.0
        var zcrSq = 0.0
        var rmsSum = 0.0
        var rmsMax = 0.0
        var count = 0
        var pos = 0
        while (pos + frame <= pcm.size) {
            var zc = 0
            var e = 0.0
            for (j in pos + 1 until pos + frame) {
                val prev = pcm[j - 1]
                val cur = pcm[j]
                if ((prev >= 0 && cur < 0) || (prev < 0 && cur >= 0)) zc++
                val v = cur / 32768.0
                e += v * v
            }
            val zcr = zc.toDouble() / frame
            val r = sqrt(e / frame)
            zcrSum += zcr
            zcrSq += zcr * zcr
            rmsSum += r
            if (r > rmsMax) rmsMax = r
            count++
            pos += frame
        }
        val n = count.coerceAtLeast(1)
        val zcrMean = zcrSum / n
        val zcrVar = (zcrSq / n - zcrMean * zcrMean).coerceAtLeast(0.0)
        val rmsMean = rmsSum / n
        vec[24] = (zcrMean * 4.0).toFloat()
        vec[25] = (sqrt(zcrVar) * 6.0).toFloat()
        vec[26] = (rmsMean * 5.0).toFloat()
        vec[27] = (rmsMax * 3.0).toFloat()
        vec[28] = (vec.slice(0..5).average()).toFloat()
        vec[29] = (vec.slice(6..13).average()).toFloat()
        vec[30] = (vec.slice(14..23).average()).toFloat()
        vec[31] = (abs(vec[28] - vec[30]))

        return l2Normalize(vec)
    }

    /** Computes the L2-normalized centroid (average) vector across multiple enrollment samples. */
    fun computeCentroid(embeddings: List<FloatArray>): FloatArray {
        if (embeddings.isEmpty()) return FloatArray(EMBEDDING_DIM)
        val dim = embeddings.first().size
        val sum = FloatArray(dim)
        embeddings.forEach { vec ->
            for (i in 0 until minOf(dim, vec.size)) {
                sum[i] += vec[i]
            }
        }
        for (i in 0 until dim) sum[i] /= embeddings.size.toFloat()
        return l2Normalize(sum)
    }

    fun l2Normalize(vec: FloatArray): FloatArray {
        var sq = 0.0
        for (v in vec) sq += v * v
        val norm = sqrt(sq).toFloat()
        if (norm <= 1e-8f) return vec.copyOf()
        return FloatArray(vec.size) { i -> vec[i] / norm }
    }
}
