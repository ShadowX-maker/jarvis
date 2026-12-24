package com.jarvis.assistant.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.data.JarvisSkillScheduleStore

/**
 * Handles scheduled custom-skill alarms by posting an opt-in notification with a "Run Now"
 * button (respecting Android 12+ background launch restrictions) and rescheduling the next run.
 */
class SkillScheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val scheduleId = intent.getIntExtra(EXTRA_SCHEDULE_ID, -1)
        val skillName = intent.getStringExtra(EXTRA_SKILL_NAME).orEmpty()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        when (intent.action) {
            ACTION_FIRE -> {
                if (scheduleId <= 0 || skillName.isBlank()) return
                val store = JarvisSkillScheduleStore(context)
                val entry = store.findById(scheduleId) ?: return
                // Always arm the next occurrence immediately.
                store.scheduleNextAlarm(entry)

                ensureChannel(nm)
                val runIntent = Intent(context, SkillScheduleReceiver::class.java).apply {
                    action = ACTION_RUN_NOW
                    putExtra(EXTRA_SCHEDULE_ID, scheduleId)
                    putExtra(EXTRA_SKILL_NAME, skillName)
                }
                val runPending = PendingIntent.getBroadcast(
                    context,
                    NOTIF_ID_BASE + scheduleId,
                    runIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val openApp = PendingIntent.getActivity(
                    context,
                    NOTIF_ID_BASE + scheduleId + 500,
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .setContentTitle("Scheduled skill: $skillName")
                    .setContentText("Tap Run Now to trigger your saved Friday macro.")
                    .setContentIntent(openApp)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .addAction(0, "Run Now", runPending)
                    .build()

                runCatching { nm.notify(NOTIF_ID_BASE + scheduleId, notification) }
            }

            ACTION_RUN_NOW -> {
                if (scheduleId > 0) nm.cancel(NOTIF_ID_BASE + scheduleId)
                if (skillName.isNotBlank()) {
                    JarvisController.getInstance(context).runSavedSkill(skillName)
                }
            }
        }
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Friday Scheduled Skills",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Recurring prompts for your saved custom skills"
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "friday_skill_schedules_channel"
        const val ACTION_FIRE = "com.jarvis.assistant.ACTION_FIRE_SKILL_SCHEDULE"
        const val ACTION_RUN_NOW = "com.jarvis.assistant.ACTION_RUN_SKILL_NOW"
        const val EXTRA_SCHEDULE_ID = "schedule_id"
        const val EXTRA_SKILL_NAME = "skill_name"
        private const val NOTIF_ID_BASE = 7000
    }
}
