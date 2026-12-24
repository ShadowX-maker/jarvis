package com.jarvis.assistant.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.jarvis.assistant.tools.BlockedApps
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Accessibility service backing ScreenInspector, screen vision snapshots, and screen-control tools.
 */
class JarvisAccessibilityService : AccessibilityService() {

    private var handlerThread: HandlerThread? = null
    private var serviceHandler: Handler? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        val thread = HandlerThread("JarvisAccessibilityThread").apply { start() }
        handlerThread = thread
        serviceHandler = Handler(thread.looper)
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Screen state is inspected on demand via rootInActiveWindow.
    }

    override fun onInterrupt() {
        // Nothing ongoing to interrupt.
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
        handlerThread?.quitSafely()
        handlerThread = null
        serviceHandler = null
    }

    fun getInspectorHandler(): Handler? = serviceHandler

    fun currentForegroundPackage(): String? = runCatching {
        rootInActiveWindow?.packageName?.toString()
    }.getOrNull()

    fun captureScreenshotJpeg(
        maxDimension: Int = 1024,
        jpegQuality: Int = 70,
        timeoutMs: Long = 3_500L
    ): Result<Pair<ByteArray, String>> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return Result.failure(UnsupportedOperationException("Screen vision requires Android 11 or newer."))
        }
        val pkg = currentForegroundPackage().orEmpty()
        if (BlockedApps.isBlockedAppOrPackage(pkg)) {
            return Result.failure(SecurityException("Screenshots are blocked on banking, payment, wallet, or password apps."))
        }

        val latch = CountDownLatch(1)
        val resultRef = AtomicReference<Result<Pair<ByteArray, String>>>()

        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                ContextCompat.getMainExecutor(this),
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val buffer = screenshot.hardwareBuffer
                        var hwBitmap: Bitmap? = null
                        var softBitmap: Bitmap? = null
                        var scaledBitmap: Bitmap? = null
                        try {
                            hwBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                            if (hwBitmap == null) {
                                resultRef.set(Result.failure(IllegalStateException("Could not decode screenshot buffer.")))
                                return
                            }
                            softBitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                            if (softBitmap == null) {
                                resultRef.set(Result.failure(IllegalStateException("Could not copy screenshot bitmap.")))
                                return
                            }
                            val w = softBitmap.width
                            val h = softBitmap.height
                            val maxSide = maxOf(w, h)
                            val target = if (maxSide > maxDimension && maxSide > 0) {
                                val ratio = maxDimension.toFloat() / maxSide.toFloat()
                                val nw = (w * ratio).toInt().coerceAtLeast(1)
                                val nh = (h * ratio).toInt().coerceAtLeast(1)
                                scaledBitmap = Bitmap.createScaledBitmap(softBitmap, nw, nh, true)
                                scaledBitmap
                            } else {
                                softBitmap
                            }
                            val out = ByteArrayOutputStream()
                            val compressed = target.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
                            if (!compressed) {
                                resultRef.set(Result.failure(IllegalStateException("JPEG compression failed.")))
                            } else {
                                resultRef.set(Result.success(out.toByteArray() to pkg))
                            }
                        } catch (t: Throwable) {
                            resultRef.set(Result.failure(t))
                        } finally {
                            if (scaledBitmap != null && scaledBitmap !== softBitmap) {
                                scaledBitmap.recycle()
                            }
                            softBitmap?.recycle()
                            hwBitmap?.recycle()
                            buffer.close()
                            latch.countDown()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        val reason = when (errorCode) {
                            ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "Wait a moment before taking another screenshot."
                            ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS -> "Accessibility screenshot access unavailable."
                            else -> "Screenshot failed (code $errorCode). Screen may be protected."
                        }
                        resultRef.set(Result.failure(IllegalStateException(reason)))
                        latch.countDown()
                    }
                }
            )
        } catch (t: Throwable) {
            return Result.failure(t)
        }

        val finished = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            return Result.failure(IllegalStateException("Screenshot timed out."))
        }
        return resultRef.get() ?: Result.failure(IllegalStateException("No screenshot result received."))
    }

    companion object {
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val expected = ComponentName(context, JarvisAccessibilityService::class.java).flattenToString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
