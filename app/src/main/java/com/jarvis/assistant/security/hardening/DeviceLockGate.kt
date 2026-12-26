package com.jarvis.assistant.security.hardening

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent

/**
 * Native device credential / biometric lock gate powered by Android KeyguardManager.
 * Protects sensitive screens (API Keys, Ghost Beacon, Settings) without extra dependencies.
 */
object DeviceLockGate {

    fun isDeviceSecure(context: Context): Boolean = runCatching {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        km?.isDeviceSecure == true
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    fun createUnlockIntent(
        context: Context,
        title: String = "Unlock F.R.I.D.A.Y.",
        description: String = "Authenticate with Fingerprint, Face, or PIN to continue."
    ): Intent? = runCatching {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return null
        if (!km.isDeviceSecure) return null
        km.createConfirmDeviceCredentialIntent(title, description)
    }.getOrNull()
}
