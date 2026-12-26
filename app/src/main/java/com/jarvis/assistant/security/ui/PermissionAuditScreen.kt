package com.jarvis.assistant.security.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.domain.scanners.PermissionAuditor
import com.jarvis.assistant.ui.settings.JarvisCard
import com.jarvis.assistant.ui.settings.SettingsTopBar
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Filterable Obsidian HUD Permission Audit screen backed by PermissionAuditor.
 * Deep-links directly into Android App Settings to revoke risky permissions.
 */
@Composable
fun PermissionAuditScreen(
    viewModel: SecurityViewModel,
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current

    var loading by remember { mutableStateOf(true) }
    var apps by remember { mutableStateOf<List<PermissionAuditor.AuditedApp>>(emptyList()) }
    var filter by remember { mutableStateOf("ALL") }

    val filters = listOf("ALL", "HIGH RISK", "SMS", "CAMERA", "MIC", "LOCATION", "ACCESSIBILITY")

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            PermissionAuditor.auditInstalledApps(context)
        }
        apps = result
        loading = false
        val highCount = result.count { it.riskScore >= 60 }
        if (highCount > 0) {
            viewModel.logEvent(
                category = SecurityCategory.PERMISSION,
                severity = SecuritySeverity.MEDIUM,
                title = "Permission audit complete",
                details = "Found $highCount user app(s) with high-risk permission combos across ${result.size} audited apps."
            )
        }
    }

    val visibleApps = remember(apps, filter) {
        when (filter) {
            "HIGH RISK" -> apps.filter { it.riskScore >= 60 }
            "SMS" -> apps.filter { "Read SMS" in it.riskyPermissions }
            "CAMERA" -> apps.filter { "Camera" in it.riskyPermissions }
            "MIC" -> apps.filter { "Microphone" in it.riskyPermissions }
            "LOCATION" -> apps.filter { "Fine Location" in it.riskyPermissions }
            "ACCESSIBILITY" -> apps.filter { "Accessibility" in it.riskyPermissions || "Notif Listener" in it.riskyPermissions }
            else -> apps
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .padding(horizontal = 18.dp, vertical = 8.dp)
    ) {
        SettingsTopBar(title = "Permission Audit", backLabel = "back", onBack = onBack)

        Text(
            text = if (loading) "Scanning installed user apps..." else "${visibleApps.size} app(s) · Tap any card to review or revoke",
            style = JarvisTypography.bodySmall,
            color = palette.secondary
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.forEach { label ->
                val active = filter == label
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (active) palette.accent else palette.surfaceVariant)
                        .border(1.dp, if (active) palette.accent else palette.divider, RoundedCornerShape(20.dp))
                        .clickable { filter = label }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = label,
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = if (active) palette.primary else palette.secondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!loading && visibleApps.isEmpty()) {
            JarvisCard {
                Column(modifier = Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No matching risky apps", style = JarvisTypography.titleLight, color = palette.success)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Android restricts app visibility unless declared or allowed. Try another filter.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(visibleApps, key = { it.packageName }) { app ->
                    val riskColor = when {
                        app.riskScore >= 60 -> palette.accent
                        app.riskScore >= 36 -> palette.warning
                        else -> palette.cyan
                    }
                    JarvisCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:${app.packageName}")
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                }
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.appName,
                                        style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold),
                                        color = palette.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                                        color = palette.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(riskColor.copy(alpha = 0.16f))
                                        .border(1.dp, riskColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "RISK ${app.riskScore}",
                                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                        color = riskColor
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = app.riskyPermissions.joinToString(" · "),
                                style = JarvisTypography.bodySmall,
                                color = palette.secondary
                            )
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }
}
