package com.jarvis.assistant.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R

/**
 * Microphone foreground service holding a PARTIAL_WAKE_LOCK for screen-off wake-word detection
 * and dynamic listeners for opt-in proactive context triggers.
 */
class JarvisForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var receiverRegistered = false
    private var packageWatchRegistered = false
    private var networkCallbackRegistered = false
    private val packageInstallReceiver = com.jarvis.assistant.security.telemetry.AppInstallWatchReceiver()

    private val networkCallback = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
            com.jarvis.assistant.security.sovereign.CyberBrainRuntime.refreshTrustAndCorrelateAsync(applicationContext)
        }

        override fun onLost(network: android.net.Network) {
            com.jarvis.assistant.security.sovereign.CyberBrainRuntime.refreshTrustAndCorrelateAsync(applicationContext)
        }
    }

    private val proactiveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_LOW -> JarvisProactiveEngine.onBatteryLow(context)
                Intent.ACTION_SCREEN_OFF -> com.jarvis.assistant.security.telemetry.AppTrafficWatch.onScreenOff(context)
                Intent.ACTION_SCREEN_ON -> com.jarvis.assistant.security.telemetry.AppTrafficWatch.onScreenOn(context)
                Intent.ACTION_USER_PRESENT -> {
                    JarvisProactiveEngine.onUserUnlock(context)
                    com.jarvis.assistant.security.telemetry.AppTrafficWatch.onScreenOn(context)
                    com.jarvis.assistant.security.sovereign.CyberBrainRuntime.refreshTrustAndCorrelateAsync(context)
                    com.jarvis.assistant.security.sovereign.CyberDefenseJobService.scheduleIfNeeded(context)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Jarvis::WakeWordLock").apply {
            setReferenceCounted(false)
            acquire()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            ContextCompat.registerReceiver(this, proactiveReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addDataScheme("package")
        }
        runCatching {
            ContextCompat.registerReceiver(this, packageInstallReceiver, pkgFilter, ContextCompat.RECEIVER_EXPORTED)
            packageWatchRegistered = true
        }
        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            cm?.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = cm != null
        }
        com.jarvis.assistant.security.telemetry.SilentMicCamWatch.start(this)
        com.jarvis.assistant.security.sovereign.CyberDefenseJobService.scheduleIfNeeded(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_TASK -> {
                JarvisController.getInstance(this).cancelActiveTask()
                updateNotification(taskRunning = false)
                return START_STICKY
            }
            ACTION_UPDATE_TASK -> {
                val running = intent.getBooleanExtra(EXTRA_TASK_RUNNING, false)
                updateNotification(taskRunning = running)
                return START_STICKY
            }
        }

        val notification = buildNotification(taskRunning = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        JarvisController.getInstance(this).ensureWakeListeningIfStandby()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        com.jarvis.assistant.security.telemetry.SilentMicCamWatch.stop(this)
        if (receiverRegistered) {
            runCatching { unregisterReceiver(proactiveReceiver) }
            receiverRegistered = false
        }
        if (packageWatchRegistered) {
            runCatching { unregisterReceiver(packageInstallReceiver) }
            packageWatchRegistered = false
        }
        if (networkCallbackRegistered) {
            runCatching {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                cm?.unregisterNetworkCallback(networkCallback)
            }
            networkCallbackRegistered = false
        }
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateNotification(taskRunning: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(taskRunning))
    }

    private fun buildNotification(taskRunning: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            1,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val subtitle = if (taskRunning) "running phone task" else "listening for hey friday"
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(subtitle)
            .setContentIntent(contentPending)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (taskRunning) {
            val stopIntent = Intent(this, JarvisForegroundService::class.java).apply {
                action = ACTION_STOP_TASK
            }
            val stopPending = PendingIntent.getService(
                this,
                2,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Stop", stopPending)
        }

        return builder.build()
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.app_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "jarvis_wake_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_STOP_TASK = "com.jarvis.assistant.ACTION_STOP_TASK"
        private const val ACTION_UPDATE_TASK = "com.jarvis.assistant.ACTION_UPDATE_TASK"
        private const val EXTRA_TASK_RUNNING = "task_running"

        fun updateNotificationState(context: Context, taskRunning: Boolean) {
            val intent = Intent(context, JarvisForegroundService::class.java).apply {
                action = ACTION_UPDATE_TASK
                putExtra(EXTRA_TASK_RUNNING, taskRunning)
            }
            runCatching { context.startService(intent) }
        }
    }
}
