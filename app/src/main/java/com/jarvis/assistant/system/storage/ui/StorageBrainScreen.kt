package com.jarvis.assistant.system.storage.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoSettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import com.jarvis.assistant.system.storage.CleanupSuggestion
import com.jarvis.assistant.system.storage.DuplicateAndBloatEngine
import com.jarvis.assistant.system.storage.PredictiveStorageForecaster
import com.jarvis.assistant.system.storage.SafeCleanupExecutor
import com.jarvis.assistant.system.storage.StorageDeepAnalyzer
import com.jarvis.assistant.system.storage.StorageForecast
import com.jarvis.assistant.system.storage.StorageSummary
import com.jarvis.assistant.system.storage.agi.DevJunkCleaner
import com.jarvis.assistant.system.storage.agi.FlashHealthMonitor
import com.jarvis.assistant.system.storage.agi.SmartVaultCompressor
import com.jarvis.assistant.system.storage.agi.StorageRoiRanker
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StorageBrainScreen(
    onBack: () -> Unit,
    onOpenFileManager: () -> Unit = {}
) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val scope = rememberCoroutineScope()

    var summary by remember { mutableStateOf<StorageSummary?>(null) }
    var forecast by remember { mutableStateOf<StorageForecast?>(null) }
    var suggestions by remember { mutableStateOf<List<CleanupSuggestion>>(emptyList()) }
    var coldApps by remember { mutableStateOf<StorageRoiRanker.RoiReport?>(null) }
    var videoReport by remember { mutableStateOf<SmartVaultCompressor.CompressorReport?>(null) }
    var devJunk by remember { mutableStateOf<DevJunkCleaner.JunkScanResult?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var pendingCleanup by remember { mutableStateOf<CleanupSuggestion?>(null) }

    fun scanAll() {
        scope.launch {
            isLoading = true
            val res = withContext(Dispatchers.IO) {
                val sum = StorageDeepAnalyzer.analyze()
                val fc = PredictiveStorageForecaster.recordAndForecast(context, sum.totalBytes, sum.freeBytes)
                val plan = DuplicateAndBloatEngine.buildSafeCleanupPlan()
                val roi = StorageRoiRanker.findColdApps(context)
                val vids = SmartVaultCompressor.scanOversizedVideos()
                val junk = DevJunkCleaner.scan()
                listOf(sum, fc, plan, roi, vids, junk)
            }
            @Suppress("UNCHECKED_CAST")
            summary = res[0] as StorageSummary
            forecast = res[1] as StorageForecast
            @Suppress("UNCHECKED_CAST")
            suggestions = res[2] as List<CleanupSuggestion>
            coldApps = res[3] as StorageRoiRanker.RoiReport
            videoReport = res[4] as SmartVaultCompressor.CompressorReport
            devJunk = res[5] as DevJunkCleaner.JunkScanResult
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { scanAll() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.primary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Autonomous Storage Brain",
                    color = palette.primary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Zero-root · Confirm-gated Cleanup",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = onOpenFileManager) {
                Icon(Icons.Default.FolderOpen, contentDescription = "File Manager", tint = palette.warning)
            }
            IconButton(onClick = { scanAll() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Rescan", tint = palette.accent)
            }
        }

        statusMessage?.let { msg ->
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .premiumGlassCard(cornerRadius = 12.dp, accentColor = palette.success)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(msg, color = palette.primary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(
                    "OK",
                    color = palette.success,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { statusMessage = null }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (isLoading && summary == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.accent)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Health Hero Card
                summary?.let { sum ->
                    item {
                        val health = FlashHealthMonitor.evaluate(sum.totalBytes, sum.freeBytes)
                        val accent = when (health.status) {
                            FlashHealthMonitor.Status.CRITICAL_LAG_RISK -> palette.error
                            FlashHealthMonitor.Status.WATCH -> palette.warning
                            FlashHealthMonitor.Status.OPTIMAL -> palette.success
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumGlassCard(cornerRadius = 18.dp, activeGlow = true, accentColor = accent)
                                .padding(16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Storage, contentDescription = null, tint = accent)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${sum.usedPercent}% Used · ${FileOperationsEngine.formatBytes(sum.freeBytes)} Free",
                                        color = palette.primary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = health.headline,
                                        color = accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            LinearProgressIndicator(
                                progress = { sum.usedPercent / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                color = accent,
                                trackColor = palette.divider
                            )
                            forecast?.let { fc ->
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(fc.message, color = palette.secondary, fontSize = 11.sp)
                            }
                        }
                    }

                    // Category breakdown
                    if (sum.categories.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .premiumGlassCard(cornerRadius = 14.dp)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("CATEGORY BREAKDOWN", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                sum.categories.forEach { cat ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${cat.label} (${cat.fileCount})", color = palette.primary, fontSize = 12.sp)
                                        Text(FileOperationsEngine.formatBytes(cat.bytes), color = palette.secondary, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Safe Cleanup Suggestions
                item {
                    Text(
                        text = "SAFE CLEANUP PLAN",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (suggestions.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumGlassCard(cornerRadius = 14.dp)
                                .padding(14.dp)
                        ) {
                            Text("Abhi koi leftover APK, duplicate, ya junk nahi mila.", color = palette.success, fontSize = 12.sp)
                        }
                    }
                } else {
                    items(suggestions, key = { it.category.name }) { s ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumGlassCard(cornerRadius = 14.dp, accentColor = palette.warning)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.CleaningServices, contentDescription = null, tint = palette.warning, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.title, color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(s.reason, color = palette.textMuted, fontSize = 11.sp)
                            }
                            Button(
                                onClick = { pendingCleanup = s },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                            ) {
                                Text(FileOperationsEngine.formatBytes(s.reclaimableBytes), fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Oversized Old Videos card
                videoReport?.takeIf { it.candidates.isNotEmpty() }?.let { vr ->
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumGlassCard(cornerRadius = 14.dp, accentColor = palette.cyan)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.VideoSettings, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${vr.candidates.size} oversized old video(s)", color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Est. ${FileOperationsEngine.formatBytes(vr.totalEstimatedSavedBytes)} savable (>50MB, >14d)", color = palette.textMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Dev Junk card
                devJunk?.takeIf { it.files.isNotEmpty() }?.let { dj ->
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumGlassCard(cornerRadius = 14.dp)
                                .padding(12.dp)
                        ) {
                            Text("DEV JUNK ISOLATED", color = palette.textMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "${dj.files.size} file(s) · ${FileOperationsEngine.formatBytes(dj.totalBytes)} (${dj.categoryBreakdown.keys.joinToString(", ")})",
                                color = palette.primary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // Cold Apps ROI
                coldApps?.takeIf { it.coldApps.isNotEmpty() }?.let { roi ->
                    item {
                        Text(
                            text = "COLD APPS ROI (LARGE / UNUSED 30D+)",
                            color = palette.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(roi.coldApps.take(8), key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumGlassCard(cornerRadius = 14.dp)
                                .clickable { StorageRoiRanker.openAppSettings(context, app.packageName) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    text = if (app.daysUnused > 0) "Unused ${app.daysUnused} days · Tap for App Info" else "Tap to manage",
                                    color = palette.textMuted,
                                    fontSize = 11.sp
                                )
                            }
                            Text(FileOperationsEngine.formatBytes(app.totalBytes), color = palette.warning, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    pendingCleanup?.let { s ->
        AlertDialog(
            onDismissRequest = { pendingCleanup = null },
            title = { Text("Confirm Safe Cleanup") },
            text = {
                Text("${s.title} (${FileOperationsEngine.formatBytes(s.reclaimableBytes)}) delete karne ke liye confirm karein. ${s.reason}. Action DecisionAuditTrail mein log hoga.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = s
                        pendingCleanup = null
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                SafeCleanupExecutor.execute(context, target, userConfirmed = true)
                            }
                            statusMessage = res.message
                            scanAll()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.error)
                ) { Text("Clean Now") }
            },
            dismissButton = {
                TextButton(onClick = { pendingCleanup = null }) { Text("Cancel") }
            }
        )
    }
}
