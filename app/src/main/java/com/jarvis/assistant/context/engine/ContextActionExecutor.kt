package com.jarvis.assistant.context.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.context.data.local.ContextModes
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.whatsapp.WhatsAppHelper

/**
 * Executes context automation actions safely:
 * - Global AppMode switch (+ Driving Mode preference sync)
 * - DND toggle (checks isNotificationPolicyAccessGranted)
 * - Media resume via KEYCODE_MEDIA_PLAY
 * - Unread WhatsApp summary & greeting notification (respecting Silent/Vibrate unless BT audio connected)
 */
object ContextActionExecutor {

    private const val CHANNEL_ID = "friday_context_engine"
    private const val NOTIF_ID = 7104

    data class ActionRequest(
        val sourceName: String,
        val targetMode: String,
        val enableDnd: Boolean,
        val disableDnd: Boolean = false,
        val speakGreeting: Boolean,
        val readUnreadSummary: Boolean,
        val resumeMedia: Boolean = false,
        val isBluetoothConnected: Boolean = false
    )

    fun execute(context: Context, req: ActionRequest): List<String> {
        val appContext = context.applicationContext
        val executed = mutableListOf<String>()
        val prefs = JarvisPreferences(appContext)

        // 1. Mode switch + Driving Mode sync
        ContextOrchestrator.setActiveMode(req.targetMode, req.sourceName)
        prefs.setDrivingModeEnabled(req.targetMode == ContextModes.DRIVING)
        executed.add("Mode->${req.targetMode}")

        // 2. DND Control
        if (req.enableDnd || req.disableDnd) {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null && nm.isNotificationPolicyAccessGranted) {
                runCatching {
                    val filter = if (req.enableDnd) {
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    } else {
                        NotificationManager.INTERRUPTION_FILTER_ALL
                    }
                    nm.setInterruptionFilter(filter)
                    executed.add(if (req.enableDnd) "DND:ON" else "DND:OFF")
                }
            } else {
                executed.add("DND:NO_ACCESS")
            }
        }

        // 3. Optional media resume
        if (req.resumeMedia) {
            runCatching {
                val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
                am?.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
                executed.add("Media:RESUME")
            }
        }

        // 4. Briefing / Unread WhatsApp digest (respect Silent/Vibrate unless BT audio connected)
        val allowAudible = shouldSpeakAloud(appContext, req.isBluetoothConnected)
        if (req.speakGreeting || req.readUnreadSummary) {
            val lines = mutableListOf<String>()
            if (req.speakGreeting) {
                lines.add("Boss, ${req.sourceName} triggered ${req.targetMode} mode.")
            }
            if (req.readUnreadSummary) {
                val digest = WhatsAppHelper.summarizeUnreadNotifications(limit = 4)
                if (digest.count > 0) {
                    lines.add("WhatsApp (${digest.count}): ${digest.messages.take(2).joinToString(" | ")}")
                }
            }
            val msg = lines.joinToString(" ")
            postContextNotification(appContext, "${req.targetMode} Mode Active", msg, silent = !allowAudible)
            executed.add(if (allowAudible) "Briefing:AUDIBLE" else "Briefing:SILENT")
        }

        return executed
    }

    fun shouldSpeakAloud(context: Context, bluetoothHint: Boolean): Boolean {
        if (bluetoothHint) return true
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val hasBtAudio = runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
        }.getOrDefault(false)
        if (hasBtAudio) return true
        return am.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }

    private fun postContextNotification(context: Context, title: String, body: String, silent: Boolean) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Friday Context Engine",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Geo-Fence & Bluetooth trigger notifications" }
            )
        }
        val pi = PendingIntent.getActivity(
            context,
            NOTIF_ID,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setSilent(silent)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIF_ID, notif) }
    }
}
