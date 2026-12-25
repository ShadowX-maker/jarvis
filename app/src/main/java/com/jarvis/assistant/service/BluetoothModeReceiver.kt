package com.jarvis.assistant.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.data.JarvisTaskStore
import java.util.Calendar

/**
 * Opt-in Bluetooth / Earbuds Commute Mode briefing receiver.
 * Posts a lightweight suggestion notification when an audio/Bluetooth device connects.
 */
class BluetoothModeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        val prefs = JarvisPreferences(context)
        if (!prefs.isCommuteModeEnabled()) return
        if (prefs.isProactiveQuietHoursEnabled() && isQuietHour()) return

        val statePrefs = context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - statePrefs.getLong(KEY_LAST_ALERT_MS, 0L) < COOLDOWN_MS) return
        statePrefs.edit().putLong(KEY_LAST_ALERT_MS, now).apply()

        val canReadBtName = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED

        val deviceName = if (canReadBtName) {
            runCatching {
                val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                device?.name?.trim()
            }.getOrNull().orEmpty()
        } else {
            ""
        }

        val (pending, _) = JarvisTaskStore(context).getTodayStats()
        val label = deviceName.ifBlank { "Bluetooth device" }
        val body = if (pending > 0) {
            "$label connected · $pending pending task(s). Tap Friday for weather & commute briefing."
        } else {
            "$label connected. Tap Friday for weather, reminders & quick music."
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Friday Commute Mode",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Optional Bluetooth/earbuds commute briefing suggestions"
                }
            )
        }
        val openApp = PendingIntent.getActivity(
            context,
            NOTIF_ID,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Commute Mode Ready")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIF_ID, notification) }
    }

    private fun isQuietHour(): Boolean {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return h >= 22 || h < 7
    }

    companion object {
        private const val STATE_PREFS = "jarvis_commute_state"
        private const val KEY_LAST_ALERT_MS = "last_alert_ms"
        private const val CHANNEL_ID = "friday_commute_channel"
        private const val NOTIF_ID = 6201
        private const val COOLDOWN_MS = 10 * 60_000L
    }
}
