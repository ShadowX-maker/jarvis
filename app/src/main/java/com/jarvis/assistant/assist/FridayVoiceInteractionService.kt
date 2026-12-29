package com.jarvis.assistant.assist

import android.service.voice.VoiceInteractionService

/**
 * Registers F.R.I.D.A.Y. as a standard Android Default Digital Assistant (zero root).
 * Triggered when Boss long-presses the Home button or invokes the Assist gesture.
 */
class FridayVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}
