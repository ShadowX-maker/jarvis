package com.jarvis.assistant.security.voiceid.ml

import kotlin.math.sqrt

/**
 * Adaptive Voice ID v2: rolling local L2-normalized embedding refinement.
 * Updates an enrolled OWNER centroid gently using exponential moving average (EMA)
 * strictly on high-confidence verified utterances (handles cold/hoarse voice & ambient drift)
 * with zero extra APK bloat or cloud calls.
 */
object AdaptiveVoiceProfileRefiner {

    const val DEFAULT_MIN_CONFIDENCE = 0.84f
    const val DEFAULT_LEARNING_RATE = 0.08f // conservative drift protection

    /**
     * Blend [newSample] into [currentCentroid] using EMA and re-normalize to unit L2 length.
     * Returns `null` if verification confidence is below [minConfidence] or dimensions mismatch.
     */
    fun refineCentroid(
        currentCentroid: FloatArray,
        newSample: FloatArray,
        confidence: Float,
        minConfidence: Float = DEFAULT_MIN_CONFIDENCE,
        alpha: Float = DEFAULT_LEARNING_RATE
    ): FloatArray? {
        if (confidence < minConfidence) return null
        if (currentCentroid.isEmpty() || currentCentroid.size != newSample.size) return null

        val clampedAlpha = alpha.coerceIn(0.01f, 0.25f)
        val keep = 1f - clampedAlpha
        val blended = FloatArray(currentCentroid.size)
        var normSq = 0.0

        for (i in currentCentroid.indices) {
            val v = (currentCentroid[i] * keep) + (newSample[i] * clampedAlpha)
            blended[i] = v
            normSq += (v * v).toDouble()
        }

        val norm = sqrt(normSq).toFloat()
        if (norm <= 1e-6f) return null
        for (i in blended.indices) {
            blended[i] /= norm
        }
        return blended
    }
}
