package com.jarvis.assistant.security.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.ui.SecurityViewModel

/**
 * Alerts & logs USB data connection states (MTP/PTP/ADB) to protect against juice-jacking
 * on untrusted public chargers.
 */
class UsbChargingGuardReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != USB_STATE_ACTION && action != Intent.ACTION_POWER_CONNECTED) return

        val vault = EncryptedVaultManager(context)
        if (!vault.getBoolean(EncryptedVaultManager.TOGGLE_USB_GUARD, true)) return

        val vm = SecurityViewModel.getInstance(context)
        when (action) {
            USB_STATE_ACTION -> {
                val connected = intent.getBooleanExtra("connected", false)
                val mtp = intent.getBooleanExtra("mtp", false)
                val ptp = intent.getBooleanExtra("ptp", false)
                val adb = intent.getBooleanExtra("adb", false)
                val modes = buildList {
                    if (mtp) add("MTP")
                    if (ptp) add("PTP")
                    if (adb) add("ADB")
                }
                if (connected && modes.isNotEmpty()) {
                    vm.logEvent(
                        category = SecurityCategory.USB,
                        severity = if (adb) SecuritySeverity.HIGH else SecuritySeverity.MEDIUM,
                        title = "USB data mode active",
                        details = "Connected with ${modes.joinToString(", ")}. Switch to 'Charging only' on public chargers."
                    )
                }
            }
            Intent.ACTION_POWER_CONNECTED -> {
                vm.logEvent(
                    category = SecurityCategory.USB,
                    severity = SecuritySeverity.INFO,
                    title = "Charger connected",
                    details = "USB guard monitoring for unexpected MTP/PTP/ADB data negotiation."
                )
            }
        }
    }

    companion object {
        const val USB_STATE_ACTION = "android.hardware.usb.action.USB_STATE"
    }
}
