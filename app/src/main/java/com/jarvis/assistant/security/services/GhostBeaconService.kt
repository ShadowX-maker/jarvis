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
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.location.Location
import android.location.LocationManager
import android.media.ImageReader
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Low-priority Foreground Service executing Anti-Theft Ghost Beacon recovery:
 * 1. Fetches GPS fix (native LocationManager) + battery %
 * 2. Sends immediate SMS reply back to triggering VIP number
 * 3. Silently captures 1 front-camera JPEG via Camera2 (flash OFF)
 * 4. Uploads photo + GPS to configured Telegram Bot (if online) & shreds temp file
 * 5. Logs GHOST_BEACON incident and stops cleanly
 */
class GhostBeaconService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        startForeground(NOTIF_ID, buildSilentNotification())

        val vipPhone = intent?.getStringExtra(EXTRA_VIP_PHONE).orEmpty()
        val reason = intent?.getStringExtra(EXTRA_REASON).orEmpty().ifBlank { "VIP SMS Trigger" }

        scope.launch {
            runCatching { executeBeacon(vipPhone, reason) }
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private suspend fun executeBeacon(vipPhone: String, reason: String) {
        val vault = EncryptedVaultManager(applicationContext)
        val dao = SecurityDatabase.getInstance(applicationContext).dao
        val timeText = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val gpsToggleOn = isLocationToggleEnabled(lm)
        val loc = getBestLocation(lm, gpsToggleOn)
        val batteryPct = readBatteryPct()
        val mapsLink = when {
            loc != null -> "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
            !gpsToggleOn -> "Location toggle OFF"
            else -> "Location unavailable"
        }

        val message = "FRIDAY BEACON | Battery: $batteryPct% | Maps: $mapsLink | Time: $timeText"

        // Immediate SMS delivery (works even without mobile data)
        var smsSent = false
        if (vipPhone.isNotBlank() && hasPerm(Manifest.permission.SEND_SMS)) {
            smsSent = runCatching {
                val smsMgr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
                smsMgr.sendTextMessage(vipPhone, null, message, null, null)
                true
            }.getOrDefault(false)
        }

        // Silent front camera JPEG via native Camera2 (flash OFF)
        val tempFile = if (hasPerm(Manifest.permission.CAMERA)) {
            captureSilentFrontJpeg()
        } else null

        var tgUploaded = false
        val tgToken = vault.getTelegramBotToken()
        val tgChatId = vault.getTelegramChatId()
        if (tempFile != null && tempFile.exists() && tgToken.isNotBlank() && tgChatId.isNotBlank()) {
            tgUploaded = uploadToTelegram(tgToken, tgChatId, tempFile, message)
        }
        // Shred temporary photo immediately after upload attempt
        if (tempFile != null && tempFile.exists()) {
            runCatching { tempFile.delete() }
        }

        dao.insertLog(
            SecurityLogEntity(
                timestamp = System.currentTimeMillis(),
                category = SecurityCategory.GHOST_BEACON,
                severity = SecuritySeverity.CRITICAL,
                title = "Ghost Beacon executed ($reason)",
                details = "SMS=$smsSent | GpsToggle=$gpsToggleOn | Photo=${tempFile != null} | Telegram=$tgUploaded | Battery=$batteryPct% | $mapsLink"
            )
        )
    }

    private fun isLocationToggleEnabled(lm: LocationManager): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    private suspend fun getBestLocation(lm: LocationManager, gpsToggleOn: Boolean): Location? {
        if (!hasPerm(Manifest.permission.ACCESS_FINE_LOCATION) && !hasPerm(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            return null
        }

        // 1. Try fresh active live fix (up to 10s) when system Location toggle is ON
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

        // 2. Fallback to freshest cached location across providers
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
                } else if (loc == null) {
                    if (remaining.decrementAndGet() <= 0 && resumed.compareAndSet(false, true)) {
                        if (cont.isActive) cont.resume(null)
                    }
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
                        override fun onLocationChanged(location: Location) {
                            finish(location)
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(p: String?, status: Int, extras: android.os.Bundle?) {}
                        override fun onProviderEnabled(p: String) {}
                        override fun onProviderDisabled(p: String) { finish(null) }
                    }
                    listeners.add(listener)
                    runCatching {
                        @Suppress("DEPRECATION")
                        lm.requestSingleUpdate(provider, listener, android.os.Looper.getMainLooper())
                    }.onFailure { finish(null) }
                }
            }
        }

    private fun readBatteryPct(): Int {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureSilentFrontJpeg(): File? = withTimeoutOrNull(10_000L) {
        val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val frontId = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            }
        }.getOrNull() ?: return@withTimeoutOrNull null

        val ht = HandlerThread("GhostCam").apply { start() }
        val handler = Handler(ht.looper)
        val reader = ImageReader.newInstance(640, 480, ImageFormat.JPEG, 1)
        val outFile = File(cacheDir, "gb_${System.currentTimeMillis()}.jpg")

        try {
            suspendCancellableCoroutine<File?> { cont ->
                var deviceRef: CameraDevice? = null
                fun cleanup(res: File?) {
                    runCatching { deviceRef?.close() }
                    runCatching { reader.close() }
                    runCatching { ht.quitSafely() }
                    if (cont.isActive) cont.resume(res)
                }

                reader.setOnImageAvailableListener({ r ->
                    val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                    runCatching {
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        outFile.writeBytes(bytes)
                        img.close()
                        cleanup(outFile)
                    }.onFailure {
                        img.close()
                        cleanup(null)
                    }
                }, handler)

                cm.openCamera(frontId, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        deviceRef = camera
                        runCatching {
                            @Suppress("DEPRECATION")
                            camera.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(session: CameraCaptureSession) {
                                    runCatching {
                                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                            addTarget(reader.surface)
                                            set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                        }.build()
                                        session.capture(req, null, handler)
                                    }.onFailure { cleanup(null) }
                                }

                                override fun onConfigureFailed(session: CameraCaptureSession) = cleanup(null)
                            }, handler)
                        }.onFailure { cleanup(null) }
                    }

                    override fun onDisconnected(camera: CameraDevice) = cleanup(null)
                    override fun onError(camera: CameraDevice, error: Int) = cleanup(null)
                }, handler)
            }
        } catch (_: Throwable) {
            runCatching { reader.close() }
            runCatching { ht.quitSafely() }
            null
        }
    }

    private fun uploadToTelegram(token: String, chatId: String, file: File, caption: String): Boolean {
        return runCatching {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", chatId)
                .addFormDataPart("caption", caption)
                .addFormDataPart("photo", file.name, file.asRequestBody("image/jpeg".toMediaTypeOrNull()))
                .build()
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/sendPhoto")
                .post(body)
                .build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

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

    private fun buildSilentNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("System sync")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val EXTRA_VIP_PHONE = "extra_vip_phone"
        const val EXTRA_REASON = "extra_reason"
        private const val CHANNEL_ID = "friday_ghost_beacon_min"
        private const val NOTIF_ID = 4409
    }
}
