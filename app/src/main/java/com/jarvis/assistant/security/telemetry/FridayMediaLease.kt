package com.jarvis.assistant.security.telemetry

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Tracks active camera and microphone sessions owned by F.R.I.D.A.Y.
 * Prevents SilentMicCamWatch from false-triggering during legitimate wake-word listening,
 * Gemini Live calls, Voice ID enrollment, Lens Vision previews, or Sentry captures.
 */
object FridayMediaLease {

    private const val RELEASE_GRACE_MS = 1_800L

    private val cameraCount = AtomicInteger(0)
    private val lastCameraReleaseMs = AtomicLong(0L)

    private val micCount = AtomicInteger(0)
    private val lastMicReleaseMs = AtomicLong(0L)

    fun acquireCamera() {
        cameraCount.incrementAndGet()
    }

    fun releaseCamera() {
        lastCameraReleaseMs.set(System.currentTimeMillis())
        cameraCount.updateAndGet { cur -> (cur - 1).coerceAtLeast(0) }
    }

    fun isCameraHeldOrRecent(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (cameraCount.get() > 0) return true
        val rel = lastCameraReleaseMs.get()
        return rel > 0L && (nowMs - rel) in 0L..RELEASE_GRACE_MS
    }

    fun acquireMic() {
        micCount.incrementAndGet()
    }

    fun releaseMic() {
        lastMicReleaseMs.set(System.currentTimeMillis())
        micCount.updateAndGet { cur -> (cur - 1).coerceAtLeast(0) }
    }

    fun expectedMicCount(): Int = micCount.get().coerceAtLeast(0)

    fun isMicRecentGrace(nowMs: Long = System.currentTimeMillis()): Boolean {
        val rel = lastMicReleaseMs.get()
        return rel > 0L && (nowMs - rel) in 0L..RELEASE_GRACE_MS
    }
}
