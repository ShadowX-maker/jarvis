package com.jarvis.assistant.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jarvis.assistant.data.JarvisReminderStore
import com.jarvis.assistant.data.JarvisSkillScheduleStore

/**
 * Restores scheduled reminders and recurring custom skill prompts after a device reboot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            JarvisReminderStore(context).rescheduleAllUpcoming()
            JarvisSkillScheduleStore(context).rescheduleAll()
            com.jarvis.assistant.security.sovereign.CyberDefenseJobService.scheduleIfNeeded(context)
            com.jarvis.assistant.security.sovereign.CyberBrainRuntime.refreshTrustAndCorrelateAsync(context)
        }
    }
}
