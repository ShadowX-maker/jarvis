package com.jarvis.assistant.security.agi

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.jarvis.assistant.security.sentry.SentryGuardController

/**
 * Autonomous containment playbook executor.
 * - Auto-safe actions (non-destructive): clipboard secret wipe, STRICT trust posture, optional Sentry arm.
 * - Boss-confirmed actions: open exact app details / Accessibility / Wi-Fi settings for safe manual action.
 */
object SelfHealingGuard {

    data class ContainmentOutcome(
        val incidentId: String,
        val autoActionsExecuted: List<String>,
        val manualRecommendations: List<String>
    )

    fun executeAutoSafeContainment(
        context: Context,
        incident: ThreatCorrelationAgent.CorrelatedIncident,
        armSentryIfTamper: Boolean = true
    ): ContainmentOutcome {
        val done = mutableListOf<String>()

        // 1. Immediate clipboard secret wipe (non-destructive)
        val wiped = runCatching {
            val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("", ""))
            true
        }.getOrDefault(false)
        if (wiped) done.add("Cleared clipboard secrets")

        // 2. Escalate AdaptiveTrustEngine to STRICT LOCKDOWN
        AdaptiveTrustEngine.forceStrict("${incident.severity}: ${incident.title}")
        done.add("Escalated session posture to STRICT LOCKDOWN")

        // 3. Optionally arm Sentry Guard on physical tampering incidents
        if (armSentryIfTamper && incident.title.contains("Tamper", ignoreCase = true)) {
            runCatching {
                SentryGuardController.getInstance(context).arm(speakAck = false)
                done.add("Armed Sentry Guard (8s grace)")
            }
        }

        return ContainmentOutcome(
            incidentId = incident.id,
            autoActionsExecuted = done,
            manualRecommendations = incident.recommendedActions
        )
    }

    fun openAppDetails(context: Context, packageName: String) {
        if (packageName.isBlank()) return
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openAccessibilitySettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openWifiSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
