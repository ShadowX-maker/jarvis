package com.jarvis.assistant.security.services

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.R
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.lock.LockController
import com.jarvis.assistant.security.sentry.SentryAlarmPlayer
import com.jarvis.assistant.security.sentry.SilentIntruderCamera
import com.jarvis.assistant.security.services.GhostBeaconCommands.BeaconCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Ghost Beacon v2 Foreground Service:
 * - Multi-command VIP SMS suite (#LOCATE, #PHOTO, #RING, #LOCK, #LISTEN, #TRACK, #STOP)
 * - Automatic SIM_ALERT & low-battery LAST_GASP (5%) broadcasting to all active VIP numbers
 * - Rich forensic SMS/Telegram message (accuracy, fix age, charging, Wi-Fi SSID, network type)
 * - Reuses SilentIntruderCamera (strict dual FRONT + BACK upright capture)
 * - 10s silent ambient audio clip (#LISTEN -> Telegram sendAudio)
 * - Overrides Silent/Vibrate with Friday's cached voice + siren (#RING)
 * - Persistent offline retry queue with automatic flush on network regain
 */
class GhostBeaconService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ringPlayer: SentryAlarmPlayer? = null
    private var networkCallbackRegistered = false

    private val reconnectCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch {
                runCatching { GhostBeaconTelegram.flushPending(applicationContext) }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        startForeground(NOTIF_ID, buildSilentNotification())
        registerNetworkFlushIfNeeded()

        val vipPhone = intent?.getStringExtra(EXTRA_VIP_PHONE).orEmpty()
        val reason = intent?.getStringExtra(EXTRA_REASON).orEmpty().ifBlank { "VIP SMS Trigger" }
        val command = GhostBeaconCommands.fromCode(intent?.getStringExtra(EXTRA_COMMAND))

        if (command == BeaconCommand.STOP) {
            stopActiveTrack()
            ringPlayer?.stop()
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (command == BeaconCommand.TRACK) {
            startLiveTrackLoop(vipPhone, reason)
            return START_STICKY
        }

        scope.launch {
            runCatching { executeCommand(command, vipPhone, reason) }
            if (activeTrackJob?.isActive != true) {
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        ringPlayer?.release()
        ringPlayer = null
        if (networkCallbackRegistered) {
            runCatching {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.unregisterNetworkCallback(reconnectCallback)
            }
            networkCallbackRegistered = false
        }
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private suspend fun executeCommand(command: BeaconCommand, vipPhone: String, reason: String) {
        val vault = EncryptedVaultManager(applicationContext)
        val dao = SecurityDatabase.getInstance(applicationContext).dao
        val timeText = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        // Flush any queued offline items right away if online now
        runCatching { GhostBeaconTelegram.flushPending(applicationContext) }

        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val gpsToggleOn = isLocationToggleEnabled(lm)
        val loc = getBestLocation(lm, gpsToggleOn)
        val (batteryPct, isCharging) = readBatteryStatus()
        val wifiSsid = readWifiSsid()
        val netType = readNetworkType()

        val mapsLink = when {
            loc != null -> "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
            !gpsToggleOn -> "Location toggle OFF"
            else -> "Location unavailable"
        }
        val accuracy = loc?.takeIf { it.hasAccuracy() }?.accuracy
        val fixAge = loc?.let { GhostBeaconCommands.formatFixAge(it.time) }

        val baseMessage = GhostBeaconCommands.formatBeaconMessage(
            command = command,
            batteryPct = batteryPct,
            isCharging = isCharging,
            mapsLink = mapsLink,
            accuracyMeters = accuracy,
            fixAge = fixAge,
            wifiSsid = wifiSsid,
            networkType = netType,
            timeText = timeText
        )

        // Recipients: single VIP for direct commands, ALL active VIPs for SIM_ALERT / LAST_GASP
        val targets = if (command == BeaconCommand.SIM_ALERT || command == BeaconCommand.LAST_GASP) {
            dao.getActiveVips().map { it.phoneNumber }.filter { it.isNotBlank() }.distinct()
        } else {
            listOfNotNull(vipPhone.takeIf { it.isNotBlank() })
        }

        // Execute special command side-effects
        when (command) {
            BeaconCommand.RING -> {
                val player = ringPlayer ?: SentryAlarmPlayer(applicationContext).also { ringPlayer = it }
                player.playAlert(volumePct = 100, voiceWarningEnabled = true)
            }
            BeaconCommand.LOCK -> {
                runCatching { LockController.lockScreen() }
            }
            else -> Unit
        }

        // Immediate SMS delivery (works without mobile data)
        var smsSentCount = 0
        val smsBody = when (command) {
            BeaconCommand.RING -> "$baseMessage | ACTION: RINGING"
            BeaconCommand.LOCK -> "$baseMessage | ACTION: LOCKED"
            BeaconCommand.LISTEN -> "$baseMessage | ACTION: RECORDING 10s AUDIO"
            else -> baseMessage
        }
        if (targets.isNotEmpty() && hasPerm(Manifest.permission.SEND_SMS)) {
            val smsMgr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            for (phone in targets) {
                val ok = runCatching {
                    val parts = smsMgr.divideMessage(smsBody)
                    if (parts.size > 1) smsMgr.sendMultipartTextMessage(phone, null, parts, null, null)
                    else smsMgr.sendTextMessage(phone, null, smsBody, null, null)
                    true
                }.getOrDefault(false)
                if (ok) smsSentCount++
            }
        }

        val tgToken = vault.getTelegramBotToken()
        val tgChatId = vault.getTelegramChatId()
        val hasTelegram = tgToken.isNotBlank() && tgChatId.isNotBlank()

        var photosSent = 0
        var photosQueued = 0
        var audioSent = false
        val shouldCapturePhotos = command in setOf(
            BeaconCommand.LOCATE, BeaconCommand.PHOTO, BeaconCommand.SIM_ALERT, BeaconCommand.LAST_GASP
        )
        val dualCamEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_GHOST_DUAL_CAM, true)

        if (shouldCapturePhotos && hasPerm(Manifest.permission.CAMERA)) {
            val (front, second) = SilentIntruderCamera.captureFrontAndBackPhotos(
                context = applicationContext,
                captureBackCamera = dualCamEnabled,
                doubleShot = false
            )
            listOfNotNull(front, second).forEach { photo ->
                val lens = SilentIntruderCamera.lensLabelFromPath(photo.absolutePath)
                if (hasTelegram) {
                    val res = GhostBeaconTelegram.sendPhoto(tgToken, tgChatId, photo, "[$lens] $smsBody")
                    if (res.isSuccess) {
                        photosSent++
                    } else {
                        GhostBeaconTelegram.enqueue(applicationContext, "photo", photo, "[$lens] $smsBody")
                        photosQueued++
                    }
                }
                // Shred temporary source file (queued copies live in ghost_queue/)
                runCatching { photo.delete() }
            }
        }

        // #LISTEN: 10-second silent ambient audio clip -> Telegram sendAudio
        if (command == BeaconCommand.LISTEN) {
            val clip = GhostBeaconAudioRecorder.recordClip(applicationContext, durationMs = 10_000L)
            if (clip != null) {
                if (hasTelegram) {
                    val res = GhostBeaconTelegram.sendAudio(tgToken, tgChatId, clip, "[AUDIO 10s] $smsBody")
                    if (res.isSuccess) audioSent = true
                    else GhostBeaconTelegram.enqueue(applicationContext, "audio", clip, "[AUDIO 10s] $smsBody")
                }
                runCatching { clip.delete() }
            }
        }

        // If no photo/audio sent but Telegram is configured, still send text beacon
        if (hasTelegram && photosSent == 0 && !audioSent && photosQueued == 0) {
            val res = GhostBeaconTelegram.sendMessage(tgToken, tgChatId, smsBody)
            if (res.isFailure) {
                GhostBeaconTelegram.enqueue(applicationContext, "message", null, smsBody)
            }
        }

        val statusTs = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val deliverySummary = when {
            photosSent > 0 || audioSent -> "Delivered (${photosSent}p${if (audioSent) "+audio" else ""}) · $statusTs"
            photosQueued > 0 -> "Queued offline ($photosQueued item) · $statusTs"
            smsSentCount > 0 -> "SMS sent ($smsSentCount) · $statusTs"
            else -> "Logged ($reason) · $statusTs"
        }
        vault.setGhostLastDelivery(deliverySummary)

        dao.insertLog(
            SecurityLogEntity(
                timestamp = System.currentTimeMillis(),
                category = SecurityCategory.GHOST_BEACON,
                severity = SecuritySeverity.CRITICAL,
                title = "Ghost Beacon [${command.code}] ($reason)",
                details = "SMS=$smsSentCount/${targets.size} | Photos=$photosSent (queued=$photosQueued) | Audio=$audioSent | $deliverySummary | $mapsLink"
            )
        )
    }

    private fun startLiveTrackLoop(vipPhone: String, reason: String) {
        stopActiveTrack()
        activeTrackJob = scope.launch {
            // Up to 20 updates (every 3 minutes = 60 min max safety cap)
            for (step in 1..20) {
                if (!isActive) break
                executeCommand(BeaconCommand.TRACK, vipPhone, "$reason · Trail #$step")
                val (pct, charging) = readBatteryStatus()
                if (!charging && pct in 1..4) break
                delay(TRACK_INTERVAL_MS)
            }
            stopSelf()
        }
    }

    private fun stopActiveTrack() {
        activeTrackJob?.cancel()
        activeTrackJob = null
    }

    private fun registerNetworkFlushIfNeeded() {
        if (networkCallbackRegistered) return
        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(reconnectCallback)
            networkCallbackRegistered = true
        }
    }

    private fun isLocationToggleEnabled(lm: LocationManager): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm.isLocationEnabled
        else {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private suspend fun getBestLocation(lm: LocationManager, gpsToggleOn: Boolean): Location? {
        if (!hasPerm(Manifest.permission.ACCESS_FINE_LOCATION) && !hasPerm(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            return null
        }
        if (gpsToggleOn) {
            val activeProviders = buildList {
                if (hasPerm(Manifest.permission.ACCESS_FINE_LOCATION) && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.GPS_PROVIDER)
                }
                if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.NETWORK_PROVIDER)
                }
            }
            if (activeProviders.isNotEmpty()) {
                val live = withTimeoutOrNull(10_000L) {
                    requestFreshLocation(lm, activeProviders)
                }
                if (live != null) return live
            }
        }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        return providers.mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocation(lm: LocationManager, providers: List<String>): Location? =
        suspendCancellableCoroutine { cont ->
            val resumed = java.util.concurrent.atomic.AtomicBoolean(false)
            val signals = java.util.concurrent.CopyOnWriteArrayList<android.os.CancellationSignal>()
            val listeners = java.util.concurrent.CopyOnWriteArrayList<android.location.LocationListener>()
            val remaining = java.util.concurrent.atomic.AtomicInteger(providers.size)

            fun finish(loc: Location?) {
                if (loc != null && resumed.compareAndSet(false, true)) {
                    signals.forEach { runCatching { it.cancel() } }
                    listeners.forEach { runCatching { lm.removeUpdates(it) } }
                    if (cont.isActive) cont.resume(loc)
                } else if (loc == null && remaining.decrementAndGet() <= 0 && resumed.compareAndSet(false, true)) {
                    if (cont.isActive) cont.resume(null)
                }
            }

            cont.invokeOnCancellation {
                signals.forEach { runCatching { it.cancel() } }
                listeners.forEach { runCatching { lm.removeUpdates(it) } }
            }

            val mainExec = ContextCompat.getMainExecutor(this)
            for (provider in providers) {
                if (resumed.get()) break
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val sig = android.os.CancellationSignal()
                    signals.add(sig)
                    runCatching {
                        lm.getCurrentLocation(provider, sig, mainExec) { loc -> finish(loc) }
                    }.onFailure { finish(null) }
                } else {
                    val listener = object : android.location.LocationListener {
                        override fun onLocationChanged(location: Location) = finish(location)
                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(p: String?, status: Int, extras: android.os.Bundle?) {}
                        override fun onProviderEnabled(p: String) {}
                        override fun onProviderDisabled(p: String) = finish(null)
                    }
                    listeners.add(listener)
                    runCatching {
                        @Suppress("DEPRECATION")
                        lm.requestSingleUpdate(provider, listener, android.os.Looper.getMainLooper())
                    }.onFailure { finish(null) }
                }
            }
        }

    private fun readBatteryStatus(): Pair<Int, Boolean> {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    @Suppress("DEPRECATION")
    private fun readWifiSsid(): String? = runCatching {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val ssid = wm.connectionInfo?.ssid?.removeSurrounding("\"").orEmpty()
        if (ssid.isBlank() || ssid == "<unknown ssid>") null else ssid
    }.getOrNull()

    private fun readNetworkType(): String = runCatching {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(net) ?: return "Offline"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Online"
        }
    }.getOrDefault("Unknown")

    private fun hasPerm(p: String): Boolean =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(CHANNEL_ID, "Device Recovery", NotificationManager.IMPORTANCE_MIN).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildSilentNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("System sync")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .build()

    companion object {
        const val EXTRA_VIP_PHONE = "extra_vip_phone"
        const val EXTRA_REASON = "extra_reason"
        const val EXTRA_COMMAND = "extra_command"
        private const val CHANNEL_ID = "friday_ghost_beacon_min"
        private const val NOTIF_ID = 4409
        private const val TRACK_INTERVAL_MS = 180_000L

        @Volatile
        private var activeTrackJob: Job? = null

        fun isTrackActive(): Boolean = activeTrackJob?.isActive == true
    }
}
