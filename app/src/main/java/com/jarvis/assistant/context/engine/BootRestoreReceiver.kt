package com.jarvis.assistant.context.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restores all enabled geo-fence zones after device reboot.
 */
class BootRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            GeofenceManager.reregisterAllActive(context.applicationContext)
        }
    }
}
