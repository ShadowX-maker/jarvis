package com.jarvis.assistant.core.agentic.ui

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
import androidx.compose.material3.CircularProgressIndicator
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
import com.jarvis.assistant.core.agentic.models.AgenticRunSnapshot
import com.jarvis.assistant.core.agentic.models.TaskStatus
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Compact Obsidian HUD overlay for multi-step Autonomous Agentic Brain runs.
 * Displays live sub-task status, Pause/Resume/Stop controls, explicit confirmation gate,
 * and collapses cleanly to a 1-line summary after completion.
 */
@Composable
fun AgenticPlanOverlayCard(
    snapshot: AgenticRunSnapshot,
    onTogglePause: () -> Unit,
    onAbort: () -> Unit,
    onConfirmStep: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    var expanded by remember(snapshot.goalId) { mutableStateOf(true) }

    val doneCount = snapshot.steps.count {
        it.status == TaskStatus.DONE || it.status == TaskStatus.RECOVERED
    }
    val headerBadge = when {
        snapshot.isFinished -> "DONE · $doneCount/${snapshot.steps.size}"
        snapshot.awaitingConfirmationStepId != null -> "CONFIRM"
        snapshot.isPaused -> "PAUSED"
        else -> "PLAN · $doneCount/${snapshot.steps.size}"
    }
    val headerColor = when {
        snapshot.awaitingConfirmationStepId != null -> palette.warning
        snapshot.isFinished && snapshot.steps.any { it.status == TaskStatus.FAILED } -> palette.error
        snapshot.isFinished -> palette.success
        snapshot.isPaused -> palette.warning
        else -> palette.accent
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = listOf(
                        palette.surfaceElevated.copy(alpha = 0.96f),
                        palette.surfaceVariant.copy(alpha = 0.92f)
                    )
                )
            )
            .border(
                1.dp,
                androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = listOf(
                        headerColor.copy(alpha = 0.65f),
                        palette.divider.copy(alpha = 0.65f)
                    )
                ),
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(headerColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headerBadge,
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = headerColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = snapshot.userGoal,
                        style = JarvisTypography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (!snapshot.isFinished) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OverlayActionChip(
                        label = if (snapshot.isPaused) "Resume" else "Pause",
                        tint = palette.warning,
                        onClick = onTogglePause
                    )
                    OverlayActionChip(
                        label = "Stop",
                        tint = palette.error,
                        onClick = onAbort
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OverlayActionChip(
                        label = if (expanded) "Hide" else "Steps",
                        tint = palette.secondary,
                        onClick = { expanded = !expanded }
                    )
                    OverlayActionChip(
                        label = "Close",
                        tint = palette.primary,
                        onClick = onDismiss
                    )
                }
            }
        }

        // Explicit confirmation gate prompt
        snapshot.confirmationPrompt?.let { prompt ->
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.warning.copy(alpha = 0.12f))
                    .border(1.dp, palette.warning.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(10.dp)
            ) {
                Text(
                    text = prompt,
                    style = JarvisTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = palette.primary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OverlayActionChip(
                        label = "Approve",
                        tint = palette.success,
                        filled = true,
                        onClick = { onConfirmStep(true) }
                    )
                    OverlayActionChip(
                        label = "Skip",
                        tint = palette.error,
                        onClick = { onConfirmStep(false) }
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                snapshot.steps.forEach { step ->
                    val statusTint = when (step.status) {
                        TaskStatus.DONE -> palette.success
                        TaskStatus.RECOVERED -> palette.cyan
                        TaskStatus.RUNNING -> palette.accent
                        TaskStatus.WAITING_CONFIRM -> palette.warning
                        TaskStatus.FAILED -> palette.error
                        TaskStatus.CANCELLED -> palette.textMuted
                        TaskStatus.PENDING -> palette.textMuted
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (step.status == TaskStatus.RUNNING) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = palette.accent
                                )
                            } else {
                                Text(
                                    text = when (step.status) {
                                        TaskStatus.DONE -> "✓"
                                        TaskStatus.RECOVERED -> "↻"
                                        TaskStatus.WAITING_CONFIRM -> "!"
                                        TaskStatus.FAILED -> "✕"
                                        TaskStatus.CANCELLED -> "–"
                                        else -> "·"
                                    },
                                    style = JarvisTypography.statusMono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                    color = statusTint
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = step.title,
                            style = JarvisTypography.bodySmall,
                            color = if (step.status == TaskStatus.PENDING) palette.secondary else palette.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (step.elapsedMs > 0L) {
                                "${"%.1f".format(step.elapsedMs / 1000f)}s"
                            } else {
                                step.status.name.take(4)
                            },
                            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                            color = statusTint,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (snapshot.isFinished && snapshot.finalSummary.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = snapshot.finalSummary,
                style = JarvisTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = palette.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OverlayActionChip(
    label: String,
    tint: Color,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (filled) tint.copy(alpha = 0.24f) else tint.copy(alpha = 0.12f))
            .border(1.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = tint,
            maxLines = 1
        )
    }
}
