package com.jarvis.assistant.security.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity

/**
 * Listens for authenticated VIP SMS multi-commands (#LOCATE, #PHOTO, #RING, #LOCK, #LISTEN,
 * #TRACK, #STOP) and triggers real SIM-swap alerts (SMS + Telegram + dual photos) to all VIPs.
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
                    val cmd = GhostBeaconCommands.parseCommand(body)
                    val svc = Intent(context, GhostBeaconService::class.java).apply {
                        putExtra(GhostBeaconService.EXTRA_VIP_PHONE, sender)
                        putExtra(GhostBeaconService.EXTRA_REASON, "VIP SMS (${vipMatch.name})")
                        putExtra(GhostBeaconService.EXTRA_COMMAND, cmd.code)
                    }
                    runCatching { ContextCompat.startForegroundService(context, svc) }
                    return
                }
            }
        } else if (action == "android.intent.action.SIM_STATE_CHANGED") {
            val state = intent.getStringExtra("ss").orEmpty()
            if (state == "LOADED") {
                val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                val carrierMeta = runCatching {
                    "${tm?.simOperator.orEmpty()}|${tm?.simOperatorName.orEmpty()}|${tm?.simCountryIso.orEmpty()}"
                }.getOrDefault("unknown")
                val current = EncryptedVaultManager.sha256("sim:$carrierMeta")
                val prev = vault.getSimHash()
                if (prev.isNotEmpty() && prev != current) {
                    dao.insertLog(
                        SecurityLogEntity(
                            timestamp = System.currentTimeMillis(),
                            category = SecurityCategory.GHOST_BEACON,
                            severity = SecuritySeverity.CRITICAL,
                            title = "SIM swap detected",
                            details = "SIM carrier fingerprint changed — dispatching alert to all VIPs."
                        )
                    )
                    val svc = Intent(context, GhostBeaconService::class.java).apply {
                        putExtra(GhostBeaconService.EXTRA_REASON, "Unexpected SIM Swap")
                        putExtra(GhostBeaconService.EXTRA_COMMAND, GhostBeaconCommands.BeaconCommand.SIM_ALERT.code)
                    }
                    runCatching { ContextCompat.startForegroundService(context, svc) }
                }
                vault.setSimHash(current)
            }
        }
    }
}
