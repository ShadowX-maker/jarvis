package com.jarvis.assistant.security.sentry

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/**
 * Headless, silent dual-camera (FRONT + BACK) capture using native Android Camera2.
 *
 * Fixes:
 * - Strictly resolves LENS_FACING_FRONT and LENS_FACING_BACK with per-ID safe try/catch
 *   (NEVER silently falls back to camera index 0 / back camera when looking for front).
 * - Applies CaptureRequest.JPEG_ORIENTATION from SENSOR_ORIENTATION so photos appear upright.
 * - Tags saved filenames with explicit lens labels (_front_c<id>.jpg / _back_c<id>.jpg).
 * - Saves strictly to app-private context.filesDir/intruders/ (never exposed in Gallery).
 */
object SilentIntruderCamera {

    private const val INTRUDERS_DIR = "intruders"

    fun getIntrudersDir(context: Context): File =
        File(context.applicationContext.filesDir, INTRUDERS_DIR).apply { if (!exists()) mkdirs() }

    /** Pure-Kotlin lens label parser from saved intruder filename. */
    fun lensLabelFromPath(path: String?): String {
        val name = path?.substringAfterLast('/')?.lowercase().orEmpty()
        return when {
            name.contains("_front_") -> "FRONT"
            name.contains("_back_") -> "BACK"
            else -> "CAM"
        }
    }

    /**
     * Captures primary FRONT selfie photo, and optionally captures BACK camera photo as well
     * (or a second FRONT frame +1.5s later when captureBackCamera is false and doubleShot is true).
     */
    suspend fun captureFrontAndBackPhotos(
        context: Context,
        captureBackCamera: Boolean = true,
        doubleShot: Boolean = true
    ): Pair<File?, File?> {
        val appContext = context.applicationContext
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return null to null
        }

        val cm = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val frontId = findCameraIdByFacing(cm, CameraCharacteristics.LENS_FACING_FRONT)
        val backId = if (captureBackCamera) findCameraIdByFacing(cm, CameraCharacteristics.LENS_FACING_BACK) else null

        val ts = System.currentTimeMillis()
        com.jarvis.assistant.security.telemetry.FridayMediaLease.acquireCamera()
        val (frontFile, secondFile) = try {
            val front = if (frontId != null) {
                captureSingleFrame(appContext, cm, frontId, "front", ts)
            } else null

            val second = when {
                backId != null -> {
                    // Small cooldown so Camera2 HAL releases front sensor cleanly before opening back
                    delay(350L)
                    captureSingleFrame(appContext, cm, backId, "back", ts)
                }
                doubleShot && frontId != null -> {
                    delay(1_500L)
                    captureSingleFrame(appContext, cm, frontId, "front2", ts)
                }
                else -> null
            }
            front to second
        } finally {
            com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseCamera()
        }

        // If device literally had no front sensor, still preserve back evidence rather than losing it
        return if (frontFile != null || secondFile == null) {
            frontFile to secondFile
        } else {
            secondFile to null
        }
    }

    /**
     * Per-ID safe Camera2 lookup that strictly checks LENS_FACING and skips erroring/virtual IDs.
     * Never silently falls back to index 0.
     */
    private fun findCameraIdByFacing(cm: CameraManager, targetFacing: Int): String? {
        val ids = runCatching { cm.cameraIdList }.getOrNull() ?: return null
        val matches = mutableListOf<String>()
        for (id in ids) {
            val facing = runCatching {
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
            }.getOrNull() ?: continue
            if (facing == targetFacing) {
                matches.add(id)
            }
        }
        // Prefer standard single-digit physical/primary ID (e.g. "1" front, "0" back) over auxiliary IDs
        return matches.minByOrNull { it.toIntOrNull() ?: Int.MAX_VALUE }
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureSingleFrame(
        context: Context,
        cm: CameraManager,
        cameraId: String,
        lensTag: String,
        ts: Long
    ): File? = withTimeoutOrNull(8_000L) {
        val sensorOrientation = runCatching {
            cm.getCameraCharacteristics(cameraId).get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        }.getOrDefault(0)

        val ht = HandlerThread("SentryCam_$lensTag").apply { start() }
        val handler = Handler(ht.looper)
        val reader = ImageReader.newInstance(640, 480, ImageFormat.JPEG, 2)
        val outFile = File(getIntrudersDir(context), "intruder_${ts}_${lensTag}_c$cameraId.jpg")

        try {
            suspendCancellableCoroutine<File?> { cont ->
                var deviceRef: CameraDevice? = null
                var finished = false
                fun cleanup(res: File?) {
                    if (finished) return
                    finished = true
                    runCatching { deviceRef?.close() }
                    runCatching { reader.close() }
                    runCatching { ht.quitSafely() }
                    if (cont.isActive) cont.resume(res)
                }

                cont.invokeOnCancellation { cleanup(null) }

                reader.setOnImageAvailableListener({ r ->
                    val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                    runCatching {
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        outFile.writeBytes(bytes)
                        img.close()
                        cleanup(outFile)
                    }.onFailure {
                        runCatching { img.close() }
                        cleanup(null)
                    }
                }, handler)

                runCatching {
                    cm.openCamera(cameraId, object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            deviceRef = camera
                            runCatching {
                                @Suppress("DEPRECATION")
                                camera.createCaptureSession(
                                    listOf(reader.surface),
                                    object : CameraCaptureSession.StateCallback() {
                                        override fun onConfigured(session: CameraCaptureSession) {
                                            runCatching {
                                                // Small settle delay so AE stabilizes before taking the still frame
                                                handler.postDelayed({
                                                    runCatching {
                                                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                                            addTarget(reader.surface)
                                                            set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                                                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                                            set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation)
                                                        }.build()
                                                        session.capture(req, null, handler)
                                                    }.onFailure { cleanup(null) }
                                                }, 220L)
                                            }.onFailure { cleanup(null) }
                                        }

                                        override fun onConfigureFailed(session: CameraCaptureSession) = cleanup(null)
                                    },
                                    handler
                                )
                            }.onFailure { cleanup(null) }
                        }

                        override fun onDisconnected(camera: CameraDevice) = cleanup(null)
                        override fun onError(camera: CameraDevice, error: Int) = cleanup(null)
                    }, handler)
                }.onFailure { cleanup(null) }
            }
        } catch (_: Throwable) {
            runCatching { reader.close() }
            runCatching { ht.quitSafely() }
            null
        }
    }
}
