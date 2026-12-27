package com.jarvis.assistant.agents.swarm.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.agents.swarm.AgentWorkerState
import com.jarvis.assistant.agents.swarm.SwarmAgentType
import com.jarvis.assistant.agents.swarm.SwarmRunSnapshot
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.util.Locale

/**
 * Compact Obsidian HUD card showing real-time parallel swarm progress, per-worker
 * status pills, elapsed timings, Abort Swarm cancel action, and collapsible done state.
 */
@Composable
fun SwarmStatusCard(
    snapshot: SwarmRunSnapshot,
    onAbort: () -> Unit,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    var expanded by remember(snapshot.runId) { mutableStateOf(true) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceVariant)
            .border(
                1.dp,
                if (snapshot.isFinished) palette.divider else palette.accent.copy(alpha = 0.55f),
                RoundedCornerShape(16.dp)
            )
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { if (snapshot.isFinished) expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                !snapshot.isFinished -> palette.accent
                                snapshot.failedCount > 0 -> palette.warning
                                else -> palette.success
                            }
                        )
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (snapshot.isFinished) {
                        "SWARM DONE · ${snapshot.completedCount}/${snapshot.totalTasks}"
                    } else {
                        "SWARM ACTIVE · ${snapshot.completedCount}/${snapshot.totalTasks} DONE"
                    },
                    color = palette.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            if (!snapshot.isFinished) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.stopBg)
                        .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onAbort)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Abort Swarm", color = palette.stopFg, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (expanded) "Hide" else "Show",
                        color = palette.secondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.clickable { expanded = !expanded }
                    )
                    Text(
                        "Close",
                        color = palette.secondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.clickable(onClick = onDismiss)
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                snapshot.workers.forEach { w ->
                    val badgeColor = when (w.state) {
                        AgentWorkerState.COMPLETED -> palette.success
                        AgentWorkerState.RUNNING -> palette.accent
                        AgentWorkerState.FAILED -> palette.warning
                        AgentWorkerState.CANCELLED -> palette.secondary
                        AgentWorkerState.QUEUED -> palette.textMuted
                    }
                    val badgeText = when {
                        w.state == AgentWorkerState.COMPLETED -> "DONE"
                        w.state == AgentWorkerState.FAILED && w.shortSummary == "TIMEOUT" -> "TIMEOUT"
                        else -> w.state.name
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.background)
                            .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = agentTag(w.agentType),
                            color = palette.secondary,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.width(32.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = w.title,
                                color = palette.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (w.shortSummary.isNotBlank()) {
                                Text(
                                    text = w.shortSummary,
                                    color = palette.secondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        if (w.elapsedMs > 0L) {
                            Text(
                                text = String.format(Locale.US, "%.1fs", w.elapsedMs / 1000.0),
                                color = palette.textMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(badgeColor.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badgeText,
                                color = badgeColor,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun agentTag(type: SwarmAgentType): String = when (type) {
    SwarmAgentType.RESEARCH -> "WEB"
    SwarmAgentType.DOCUMENT -> "DOC"
    SwarmAgentType.FILE_FINDER -> "FILE"
    SwarmAgentType.WHATSAPP -> "WA"
    SwarmAgentType.GOOGLE_WORKSPACE -> "GWS"
    SwarmAgentType.SYSTEM -> "SYS"
    SwarmAgentType.MEDIA -> "MED"
    SwarmAgentType.RIDE_BOOKING -> "RIDE"
    SwarmAgentType.MEMORY -> "MEM"
}
