package com.jarvis.assistant.security.telemetry

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.TrafficStats
import android.os.PowerManager
import android.os.Process
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.sovereign.CyberBrainRuntime
import com.jarvis.assistant.security.ui.SecurityViewModel
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Event-driven real OS background upload spike detector (0 tight polling loops, 0 root).
 * Measures non-F.R.I.D.A.Y. external transmitted bytes via TrafficStats on two triggers:
 *  1) 90s after an incoming SMS/notification (detects H1 exfiltration spikes)
 *  2) Screen-OFF -> Screen-ON window (detects silent screen_off background upload spikes)
 * Attributes top uploader package via NetworkStatsManager when PACKAGE_USAGE_STATS is granted.
 */
object AppTrafficWatch {

    private const val SCREEN_OFF_MIN_DURATION_MS = 30_000L
    private const val POST_NOTIF_DELAY_SEC = 90L
    private const val ALERT_COOLDOWN_MS = 10 * 60_000L

    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "friday-traffic-watch").apply { isDaemon = true }
    }

    private val screenOffTx = AtomicLong(-1L)
    private val screenOffRx = AtomicLong(-1L)
    private val screenOffAtMs = AtomicLong(0L)
    private val lastAlertAtMs = AtomicLong(0L)

    @Volatile
    private var pendingNotifCheck: ScheduledFuture<*>? = null

    data class SpikeVerdict(
        val flagged: Boolean,
        val reason: String,
        val severity: String
    )

    fun onScreenOff(context: Context) {
        val (tx, rx) = readExternalTxRx(context) ?: return
        screenOffTx.set(tx)
        screenOffRx.set(rx)
        screenOffAtMs.set(System.currentTimeMillis())
    }

    fun onScreenOn(context: Context) {
        val startTx = screenOffTx.getAndSet(-1L)
        val startRx = screenOffRx.getAndSet(-1L)
        val startAt = screenOffAtMs.getAndSet(0L)
        if (startTx < 0L || startRx < 0L || startAt <= 0L) return

        val appContext = context.applicationContext
        val nowMs = System.currentTimeMillis()
        val elapsedMs = nowMs - startAt
        if (elapsedMs < SCREEN_OFF_MIN_DURATION_MS) return

        scheduler.execute {
            runCatching {
                val (endTx, endRx) = readExternalTxRx(appContext) ?: return@runCatching
                val deltaTx = (endTx - startTx).coerceAtLeast(0L)
                val deltaRx = (endRx - startRx).coerceAtLeast(0L)
                val verdict = evaluateUploadDelta(deltaTx, deltaRx, elapsedMs, screenOff = true)
                if (verdict.flagged) {
                    recordSpike(appContext, startAt, nowMs, deltaTx, verdict, tag = "screen_off_upload upload_spike")
                }
            }
        }
    }

    fun onNotificationArrived(context: Context) {
        val appContext = context.applicationContext
        val (startTx, startRx) = readExternalTxRx(appContext) ?: return
        val startAt = System.currentTimeMillis()

        pendingNotifCheck?.cancel(false)
        pendingNotifCheck = scheduler.schedule({
            runCatching {
                val (endTx, endRx) = readExternalTxRx(appContext) ?: return@runCatching
                val nowMs = System.currentTimeMillis()
                val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val isScreenOff = pm?.isInteractive == false
                val deltaTx = (endTx - startTx).coerceAtLeast(0L)
                val deltaRx = (endRx - startRx).coerceAtLeast(0L)
                val verdict = evaluateUploadDelta(deltaTx, deltaRx, nowMs - startAt, screenOff = isScreenOff)
                if (verdict.flagged) {
                    recordSpike(appContext, startAt, nowMs, deltaTx, verdict, tag = "notification background_upload traffic_spike")
                }
            }
        }, POST_NOTIF_DELAY_SEC, TimeUnit.SECONDS)
    }

    private fun recordSpike(
        context: Context,
        startMs: Long,
        endMs: Long,
        deltaTxBytes: Long,
        verdict: SpikeVerdict,
        tag: String
    ) {
        val prevAlert = lastAlertAtMs.get()
        if (endMs - prevAlert < ALERT_COOLDOWN_MS) return
        if (!lastAlertAtMs.compareAndSet(prevAlert, endMs)) return

        val topUploader = findTopUploaderPackage(context, startMs, endMs)
        val uploaderNote = if (topUploader != null) " Top uploader: $topUploader." else ""
        val sizeStr = formatBytes(deltaTxBytes)

        val dao = SecurityDatabase.getInstance(context).dao
        dao.insertLog(
            SecurityLogEntity(
                timestamp = endMs,
                category = SecurityCategory.WIFI,
                severity = verdict.severity,
                title = "Background upload spike ($sizeStr)",
                details = "${verdict.reason}.$uploaderNote ($tag)",
                isResolved = false
            )
        )
        runCatching { SecurityViewModel.getInstance(context).recomputeScore() }
        CyberBrainRuntime.refreshTrustAndCorrelateAsync(
            context = context,
            extraSignalType = tag,
            extraDetail = "${verdict.reason}$uploaderNote",
            extraSeverity = verdict.severity
        )
    }

    private fun readExternalTxRx(context: Context): Pair<Long, Long>? {
        val totalTx = TrafficStats.getTotalTxBytes()
        val totalRx = TrafficStats.getTotalRxBytes()
        if (totalTx == TrafficStats.UNSUPPORTED.toLong() || totalRx == TrafficStats.UNSUPPORTED.toLong()) {
            return null
        }
        val uid = Process.myUid()
        val myTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
        val myRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
        return (totalTx - myTx).coerceAtLeast(0L) to (totalRx - myRx).coerceAtLeast(0L)
    }

    @Suppress("DEPRECATION")
    private fun findTopUploaderPackage(context: Context, startMs: Long, endMs: Long): String? {
        return runCatching {
            val nsm = context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager ?: return null
            val pm = context.packageManager
            val myUid = Process.myUid()
            val txByUid = HashMap<Int, Long>()

            fun collectForType(netType: Int) {
                runCatching {
                    nsm.querySummary(netType, null, startMs, endMs).use { stats ->
                        val bucket = NetworkStats.Bucket()
                        while (stats.hasNextBucket()) {
                            stats.getNextBucket(bucket)
                            if (bucket.uid > Process.FIRST_APPLICATION_UID && bucket.uid != myUid) {
                                txByUid[bucket.uid] = (txByUid[bucket.uid] ?: 0L) + bucket.txBytes
                            }
                        }
                    }
                }
            }

            collectForType(ConnectivityManager.TYPE_WIFI)
            collectForType(ConnectivityManager.TYPE_MOBILE)

            val top = txByUid.maxByOrNull { it.value }?.takeIf { it.value >= 250_000L } ?: return null
            val pkgs = pm.getPackagesForUid(top.key).orEmpty()
            val candidatePkg = pkgs.firstOrNull { pkg ->
                runCatching {
                    val ai = pm.getApplicationInfo(pkg, 0)
                    (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0
                }.getOrDefault(true)
            } ?: pkgs.firstOrNull() ?: return null

            val label = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(candidatePkg, 0)).toString()
            }.getOrDefault(candidatePkg)
            "$label (${formatBytes(top.value)})"
        }.getOrNull()
    }

    /** Pure-Kotlin upload spike threshold classifier safe for JVM unit tests. */
    fun evaluateUploadDelta(
        deltaTxBytes: Long,
        deltaRxBytes: Long,
        elapsedMs: Long,
        screenOff: Boolean
    ): SpikeVerdict {
        if (elapsedMs <= 0L || deltaTxBytes <= 0L) {
            return SpikeVerdict(false, "No significant upload", SecuritySeverity.INFO)
        }
        // Ignore pure downstream media streaming/downloads where upload is tiny ACK traffic (< 12% of RX)
        val asymmetricUpload = deltaRxBytes == 0L || (deltaTxBytes * 100L) / deltaRxBytes.coerceAtLeast(1L) >= 35L

        return when {
            screenOff && deltaTxBytes >= 2_000_000L && asymmetricUpload ->
                SpikeVerdict(true, "${formatBytes(deltaTxBytes)} uploaded while screen was OFF", SecuritySeverity.HIGH)
            screenOff && elapsedMs <= 180_000L && deltaTxBytes >= 750_000L && asymmetricUpload ->
                SpikeVerdict(true, "${formatBytes(deltaTxBytes)} uploaded shortly after alert (screen OFF)", SecuritySeverity.HIGH)
            !screenOff && elapsedMs <= 180_000L && deltaTxBytes >= 3_500_000L && asymmetricUpload ->
                SpikeVerdict(true, "${formatBytes(deltaTxBytes)} sudden upload burst (${elapsedMs / 1000L}s)", SecuritySeverity.MEDIUM)
            else ->
                SpikeVerdict(false, "Normal traffic baseline", SecuritySeverity.INFO)
        }
    }

    fun formatBytes(bytes: Long): String = when {
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1_024L -> "${bytes / 1_024L} KB"
        else -> "$bytes B"
    }
}
