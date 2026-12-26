package com.jarvis.assistant.security.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 7-day chronological Incident Log Timeline with severity badges, category filters,
 * resolve action, export JSON, and clear controls.
 */
@Composable
fun IncidentLogTimeline(
    logs: List<SecurityLogEntity>,
    onResolveLog: (Long) -> Unit,
    onExportJson: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    val timeFmt = remember { SimpleDateFormat("MMM d · HH:mm", Locale.US) }
    var filter by remember { mutableStateOf("ALL") }

    val filters = listOf("ALL", SecuritySeverity.CRITICAL, SecuritySeverity.HIGH, SecuritySeverity.MEDIUM, SecuritySeverity.INFO)
    val filtered = remember(logs, filter) {
        if (filter == "ALL") logs else logs.filter { it.severity == filter }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "7-DAY INCIDENT LOG (${filtered.size})",
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = palette.cyan
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Export",
                    style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                    color = palette.cyan,
                    modifier = Modifier.clickable(onClick = onExportJson)
                )
                if (logs.isNotEmpty()) {
                    Text(
                        text = "Clear",
                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                        color = palette.stopFg,
                        modifier = Modifier.clickable(onClick = onClearLogs)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            filters.forEach { f ->
                val selected = filter == f
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) palette.accent else palette.surfaceVariant)
                        .border(1.dp, if (selected) palette.accent else palette.divider, RoundedCornerShape(999.dp))
                        .clickable { filter = f }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = f,
                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                        color = if (selected) Color.White else palette.secondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Text(
                    text = "No security incidents recorded in the last 7 days.",
                    style = JarvisTypography.bodySmall,
                    color = palette.secondary
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filtered.take(25).forEach { log ->
                    val dotColor = when (log.severity) {
                        SecuritySeverity.CRITICAL, SecuritySeverity.HIGH -> palette.accent
                        SecuritySeverity.MEDIUM -> palette.warning
                        SecuritySeverity.LOW -> palette.cyan
                        else -> palette.success
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceVariant)
                            .border(
                                1.dp,
                                if (!log.isResolved && (log.severity == SecuritySeverity.HIGH || log.severity == SecuritySeverity.CRITICAL))
                                    palette.accent.copy(alpha = 0.45f)
                                else palette.divider,
                                RoundedCornerShape(14.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 5.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (log.isResolved) palette.textMuted else dotColor)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${log.category} · ${log.severity}",
                                    style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = if (log.isResolved) palette.textMuted else dotColor
                                )
                                Text(
                                    text = timeFmt.format(Date(log.timestamp)),
                                    style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                                    color = palette.textMuted
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = log.title,
                                style = JarvisTypography.bodyLight.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                color = if (log.isResolved) palette.secondary else palette.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (log.details.isNotBlank()) {
                                Text(
                                    text = log.details,
                                    style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                                    color = palette.secondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (!log.isResolved) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Resolve",
                                style = JarvisTypography.labelMedium.copy(fontSize = 10.sp),
                                color = palette.success,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onResolveLog(log.id) }
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
