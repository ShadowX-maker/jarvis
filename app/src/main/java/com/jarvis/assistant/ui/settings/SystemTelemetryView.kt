package com.jarvis.assistant.ui.settings

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.util.Locale
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard

private data class TelemetrySnapshot(
    val batteryPct: Int,
    val charging: Boolean,
    val batteryTempC: Float,
    val storageUsedGb: Float,
    val storageTotalGb: Float,
    val ramUsedGb: Float,
    val ramTotalGb: Float,
    val networkLabel: String,
    val uptimeLabel: String
) {
    val storagePct: Int get() = if (storageTotalGb > 0f) ((storageUsedGb / storageTotalGb) * 100f).toInt().coerceIn(0, 100) else 0
    val ramPct: Int get() = if (ramTotalGb > 0f) ((ramUsedGb / ramTotalGb) * 100f).toInt().coerceIn(0, 100) else 0
}

/**
 * Screen 25: System Telemetry — 100% real Android hardware metrics (Battery, StatFs, ActivityManager RAM, Network, Uptime).
 */
@Composable
fun SystemTelemetryView(
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val snap = remember(context) { readTelemetry(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SettingsTopBar(title = "System Health", onBack = onBack)

            Spacer(modifier = Modifier.height(8.dp))

            // Circular Battery Gauge
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(180.dp)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 12.dp.toPx()
                    val inset = strokeW / 2f + 6.dp.toPx()
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)

                    drawArc(
                        color = palette.divider,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                if (snap.batteryPct <= 20) palette.warning else palette.accent,
                                palette.cyan,
                                palette.accent
                            )
                        ),
                        startAngle = -90f,
                        sweepAngle = 360f * (snap.batteryPct / 100f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${snap.batteryPct}%",
                        style = JarvisTypography.displayTitle.copy(fontSize = 36.sp, fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Text(
                        text = if (snap.charging) "CHARGING" else "BATTERY",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = if (snap.charging) palette.success else palette.secondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 2x2 real metric bento grid
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TelemetryTile(
                    title = "STORAGE",
                    value = String.format(Locale.US, "%.1f / %.0f GB", snap.storageUsedGb, snap.storageTotalGb),
                    sub = "${snap.storagePct}% used",
                    modifier = Modifier.weight(1f)
                )
                TelemetryTile(
                    title = "MEMORY",
                    value = String.format(Locale.US, "%.1f / %.1f GB", snap.ramUsedGb, snap.ramTotalGb),
                    sub = "${snap.ramPct}% active",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TelemetryTile(
                    title = "NETWORK",
                    value = snap.networkLabel,
                    sub = if (snap.networkLabel == "Offline") "Local tools active" else "Online",
                    modifier = Modifier.weight(1f)
                )
                TelemetryTile(
                    title = "UPTIME",
                    value = snap.uptimeLabel,
                    sub = String.format(Locale.US, "Temp %.1f°C", snap.batteryTempC),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Real utilization bar chart
            JarvisCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "LIVE RESOURCE SNAPSHOT",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = palette.cyan
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    val metrics = listOf(
                        "Battery" to snap.batteryPct,
                        "RAM" to snap.ramPct,
                        "Storage" to snap.storagePct,
                        "Network" to if (snap.networkLabel == "Offline") 0 else 100
                    )
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                    ) {
                        val count = metrics.size
                        val slotW = size.width / count
                        val barW = slotW * 0.44f
                        metrics.forEachIndexed { i, (_, pct) ->
                            val x = i * slotW + (slotW - barW) / 2f
                            drawRoundRect(
                                color = palette.divider,
                                topLeft = Offset(x, 0f),
                                size = Size(barW, size.height),
                                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            )
                            val fillH = (size.height * (pct.coerceIn(0, 100) / 100f)).coerceAtLeast(4.dp.toPx())
                            drawRoundRect(
                                color = when (i) {
                                    0 -> palette.success
                                    3 -> palette.cyan
                                    else -> palette.accent
                                },
                                topLeft = Offset(x, size.height - fillH),
                                size = Size(barW, fillH),
                                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        metrics.forEach { (label, pct) ->
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "$pct%",
                                    style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.primary
                                )
                                Text(
                                    text = label,
                                    style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                                    color = palette.secondary
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            com.jarvis.assistant.core.governor.ui.ApiProviderManagerCard()
            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.SETTINGS,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun TelemetryTile(
    title: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = modifier
            .premiumGlassCard(cornerRadius = 16.dp)
            .padding(14.dp)
    ) {
        Text(
            text = title,
            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
            color = palette.textMuted
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = palette.primary,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = sub,
            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
            color = palette.secondary,
            maxLines = 1
        )
    }
}

private fun readTelemetry(context: Context): TelemetrySnapshot {
    val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0
    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val tempC = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f

    val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
    val gbDiv = 1024f * 1024f * 1024f
    val totalStorage = if (stat != null) (stat.totalBytes / gbDiv) else 0f
    val freeStorage = if (stat != null) (stat.availableBytes / gbDiv) else 0f
    val usedStorage = (totalStorage - freeStorage).coerceAtLeast(0f)

    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am.getMemoryInfo(memInfo)
    val totalRam = memInfo.totalMem / gbDiv
    val availRam = memInfo.availMem / gbDiv
    val usedRam = (totalRam - availRam).coerceAtLeast(0f)

    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val netLabel = runCatching {
        val active = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(active)
        when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }
    }.getOrDefault("Unknown")

    val uptimeMin = (SystemClock.elapsedRealtime() / 60_000L).toInt()
    val upH = uptimeMin / 60
    val upM = uptimeMin % 60
    val uptimeLabel = if (upH >= 24) "${upH / 24}d ${upH % 24}h" else "${upH}h ${upM}m"

    return TelemetrySnapshot(
        batteryPct = pct,
        charging = charging,
        batteryTempC = tempC,
        storageUsedGb = usedStorage,
        storageTotalGb = totalStorage,
        ramUsedGb = usedRam,
        ramTotalGb = totalRam,
        networkLabel = netLabel,
        uptimeLabel = uptimeLabel
    )
}
