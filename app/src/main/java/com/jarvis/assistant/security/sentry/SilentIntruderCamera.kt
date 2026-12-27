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
 * Headless, silent front-camera capture using native Android Camera2 (zero extra CameraX bloat).
 * Saves JPEGs strictly to app-private storage (context.filesDir/intruders/) so intruders cannot
 * delete evidence from the public Gallery.
 */
object SilentIntruderCamera {

    private const val INTRUDERS_DIR = "intruders"

    fun getIntrudersDir(context: Context): File =
        File(context.applicationContext.filesDir, INTRUDERS_DIR).apply { if (!exists()) mkdirs() }

    /**
     * Captures 1 or 2 silent front-camera JPEGs (0s and optional +1.5s second frame).
     */
    suspend fun captureFrontPhotos(
        context: Context,
        doubleShot: Boolean
    ): Pair<File?, File?> {
        val appContext = context.applicationContext
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            return null to null
        }
        val first = captureSingleFrame(appContext, tag = "a")
        val second = if (doubleShot) {
            delay(1_500L)
            captureSingleFrame(appContext, tag = "b")
        } else {
            null
        }
        return first to second
    }

    @SuppressLint("MissingPermission")
    private suspend fun captureSingleFrame(context: Context, tag: String): File? =
        withTimeoutOrNull(8_000L) {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val frontId = runCatching {
                cm.cameraIdList.firstOrNull { id ->
                    cm.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
                } ?: cm.cameraIdList.firstOrNull()
            }.getOrNull() ?: return@withTimeoutOrNull null

            val ht = HandlerThread("SentryCam").apply { start() }
            val handler = Handler(ht.looper)
            val reader = ImageReader.newInstance(640, 480, ImageFormat.JPEG, 2)
            val outFile = File(getIntrudersDir(context), "intruder_${System.currentTimeMillis()}_$tag.jpg")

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
                        cm.openCamera(frontId, object : CameraDevice.StateCallback() {
                            override fun onOpened(camera: CameraDevice) {
                                deviceRef = camera
                                runCatching {
                                    @Suppress("DEPRECATION")
                                    camera.createCaptureSession(
                                        listOf(reader.surface),
                                        object : CameraCaptureSession.StateCallback() {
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
