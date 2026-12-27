package com.jarvis.assistant.security.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.security.data.local.EncryptedVaultManager

/**
 * Separate system receiver for Low-Battery "Last Gasp" Auto-Beacon (5% / 3%).
 * Kept separate from GhostBeaconReceiver so it is not gated by BROADCAST_SMS permission.
 */
class GhostBeaconPowerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val vault = EncryptedVaultManager(context)
        if (!vault.getBoolean(EncryptedVaultManager.TOGGLE_GHOST_BEACON, false)) return

        if (action == Intent.ACTION_POWER_CONNECTED) {
            // Reset discharge-cycle cooldown once device is plugged back in
            vault.setLastGaspSentAt(0L)
            return
        }

        if (action == Intent.ACTION_BATTERY_LOW) {
            if (!vault.getBoolean(EncryptedVaultManager.TOGGLE_GHOST_LAST_GASP, true)) return
            val bat = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (lvl >= 0 && scale > 0) ((lvl * 100f) / scale).toInt() else -1

            // Fire once per discharge cycle (at most once every 3 hours)
            val now = System.currentTimeMillis()
            if (now - vault.getLastGaspSentAt() < 3 * 3_600_000L) return
            if (pct in 0..15) {
                vault.setLastGaspSentAt(now)
                val svc = Intent(context, GhostBeaconService::class.java).apply {
                    putExtra(GhostBeaconService.EXTRA_REASON, "Low Battery Last Gasp ($pct%)")
                    putExtra(GhostBeaconService.EXTRA_COMMAND, GhostBeaconCommands.BeaconCommand.LAST_GASP.code)
                }
                runCatching { ContextCompat.startForegroundService(context, svc) }
            }
        }
    }
}
