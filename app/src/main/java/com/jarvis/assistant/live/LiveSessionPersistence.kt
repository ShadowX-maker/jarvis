package com.jarvis.assistant.live

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks persistent live voice continuity state across app switches and screen lock.
 * Automatically pauses heavy frame capture when screen turns OFF while keeping
 * voice session context ready for the next wake/turn.
 */
object LiveSessionPersistence {

    data class SessionSnapshot(
        val voiceSessionActive: Boolean = false,
        val screenOn: Boolean = true,
        val frameCapturePaused: Boolean = false,
        val activeAppPackage: String = ""
    )

    private val _state = MutableStateFlow(SessionSnapshot())
    val state: StateFlow<SessionSnapshot> = _state.asStateFlow()

    fun setVoiceSessionActive(active: Boolean) {
        _state.value = _state.value.copy(voiceSessionActive = active)
    }

    fun onScreenStateChanged(screenOn: Boolean) {
        _state.value = _state.value.copy(
            screenOn = screenOn,
            frameCapturePaused = !screenOn
        )
    }

    fun onForegroundAppChanged(packageName: String) {
        _state.value = _state.value.copy(activeAppPackage = packageName)
    }

    fun canCaptureFrames(): Boolean =
        _state.value.voiceSessionActive && _state.value.screenOn && !_state.value.frameCapturePaused
}
