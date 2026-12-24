package com.jarvis.assistant.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.data.JarvisReminderStore

/**
 * Restores scheduled Jarvis reminders after a device reboot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            JarvisReminderStore(context).rescheduleAllUpcoming()
        }
    }
}
