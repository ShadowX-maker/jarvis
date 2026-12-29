package com.jarvis.assistant.live

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Controller for Gemini Live multimodal audio + video/screen session inside `LensVision`.
 * - Frame pacing: ~1 fps idle (`1000ms`), up to ~2 fps (`500ms`) on meaningful visual change.
 * - Automatic safety pause when screen is OFF or a `BlockedApps` package is in the foreground.
 * - Barge-in support: interrupting mid-sentence stops playback and flips immediately to listening.
 */
object GeminiLiveMultimodalSession {

    const val MAX_FRAME_EDGE_PX = 768
    const val IDLE_FRAME_INTERVAL_MS = 1_000L
    const val ACTIVE_FRAME_INTERVAL_MS = 500L

    enum class FeedMode {
        AUDIO_ONLY,
        CAMERA_LIVE,
        SCREEN_SHARE_LIVE
    }

    data class LiveMultimodalState(
        val active: Boolean = false,
        val feedMode: FeedMode = FeedMode.AUDIO_ONLY,
        val micMuted: Boolean = false,
        val speaking: Boolean = false,
        val framePausedForSafety: Boolean = false,
        val lastPauseReason: String = "",
        val lastFrameSentAtMs: Long = 0L
    )

    private val _state = MutableStateFlow(LiveMultimodalState())
    val state: StateFlow<LiveMultimodalState> = _state.asStateFlow()

    fun start(mode: FeedMode = FeedMode.CAMERA_LIVE) {
        LiveSessionPersistence.setVoiceSessionActive(true)
        _state.value = LiveMultimodalState(
            active = true,
            feedMode = mode,
            micMuted = false,
            speaking = false,
            framePausedForSafety = false
        )
    }

    fun switchFeed(mode: FeedMode) {
        _state.value = _state.value.copy(feedMode = mode, framePausedForSafety = false, lastPauseReason = "")
    }

    fun toggleMute() {
        _state.value = _state.value.copy(micMuted = !_state.value.micMuted)
    }

    fun onBargeIn() {
        if (_state.value.speaking) {
            _state.value = _state.value.copy(speaking = false)
        }
    }

    fun setSpeaking(speaking: Boolean) {
        _state.value = _state.value.copy(speaking = speaking)
    }

    fun onSafetyGate(screenOn: Boolean, isBlockedAppForeground: Boolean) {
        when {
            !screenOn -> _state.value = _state.value.copy(framePausedForSafety = true, lastPauseReason = "Screen OFF")
            isBlockedAppForeground -> _state.value = _state.value.copy(framePausedForSafety = true, lastPauseReason = "Sensitive app in foreground")
            else -> _state.value = _state.value.copy(framePausedForSafety = false, lastPauseReason = "")
        }
    }

    fun shouldSendFrame(nowMs: Long, contentChanged: Boolean): Boolean {
        val cur = _state.value
        if (!cur.active || cur.framePausedForSafety || cur.feedMode == FeedMode.AUDIO_ONLY) return false
        val minInterval = if (contentChanged) ACTIVE_FRAME_INTERVAL_MS else IDLE_FRAME_INTERVAL_MS
        return (nowMs - cur.lastFrameSentAtMs) >= minInterval
    }

    fun markFrameSent(nowMs: Long) {
        _state.value = _state.value.copy(lastFrameSentAtMs = nowMs)
    }

    fun stop() {
        LiveSessionPersistence.setVoiceSessionActive(false)
        _state.value = LiveMultimodalState()
    }
}
