package com.jarvis.assistant.voice.accuracy

import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor

/**
 * Hardware-backed audio pre-processor attaching NoiseSuppressor and AcousticEchoCanceler
 * to an AudioRecord session ID whenever supported by the device DSP.
 */
class AudioPreProcessor {

    private var noiseSuppressor: NoiseSuppressor? = null
    private var echoCanceler: AcousticEchoCanceler? = null

    data class EffectStatus(
        val noiseSuppressionEnabled: Boolean,
        val echoCancellationEnabled: Boolean
    )

    fun attachToSession(audioSessionId: Int): EffectStatus {
        release()
        if (audioSessionId <= 0) return EffectStatus(false, false)

        val nsOk = runCatching {
            if (NoiseSuppressor.isAvailable()) {
                val ns = NoiseSuppressor.create(audioSessionId)
                if (ns != null) {
                    ns.enabled = true
                    noiseSuppressor = ns
                    ns.enabled
                } else false
            } else false
        }.getOrDefault(false)

        val aecOk = runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                val aec = AcousticEchoCanceler.create(audioSessionId)
                if (aec != null) {
                    aec.enabled = true
                    echoCanceler = aec
                    aec.enabled
                } else false
            } else false
        }.getOrDefault(false)

        return EffectStatus(nsOk, aecOk)
    }

    fun release() {
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
    }
}
