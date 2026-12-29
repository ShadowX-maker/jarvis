package com.jarvis.assistant.live

import com.jarvis.assistant.tools.LensVisionHelper

/**
 * Unified multimodal turn bridge allowing an active Gemini Live voice turn
 * to attach a compressed on-demand frame from `see_screen` or `see_camera` (`LensVisionHelper`)
 * right alongside Boss's spoken question.
 */
object MultimodalTurnBridge {

    enum class FrameSource {
        SCREEN,
        CAMERA
    }

    data class MultimodalTurnPayload(
        val spokenQuestion: String,
        val source: FrameSource,
        val jpegBytes: ByteArray?,
        val safeActionHint: String? = null
    )

    fun analyzeTurnFrame(
        apiKey: String,
        payload: MultimodalTurnPayload
    ): Result<String> {
        val bytes = payload.jpegBytes
        if (bytes == null || bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("No frame attached for ${payload.source.name} turn."))
        }
        val mode = if (payload.source == FrameSource.SCREEN) "read text" else "inspect"
        return LensVisionHelper.analyzeImageJpeg(
            apiKey = apiKey,
            jpegBytes = bytes,
            mode = mode,
            question = payload.spokenQuestion
        )
    }
}
