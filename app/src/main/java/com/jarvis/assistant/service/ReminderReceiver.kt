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
import com.jarvis.assistant.data.JarvisReminderStore

/**
 * Fires scheduled Jarvis reminder notifications and handles Done / Snooze 10m actions.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, -1)
        val text = intent.getStringExtra(EXTRA_TEXT)?.trim().orEmpty()
        if (id <= 0) return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val store = JarvisReminderStore(context)

        when (intent.action) {
            ACTION_FIRE -> {
                if (text.isEmpty()) return
                store.removeFiredReminder(id)
                ensureChannel(nm)

                val openApp = PendingIntent.getActivity(
                    context,
                    id + 10_000,
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val donePending = PendingIntent.getBroadcast(
                    context,
                    id + 20_000,
                    Intent(context, ReminderReceiver::class.java).apply {
                        action = ACTION_DONE
                        putExtra(EXTRA_ID, id)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val snoozePending = PendingIntent.getBroadcast(
                    context,
                    id + 30_000,
                    Intent(context, ReminderReceiver::class.java).apply {
                        action = ACTION_SNOOZE
                        putExtra(EXTRA_ID, id)
                        putExtra(EXTRA_TEXT, text)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .setContentTitle("Jarvis Reminder")
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(openApp)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .addAction(0, "Done", donePending)
                    .addAction(0, "Snooze 10m", snoozePending)
                    .build()

                nm.notify(NOTIF_ID_BASE + id, notification)
            }

            ACTION_DONE -> {
                nm.cancel(NOTIF_ID_BASE + id)
            }

            ACTION_SNOOZE -> {
                nm.cancel(NOTIF_ID_BASE + id)
                if (text.isNotEmpty()) {
                    store.scheduleReminder(text, System.currentTimeMillis() + SNOOZE_MS)
                }
            }
        }
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Jarvis Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Scheduled voice reminders created via Jarvis"
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "jarvis_reminders_channel"
        const val ACTION_FIRE = "com.jarvis.assistant.ACTION_FIRE_REMINDER"
        const val ACTION_DONE = "com.jarvis.assistant.ACTION_DONE_REMINDER"
        const val ACTION_SNOOZE = "com.jarvis.assistant.ACTION_SNOOZE_REMINDER"
        const val EXTRA_ID = "reminder_id"
        const val EXTRA_TEXT = "reminder_text"
        private const val NOTIF_ID_BASE = 4000
        private const val SNOOZE_MS = 10 * 60_000L
    }
}
