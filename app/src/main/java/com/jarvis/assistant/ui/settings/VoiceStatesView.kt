package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.TranscriptBuffer
import com.jarvis.assistant.ui.orb.FridayV5Orb
import com.jarvis.assistant.ui.orb.OrbState
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Dedicated fullscreen voice states matching F.R.I.D.A.Y. v5.0 Poster:
 * - Screen 12: LISTENING (full-width glowing crimson waveform + docked Mic/Cancel button)
 * - Screen 13: THINKING (pulsing 3D Fibonacci dot-matrix orb + Processing... pill)
 * - Screen 14: RESPONSE / DIALOGUE (transcript bubbles + inline tool chips + audio bar)
 */
@Composable
fun VoiceStatesView(
    orbState: OrbState,
    audioLevel: Float,
    micMuted: Boolean,
    speakerEnabled: Boolean,
    liveCaption: String,
    activeToolLabel: String?,
    activeModelLabel: String,
    transcript: List<TranscriptBuffer.TranscriptEntry>,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onStopOrToggleSession: () -> Unit,
    onOpenWorkflow: () -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalJarvisPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Minimal top header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(11.dp))
                    .clickable(onClick = onClose)
            ) {
                Icon(JarvisIcons.Back, contentDescription = "Back", tint = palette.primary, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "${orbState.name} · $activeModelLabel",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = palette.cyan
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(11.dp))
                    .clickable(onClick = onOpenWorkflow)
            ) {
                Icon(JarvisIcons.Tool, contentDescription = "Workflow", tint = palette.cyan, modifier = Modifier.size(17.dp))
            }
        }

        // Dynamic Body: Screen 12 (Listening) / Screen 13 (Thinking) / Screen 14 (Response/Dialogue)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            when (orbState) {
                OrbState.LISTENING -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (micMuted) "Mic Muted" else "Listening...",
                            style = JarvisTypography.displayTitle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                            color = palette.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = liveCaption.ifBlank { "Speak naturally, Boss — I'm listening." },
                            style = JarvisTypography.bodyLight,
                            color = palette.secondary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        Spacer(modifier = Modifier.height(34.dp))
                        FullWidthGlowingWaveform(audioLevel = audioLevel, color = palette.accent, highlight = palette.cyan)
                    }
                }

                OrbState.THINKING -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FridayV5Orb(state = OrbState.THINKING, audioLevel = audioLevel, size = 268.dp)
                        Spacer(modifier = Modifier.height(22.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.accentContainer)
                                .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 18.dp, vertical = 9.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = activeToolLabel ?: "Processing...",
                                style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.cyan
                            )
                        }
                    }
                }

                OrbState.SPEAKING, OrbState.STANDBY -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!activeToolLabel.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.accentContainer)
                                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Tool: $activeToolLabel",
                                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                                    color = palette.cyan
                                )
                            }
                        }

                        val items = transcript.takeLast(8)
                        if (items.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 60.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                FridayV5Orb(state = orbState, audioLevel = audioLevel, size = 236.dp)
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = liveCaption.ifBlank { "Ready for conversation." },
                                    style = JarvisTypography.bodyLight,
                                    color = palette.secondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            items.forEach { entry ->
                                val isUser = entry.speaker == TranscriptBuffer.Speaker.USER
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth(0.84f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (isUser) palette.surfaceElevated else palette.surfaceVariant)
                                            .border(
                                                1.dp,
                                                if (isUser) palette.divider else palette.accent.copy(alpha = 0.35f),
                                                RoundedCornerShape(16.dp)
                                            )
                                            .padding(horizontal = 14.dp, vertical = 11.dp)
                                    ) {
                                        Text(
                                            text = if (isUser) "BOSS" else "F.R.I.D.A.Y.",
                                            style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                            color = if (isUser) palette.textMuted else palette.cyan
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = entry.text,
                                            style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                                            color = palette.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Docked Voice Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VoiceDockIcon(
                icon = if (micMuted) JarvisIcons.MicOff else JarvisIcons.Mic,
                highlighted = micMuted,
                onClick = onToggleMute
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(palette.accent.copy(alpha = 0.2f))
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(palette.stopBg)
                        .border(2.dp, palette.accent, CircleShape)
                        .clickable(onClick = onStopOrToggleSession)
                ) {
                    Icon(
                        imageVector = JarvisIcons.StopSquare,
                        contentDescription = "End session",
                        tint = palette.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            VoiceDockIcon(
                icon = if (speakerEnabled) JarvisIcons.Speaker else JarvisIcons.SpeakerOff,
                highlighted = !speakerEnabled,
                onClick = onToggleSpeaker
            )
        }
    }
}

@Composable
private fun FullWidthGlowingWaveform(
    audioLevel: Float,
    color: Color,
    highlight: Color
) {
    var elapsed by remember { mutableFloatStateOf(0f) }
    val path = remember { Path() }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last == 0L) {
                    last = now
                    return@withFrameNanos
                }
                elapsed += ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
            }
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
    ) {
        val cy = size.height / 2f
        val gain = (0.35f + audioLevel.coerceIn(0f, 1f) * 0.85f)
        val samples = 96
        for (layer in 0 until 5) {
            val phase = layer * 0.9f
            val amp = size.height * (0.42f - layer * 0.065f) * gain
            path.reset()
            for (i in 0..samples) {
                val t = i.toFloat() / samples
                val x = t * size.width
                val env = (1f - abs(t - 0.5f) * 2f).coerceAtLeast(0f)
                val y = cy + sin(t * (6.5f + layer * 1.4f) * PI.toFloat() - elapsed * (4.2f + layer * 0.55f) + phase) * amp * env
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        color.copy(alpha = (0.9f - layer * 0.14f).coerceAtLeast(0.2f)),
                        highlight.copy(alpha = (0.95f - layer * 0.14f).coerceAtLeast(0.25f)),
                        color.copy(alpha = (0.9f - layer * 0.14f).coerceAtLeast(0.2f)),
                        Color.Transparent
                    )
                ),
                style = Stroke(width = (2.2f - layer * 0.3f).coerceAtLeast(0.8f).dp.toPx(), cap = StrokeCap.Round)
            )
        }
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, color.copy(alpha = 0.5f), Color.White.copy(alpha = 0.85f), color.copy(alpha = 0.5f), Color.Transparent)
            ),
            start = Offset(0f, cy),
            end = Offset(size.width, cy),
            strokeWidth = 1.2.dp.toPx()
        )
    }
}

@Composable
private fun VoiceDockIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (highlighted) palette.accentContainer else palette.surfaceVariant)
            .border(1.dp, if (highlighted) palette.accent else palette.divider, CircleShape)
            .clickable(onClick = onClick)
    ) {
        Icon(icon, contentDescription = null, tint = if (highlighted) palette.accent else palette.primary, modifier = Modifier.size(20.dp))
    }
}
