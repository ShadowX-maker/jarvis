package com.jarvis.assistant.tools

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight translucent proxy activity that captures an on-demand camera snapshot
 * via the system camera intent (zero FileProvider/CameraX dependencies) and returns JPEG bytes.
 */
class CameraSnapshotActivity : Activity() {

    private var requestId: Int = -1
    private var launchedCamera = false
    private var camLeaseHeld = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestId = intent.getIntExtra(EXTRA_REQUEST_ID, -1)
        if (requestId == -1) {
            finish()
            return
        }
        val hasCam = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCam) {
            completeRequest(Result.failure(SecurityException("Camera permission is required.")))
            finish()
            return
        }
        launchCamera()
    }

    private fun launchCamera() {
        val captureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        launchedCamera = true
        if (!camLeaseHeld) {
            com.jarvis.assistant.security.telemetry.FridayMediaLease.acquireCamera()
            camLeaseHeld = true
        }
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(captureIntent, REQUEST_CODE_CAMERA)
        }.onFailure { err ->
            if (camLeaseHeld) {
                com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseCamera()
                camLeaseHeld = false
            }
            completeRequest(Result.failure(IllegalStateException(err.message ?: "No camera app available.")))
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CODE_CAMERA) return
        if (resultCode != RESULT_OK || data == null) {
            completeRequest(Result.failure(IllegalStateException("Camera capture cancelled.")))
            finish()
            return
        }
        val bitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data.getParcelableExtra("data", Bitmap::class.java)
        } else {
            @Suppress("DEPRECATION")
            data.getParcelableExtra("data")
        }
        if (bitmap == null) {
            completeRequest(Result.failure(IllegalStateException("Camera did not return an image preview.")))
            finish()
            return
        }
        val jpeg = runCatching { compressToJpeg(bitmap) }.getOrElse { err ->
            completeRequest(Result.failure(err))
            finish()
            return
        }
        completeRequest(Result.success(jpeg))
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (camLeaseHeld) {
            com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseCamera()
            camLeaseHeld = false
        }
        if (requestId != -1) {
            pending.remove(requestId)?.complete(
                Result.failure(IllegalStateException("Camera capture closed before finishing."))
            )
        }
    }

    private fun completeRequest(result: Result<ByteArray>) {
        if (requestId != -1) {
            pending.remove(requestId)?.complete(result)
            requestId = -1
        }
    }

    private fun compressToJpeg(bitmap: Bitmap): ByteArray {
        val scaled = scaleDown(bitmap, MAX_DIMENSION_PX)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        if (scaled !== bitmap) scaled.recycle()
        return out.toByteArray()
    }

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        val longest = maxOf(w, h)
        if (longest <= maxDim || longest <= 0) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    companion object {
        private const val EXTRA_REQUEST_ID = "camera_request_id"
        private const val REQUEST_CODE_CAMERA = 4301
        private const val MAX_DIMENSION_PX = 1024
        private const val JPEG_QUALITY = 82

        private val nextId = AtomicInteger(1)
        private val pending = ConcurrentHashMap<Int, CompletableDeferred<Result<ByteArray>>>()
        private val mutex = Mutex()

        suspend fun captureJpeg(context: Context): Result<ByteArray> {
            val granted = PermissionProxyActivity.ensurePermissions(
                context,
                arrayOf(Manifest.permission.CAMERA)
            )
            if (!granted) {
                return Result.failure(SecurityException("Camera permission was denied."))
            }
            return mutex.withLock {
                val id = nextId.getAndIncrement()
                val deferred = CompletableDeferred<Result<ByteArray>>()
                pending[id] = deferred
                val intent = Intent(context, CameraSnapshotActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(EXTRA_REQUEST_ID, id)
                }
                val started = runCatching { context.startActivity(intent) }.isSuccess
                if (!started) {
                    pending.remove(id)
                    return@withLock Result.failure(IllegalStateException("Could not open camera."))
                }
                deferred.await()
            }
        }
    }
}
