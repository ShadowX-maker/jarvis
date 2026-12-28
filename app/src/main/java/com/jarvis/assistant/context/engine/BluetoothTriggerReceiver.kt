package com.jarvis.assistant.context.engine

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Handles BluetoothDevice.ACTION_ACL_CONNECTED / ACTION_ACL_DISCONNECTED and
 * BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED with safe Android 12+ permission checks.
 */
class BluetoothTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != BluetoothDevice.ACTION_ACL_CONNECTED &&
            action != BluetoothDevice.ACTION_ACL_DISCONNECTED &&
            action != BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED
        ) return
        val hasBtPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        if (!hasBtPerm) return

        val device: BluetoothDevice? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
        }.getOrNull() ?: return

        val address = runCatching { device?.address.orEmpty() }.getOrDefault("")
        val name = runCatching { device?.name.orEmpty() }.getOrDefault("")
        if (address.isBlank()) return

        val connected: Boolean = when (action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
            BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                when (state) {
                    BluetoothProfile.STATE_CONNECTED -> true
                    BluetoothProfile.STATE_DISCONNECTED -> false
                    else -> return
                }
            }
            else -> return
        }

        val pending = goAsync()
        Thread {
            try {
                ContextOrchestrator.handleBluetoothEvent(context.applicationContext, address, name, connected)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
