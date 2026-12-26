package com.jarvis.assistant.security.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity

/**
 * Listens for SMS_RECEIVED from whitelisted VIP numbers containing the hashed
 * secret Ghost Beacon trigger phrase, and monitors unexpected SIM state changes.
 */
class GhostBeaconReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val vault = EncryptedVaultManager(context)
        if (!vault.getBoolean(EncryptedVaultManager.TOGGLE_GHOST_BEACON, false)) return

        val dao = SecurityDatabase.getInstance(context).dao

        if (action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            if (!vault.hasTriggerPhrase()) return
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
            val activeVips = dao.getActiveVips()
            if (activeVips.isEmpty()) return

            for (sms in messages) {
                val sender = sms.originatingAddress.orEmpty()
                val body = sms.messageBody.orEmpty()
                val senderLast10 = EncryptedVaultManager.normalizeLast10Digits(sender)
                val vipMatch = activeVips.firstOrNull { vip ->
                    EncryptedVaultManager.normalizeLast10Digits(vip.phoneNumber) == senderLast10 && senderLast10.isNotEmpty()
                }
                if (vipMatch != null && vault.matchesTriggerPhrase(body)) {
                    val svc = Intent(context, GhostBeaconService::class.java).apply {
                        putExtra(GhostBeaconService.EXTRA_VIP_PHONE, sender)
                        putExtra(GhostBeaconService.EXTRA_REASON, "VIP SMS (${vipMatch.name})")
                    }
                    runCatching { ContextCompat.startForegroundService(context, svc) }
                    return
                }
            }
        } else if (action == "android.intent.action.SIM_STATE_CHANGED") {
            val state = intent.getStringExtra("ss").orEmpty()
            if (state == "ABSENT" || state == "LOADED") {
                val prev = vault.getSimHash()
                val current = EncryptedVaultManager.sha256("sim_state:$state")
                if (prev.isNotEmpty() && prev != current && state == "LOADED") {
                    dao.insertLog(
                        SecurityLogEntity(
                            timestamp = System.currentTimeMillis(),
                            category = SecurityCategory.GHOST_BEACON,
                            severity = SecuritySeverity.HIGH,
                            title = "SIM state change detected",
                            details = "Device SIM transitioned to LOADED unexpectedly."
                        )
                    )
                }
                vault.setSimHash(current)
            }
        }
    }
}
