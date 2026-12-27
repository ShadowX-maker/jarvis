package com.jarvis.assistant.security.lock

import android.accessibilityservice.AccessibilityService
import android.os.Build
import com.jarvis.assistant.service.JarvisAccessibilityService

/**
 * MIUI/HyperOS-friendly screen locking using AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN.
 * Keeps fingerprint and face unlock active (unlike DevicePolicyManager.lockNow()).
 */
object LockController {

    data class LockOutcome(
        val ok: Boolean,
        val message: String,
        val code: String = if (ok) "ok" else "lock_failed"
    )

    fun lockScreen(): LockOutcome {
        val service = JarvisAccessibilityService.instance
            ?: return LockOutcome(
                ok = false,
                code = "accessibility_disabled",
                message = "Accessibility service is not enabled. Enable F.R.I.D.A.Y. in Accessibility Settings to lock the screen."
            )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return LockOutcome(
                ok = false,
                code = "unsupported_android",
                message = "Screen lock via Accessibility requires Android 9 or newer."
            )
        }
        val locked = runCatching {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
        }.getOrDefault(false)
        return if (locked) {
            LockOutcome(ok = true, message = "Phone locked, Boss. Biometrics stay active.")
        } else {
            LockOutcome(ok = false, code = "action_rejected", message = "Could not lock screen right now. Check Accessibility permissions.")
        }
    }
}
