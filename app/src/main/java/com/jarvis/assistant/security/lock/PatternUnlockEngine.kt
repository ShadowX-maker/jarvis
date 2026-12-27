package com.jarvis.assistant.security.lock

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Path
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.WindowManager
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.service.JarvisAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Voice-activated screen wake + swipe-up + calibrated Pattern/PIN gesture unlock engine.
 * Opt-in only (disabled by default in LockCalibrationPrefs), never logs credentials,
 * and supports optional Trusted Home Wi-Fi restriction.
 */
object PatternUnlockEngine {

    /** Pure-Kotlin coordinate holder safe on both Android runtime and JVM unit tests. */
    data class ScreenPoint(val x: Float, val y: Float)

    data class UnlockOutcome(
        val ok: Boolean,
        val message: String,
        val code: String = if (ok) "ok" else "unlock_failed"
    )

    /**
     * Computes 3x3 pattern dot coordinates centered horizontally with calibrated vertical
     * center offset and grid width fraction.
     */
    fun computePatternPoints(
        screenWidth: Int,
        screenHeight: Int,
        verticalOffsetFraction: Float,
        gridSizeFraction: Float
    ): List<ScreenPoint> {
        val gridPx = (minOf(screenWidth, screenHeight) * gridSizeFraction.coerceIn(0.40f, 0.90f))
        val cell = gridPx / 3f
        val left = (screenWidth - gridPx) / 2f
        val centerY = screenHeight * verticalOffsetFraction.coerceIn(0.30f, 0.85f)
        val top = centerY - gridPx / 2f
        return (0..8).map { index ->
            val row = index / 3
            val col = index % 3
            ScreenPoint(left + cell * col + cell / 2f, top + cell * row + cell / 2f)
        }
    }

    /**
     * Computes 4x3 numeric keypad tap coordinates (1-9, *, 0, #) aligned with MIUI/AOSP lock pads.
     */
    fun computePinDigitPoint(
        digit: Char,
        screenWidth: Int,
        screenHeight: Int,
        verticalOffsetFraction: Float,
        gridSizeFraction: Float
    ): ScreenPoint? {
        val idx = when (digit) {
            '1' -> 0; '2' -> 1; '3' -> 2
            '4' -> 3; '5' -> 4; '6' -> 5
            '7' -> 6; '8' -> 7; '9' -> 8
            '0' -> 10
            else -> return null
        }
        val row = idx / 3
        val col = idx % 3
        val padWidth = minOf(screenWidth, screenHeight) * gridSizeFraction.coerceIn(0.40f, 0.90f)
        val padHeight = padWidth * 1.15f
        val cellW = padWidth / 3f
        val cellH = padHeight / 4f
        val left = (screenWidth - padWidth) / 2f
        val top = (screenHeight * verticalOffsetFraction.coerceIn(0.30f, 0.85f)) - padHeight / 2f
        return ScreenPoint(left + cellW * col + cellW / 2f, top + cellH * row + cellH / 2f)
    }

    suspend fun unlock(
        context: Context,
        bypassEnabledCheck: Boolean = false
    ): UnlockOutcome {
        val appContext = context.applicationContext
        val prefs = LockCalibrationPrefs(appContext)
        if (!bypassEnabledCheck && !prefs.isEnabled) {
            return UnlockOutcome(
                ok = false,
                code = "feature_disabled",
                message = "Voice unlock is turned off. Enable it inside Security -> Voice Unlock Setup first."
            )
        }
        if (!prefs.hasCredential()) {
            return UnlockOutcome(
                ok = false,
                code = "no_credential",
                message = "No pattern or PIN is saved yet. Configure it in Voice Unlock Setup."
            )
        }
        if (!bypassEnabledCheck && prefs.trustedWifiOnly && !isOnTrustedWifi(appContext)) {
            return UnlockOutcome(
                ok = false,
                code = "untrusted_wifi",
                message = "Voice unlock blocked because you are not connected to a Trusted Home Wi-Fi."
            )
        }

        val service = JarvisAccessibilityService.instance
            ?: return UnlockOutcome(
                ok = false,
                code = "accessibility_disabled",
                message = "Enable F.R.I.D.A.Y. Accessibility Service with gesture permission first."
            )

        // Step 1: Wake screen briefly
        val wakeLock = acquireScreenWakeLock(appContext)
        return try {
            delay(250L)

            val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            if (km != null && !km.isKeyguardLocked) {
                return UnlockOutcome(ok = true, message = "Phone is already unlocked, Boss.")
            }

            val (width, height) = readScreenSize(appContext)

            // Step 2: Swipe up to reveal Pattern/PIN pad (height * 0.80f -> height * 0.25f, 280ms)
            val swipePath = Path().apply {
                moveTo(width / 2f, height * 0.80f)
                lineTo(width / 2f, height * 0.25f)
            }
            val swipeGesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(swipePath, 0L, 280L))
                .build()
            dispatchGestureAwait(service, swipeGesture)

            // Wait for lockscreen animation to settle
            delay(450L)

            // Step 3: Draw saved Pattern or tap saved PIN digits sequentially
            var sourceLabel = "calibrated_grid"
            val gestureOk = when (prefs.method) {
                LockCalibrationPrefs.UnlockMethod.PATTERN -> {
                    val seq = prefs.getPattern()
                    if (seq.size < 4) return UnlockOutcome(false, "Saved pattern is too short.", "no_credential")

                    val autoGrid = if (prefs.autoDetectBounds) {
                        runCatching { LockGridResolver.findPatternGridBounds(service, width, height) }.getOrNull()
                    } else null

                    val points = if (autoGrid != null) {
                        sourceLabel = "auto_detected_pattern_grid"
                        autoGrid.points
                    } else {
                        sourceLabel = "calibrated_pattern_grid"
                        computePatternPoints(
                            screenWidth = width,
                            screenHeight = height,
                            verticalOffsetFraction = prefs.verticalOffsetFraction,
                            gridSizeFraction = prefs.gridSizeFraction
                        )
                    }

                    val schedule = LockGridResolver.buildStrokeSchedule(
                        points = points,
                        sequence = seq,
                        segmentDurationMs = prefs.strokeSpeedMsPerSegment
                    )
                    dispatchChainedStrokes(service, schedule)
                }
                LockCalibrationPrefs.UnlockMethod.PIN -> {
                    val pin = prefs.getPin()
                    if (pin.length < 4) return UnlockOutcome(false, "Saved PIN is too short.", "no_credential")
                    var autoHits = 0
                    var allSent = true
                    for (ch in pin) {
                        val detected = if (prefs.autoDetectBounds) {
                            runCatching { LockGridResolver.findPinDigitCenter(service, ch, width, height) }.getOrNull()
                        } else null
                        val pt = detected ?: computePinDigitPoint(
                            digit = ch,
                            screenWidth = width,
                            screenHeight = height,
                            verticalOffsetFraction = prefs.verticalOffsetFraction,
                            gridSizeFraction = prefs.gridSizeFraction
                        ) ?: continue
                        if (detected != null) autoHits++
                        val tapPath = Path().apply { moveTo(pt.x, pt.y) }
                        val tap = GestureDescription.Builder()
                            .addStroke(GestureDescription.StrokeDescription(tapPath, 0L, 55L))
                            .build()
                        if (!dispatchGestureAwait(service, tap)) allSent = false
                        delay(110L)
                    }
                    sourceLabel = if (autoHits == pin.length) "auto_detected_pin_pad" else if (autoHits > 0) "mixed_pin_pad" else "calibrated_pin_pad"
                    allSent
                }
            }

            delay(380L)
            val unlocked = km == null || !km.isKeyguardLocked
            if (unlocked) {
                val via = when (sourceLabel) {
                    "auto_detected_pattern_grid" -> "auto-detected pattern grid"
                    "auto_detected_pin_pad" -> "auto-detected PIN keypad"
                    else -> "calibrated layout"
                }
                UnlockOutcome(ok = true, message = "Unlocked via $via, Boss.")
            } else if (gestureOk) {
                val hint = if (sourceLabel == "auto_detected_pattern_grid") {
                    "Auto-detected pattern grid, but lockscreen stayed locked. Try slower Drawing Speed or turn off Auto-Detect to calibrate manually."
                } else {
                    "Gesture dispatched ($sourceLabel), but lockscreen stayed locked. Check live mini preview and tune Vertical Position & Grid Size (or switch to PIN)."
                }
                UnlockOutcome(
                    ok = false,
                    code = "calibration_needed",
                    message = hint
                )
            } else {
                UnlockOutcome(
                    ok = false,
                    code = "gesture_cancelled",
                    message = "System cancelled the unlock gesture. Check MIUI/HyperOS permissions."
                )
            }
        } finally {
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireScreenWakeLock(context: Context): PowerManager.WakeLock? = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "Jarvis::VoiceUnlockWake"
        ).apply {
            setReferenceCounted(false)
            acquire(5_000L)
        }
    }.getOrNull()

    private fun readScreenSize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width().coerceAtLeast(720) to bounds.height().coerceAtLeast(1280)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(720) to dm.heightPixels.coerceAtLeast(1280)
        }
    }

    private fun isOnTrustedWifi(context: Context): Boolean = runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val info = wm.connectionInfo ?: return false
        val ssid = info.ssid?.removeSurrounding("\"").orEmpty()
        if (ssid.isBlank() || ssid == "<unknown ssid>") return false
        val trusted = SecurityDatabase.getInstance(context).dao.findTrustedWifi(ssid)
        trusted != null
    }.getOrDefault(false)

    /**
     * Dispatches a multi-segment pattern gesture using StrokeDescription.continueStroke()
     * so the virtual finger stays pressed across sharp 90-degree corners with stationary dwell.
     */
    private suspend fun dispatchChainedStrokes(
        service: AccessibilityService,
        schedule: List<LockGridResolver.StrokeStep>
    ): Boolean {
        if (schedule.isEmpty()) return false
        return suspendCancellableCoroutine { cont ->
            fun buildPath(step: LockGridResolver.StrokeStep): Path = Path().apply {
                moveTo(step.start.x, step.start.y)
                if (step.isDwell) {
                    // Micro round-trip keeps the finger pinned without creating a 0-length path
                    lineTo(step.start.x + 0.6f, step.start.y)
                    lineTo(step.start.x, step.start.y)
                } else {
                    lineTo(step.end.x, step.end.y)
                }
            }

            fun dispatchStep(index: Int, prevStroke: GestureDescription.StrokeDescription?) {
                if (!cont.isActive) return
                val step = schedule[index]
                val hasMore = index < schedule.lastIndex
                val path = buildPath(step)
                val stroke = if (prevStroke == null) {
                    GestureDescription.StrokeDescription(path, 0L, step.durationMs, hasMore)
                } else {
                    prevStroke.continueStroke(path, 0L, step.durationMs, hasMore)
                }
                val gesture = GestureDescription.Builder().addStroke(stroke).build()
                val dispatched = runCatching {
                    service.dispatchGesture(
                        gesture,
                        object : AccessibilityService.GestureResultCallback() {
                            override fun onCompleted(gestureDescription: GestureDescription?) {
                                if (!cont.isActive) return
                                if (hasMore) {
                                    dispatchStep(index + 1, stroke)
                                } else {
                                    cont.resume(true)
                                }
                            }

                            override fun onCancelled(gestureDescription: GestureDescription?) {
                                if (cont.isActive) cont.resume(false)
                            }
                        },
                        null
                    )
                }.getOrDefault(false)
                if (!dispatched && cont.isActive) {
                    cont.resume(false)
                }
            }

            dispatchStep(0, null)
        }
    }

    private suspend fun dispatchGestureAwait(
        service: AccessibilityService,
        gesture: GestureDescription
    ): Boolean = suspendCancellableCoroutine { cont ->
        val dispatched = runCatching {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
        }.getOrDefault(false)
        if (!dispatched && cont.isActive) cont.resume(false)
    }
}
