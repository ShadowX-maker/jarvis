package com.jarvis.assistant.accessibility.action

import java.util.concurrent.atomic.AtomicLong

/**
 * Event-driven UI stability waiter replacing wasteful fixed sleeps.
 * `JarvisAccessibilityService` notifies [onContentChanged] on TYPE_WINDOW_CONTENT_CHANGED /
 * TYPE_WINDOW_STATE_CHANGED events; actions wait until [quietMs] elapses with no new event
 * (capped at [maxWaitMs]).
 */
object UiSettler {

    private val lastEventTimeMs = AtomicLong(0L)

    fun onContentChanged(nowMs: Long = System.currentTimeMillis()) {
        lastEventTimeMs.set(nowMs)
    }

    /**
     * Blocks off-main-thread until the UI stays quiet for [quietMs] or [maxWaitMs] passes.
     */
    fun waitForQuiet(quietMs: Long = 220L, maxWaitMs: Long = 2_500L) {
        val start = System.currentTimeMillis()
        lastEventTimeMs.compareAndSet(0L, start)
        val deadline = start + maxWaitMs.coerceIn(300L, 5_000L)
        while (System.currentTimeMillis() < deadline) {
            val now = System.currentTimeMillis()
            val sinceLast = now - lastEventTimeMs.get()
            if (sinceLast >= quietMs && (now - start) >= 120L) {
                return
            }
            try {
                Thread.sleep(45L)
            } catch (_: InterruptedException) {
                return
            }
        }
    }
}
