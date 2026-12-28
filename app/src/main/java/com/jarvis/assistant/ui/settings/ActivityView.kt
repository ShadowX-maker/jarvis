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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.RecentConversationStore
import com.jarvis.assistant.data.TranscriptBuffer
import com.jarvis.assistant.tools.ToolDispatcher
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlin.math.PI
import kotlin.math.sin
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard

/**
 * F.R.I.D.A.Y. v4.5 — Screen 02: Live Voice & Chat ("Speech-to-Speech Processing").
 * Minimal active session header with crimson equalizer bars, dark glass chat bubbles
 * (live transcript + 48h persistent buffer fallback), large glowing crimson audio waveform,
 * inline agent status pill, and 5-button voice control dock.
 */
@Composable
fun ActivityView(
    transcript: List<TranscriptBuffer.TranscriptEntry>,
    auditLog: List<ToolDispatcher.AuditEntry>,
    onClear: () -> Unit,
    onOpenSkillsTab: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit,
    recentTurns: List<RecentConversationStore.ChatTurn> = emptyList(),
    sessionActive: Boolean = false,
    micMuted: Boolean = false,
    audioLevel: Float = 0f,
    activeToolLabel: String? = null,
    activeModelShortLabel: String = "Auto",
    onToggleSession: () -> Unit = {},
    onToggleMute: () -> Unit = {},
    onOpenWorkflow: () -> Unit = onOpenSkillsTab,
    onOpenSchedule: () -> Unit = { onSelectNavTab(JarvisNavTab.PROACTIVE) },
    recentDocs: List<com.jarvis.assistant.documents.GeneratedDocument> = emptyList(),
    onOpenDocument: (com.jarvis.assistant.documents.GeneratedDocument) -> Unit = {},
    onShareDocument: (com.jarvis.assistant.documents.GeneratedDocument) -> Unit = {},
    onSendDocWhatsApp: (com.jarvis.assistant.documents.GeneratedDocument) -> Unit = {}
) {
    val palette = LocalJarvisPalette.current
    val nowMs = remember(transcript.size, recentTurns.size) { System.currentTimeMillis() }

    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(sessionActive) {
        var last = 0L
        while (true) {
            withFrameNanos { ns ->
                if (last != 0L) {
                    val dt = ((ns - last) / 1_000_000_000f).coerceAtMost(0.05f)
                    phase += dt * (if (sessionActive) 4.2f else 1.4f)
                }
                last = ns
            }
        }
    }

    // Build chronological chat bubbles: live transcript first, otherwise recent 48h buffer.
    val bubbles = remember(transcript, recentTurns, nowMs) {
        if (transcript.isNotEmpty()) {
            transcript.take(12).reversed().map { entry ->
                Triple(
                    entry.speaker == TranscriptBuffer.Speaker.USER,
                    entry.text,
                    RecentConversationStore.formatRelativeAge((nowMs - entry.timestampMs).coerceAtLeast(0L))
                )
            }
        } else {
            recentTurns.takeLast(6).flatMap { turn ->
                val age = RecentConversationStore.formatRelativeAge((nowMs - turn.timestampMs).coerceAtLeast(0L))
                buildList {
                    if (turn.userText.isNotBlank()) add(Triple(true, turn.userText, age))
                    if (turn.assistantText.isNotBlank()) add(Triple(false, turn.assistantText, age))
                }
            }
        }
    }

    val statusPillText = when {
        !activeToolLabel.isNullOrBlank() -> "Agent Running: $activeToolLabel"
        sessionActive && micMuted -> "Mic Muted · Tap to unmute"
        sessionActive -> "Active Session · Listening ($activeModelShortLabel)"
        auditLog.isNotEmpty() -> "Last Tool: ${auditLog.last().tool} · ${if (auditLog.last().ok) "OK" else "Retry"}"
        else -> "Agent Ready · $activeModelShortLabel"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .statusBarsPadding()
    ) {
        // Header: back | "Friday · Active Session" | live crimson equalizer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack)
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
                Icon(
                    imageVector = JarvisIcons.Back,
                    contentDescription = "Back",
                    tint = palette.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (sessionActive) "Friday · Active Session" else "Friday · Live Voice",
                        style = JarvisTypography.titleLight.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$activeModelShortLabel · Speech-to-Speech",
                        style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                        color = palette.secondary
                    )
                }
            }

            // Live crimson equalizer bars
            Canvas(
                modifier = Modifier
                    .width(42.dp)
                    .height(22.dp)
            ) {
                val barCount = 7
                val step = size.width / barCount
                val midY = size.height / 2f
                val amp = if (sessionActive) 0.5f + audioLevel.coerceIn(0f, 1f) * 0.5f else 0.35f
                for (i in 0 until barCount) {
                    val hFrac = (0.28f + 0.72f * kotlin.math.abs(sin(phase + i * 0.85f))) * amp
                    val barH = (size.height * hFrac).coerceAtLeast(4.dp.toPx())
                    val x = i * step + step * 0.5f
                    drawLine(
                        color = if (i % 2 == 0) palette.accent else palette.cyan,
                        start = Offset(x, midY - barH / 2f),
                        end = Offset(x, midY + barH / 2f),
                        strokeWidth = 2.4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        // Scrollable chat bubbles
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (recentDocs.isNotEmpty()) {
                Text(
                    text = "GENERATED DOCUMENTS (${recentDocs.size})",
                    style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = palette.cyan
                )
                recentDocs.take(3).forEach { doc ->
                    com.jarvis.assistant.ui.components.DocumentPreviewCard(
                        doc = doc,
                        onOpen = { onOpenDocument(doc) },
                        onShare = { onShareDocument(doc) },
                        onSendWhatsApp = { onSendDocWhatsApp(doc) },
                        onDismiss = { com.jarvis.assistant.documents.DocumentStorage.dismissLatest() }
                    )
                }
            }
            if (bubbles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp)
                        .premiumGlassCard(cornerRadius = 18.dp)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Tap the glowing red mic button below to talk with Friday. Your last 48h turns stay available here automatically.",
                        style = JarvisTypography.bodySmall.copy(fontSize = 13.sp),
                        color = palette.secondary
                    )
                }
            } else {
                bubbles.forEach { (isUser, text, age) ->
                    Column(
                        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 285.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 18.dp,
                                        topEnd = 18.dp,
                                        bottomStart = if (isUser) 18.dp else 4.dp,
                                        bottomEnd = if (isUser) 4.dp else 18.dp
                                    )
                                )
                                .background(if (isUser) palette.surfaceElevated else palette.surfaceVariant)
                                .border(
                                    1.dp,
                                    if (isUser) palette.primary.copy(alpha = 0.08f)
                                    else palette.accent.copy(alpha = 0.28f),
                                    RoundedCornerShape(
                                        topStart = 18.dp,
                                        topEnd = 18.dp,
                                        bottomStart = if (isUser) 18.dp else 4.dp,
                                        bottomEnd = if (isUser) 4.dp else 18.dp
                                    )
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = text,
                                style = JarvisTypography.bodyLight.copy(fontSize = 13.sp, lineHeight = 18.sp),
                                color = palette.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = age,
                            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                            color = palette.secondary.copy(alpha = 0.7f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        // Large glowing crimson multi-layered audio waveform (exact mockup centerpiece!)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .padding(horizontal = 6.dp)
        ) {
            val w = size.width
            val h = size.height
            val midY = h / 2f
            val baseAmp = if (sessionActive) (0.35f + audioLevel.coerceIn(0f, 1f) * 0.65f) else 0.28f

            // Ambient radial center glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.accent.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(w / 2f, midY),
                    radius = w * 0.36f
                ),
                radius = w * 0.36f,
                center = Offset(w / 2f, midY)
            )

            // Draw 3 mirrored wave ribbons
            val layers = listOf(
                Triple(1.0f, 0.26f, 1.0f),
                Triple(0.75f, 0.50f, 1.6f),
                Triple(0.45f, 0.92f, 2.2f)
            )
            layers.forEachIndexed { idx, (ampScale, alpha, freqBoost) ->
                val upper = Path()
                val fill = Path()
                val steps = 80
                for (i in 0..steps) {
                    val t = i / steps.toFloat()
                    val x = t * w
                    val envelope = sin(t * PI).toFloat()
                    val env2 = envelope * envelope
                    val wave = sin((t * 10f * freqBoost) + phase + idx * 0.9f)
                    val yOff = wave * (h * 0.42f) * baseAmp * ampScale * env2
                    if (i == 0) {
                        upper.moveTo(x, midY - kotlin.math.abs(yOff))
                        fill.moveTo(x, midY)
                    } else {
                        upper.lineTo(x, midY - kotlin.math.abs(yOff))
                    }
                    fill.lineTo(x, midY - kotlin.math.abs(yOff))
                }
                for (i in steps downTo 0) {
                    val t = i / steps.toFloat()
                    val x = t * w
                    val envelope = sin(t * PI).toFloat()
                    val env2 = envelope * envelope
                    val wave = sin((t * 10f * freqBoost) + phase + idx * 0.9f)
                    val yOff = wave * (h * 0.42f) * baseAmp * ampScale * env2
                    fill.lineTo(x, midY + kotlin.math.abs(yOff))
                }
                fill.close()
                drawPath(
                    path = fill,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            palette.accent.copy(alpha = alpha * 0.38f),
                            palette.cyan.copy(alpha = alpha * 0.55f),
                            palette.accent.copy(alpha = alpha * 0.38f),
                            Color.Transparent
                        )
                    )
                )
                drawPath(
                    path = upper,
                    color = palette.cyan.copy(alpha = alpha * 0.7f),
                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Inline Agent Status Pill (matching mockup)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.accentContainer.copy(alpha = 0.75f))
                .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                .clickable(onClick = onOpenWorkflow)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = statusPillText,
                    style = JarvisTypography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = palette.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Bottom 5-button docked voice controls (Chat | Mute | BIG GLOWING RED MIC/STOP | Flow | Clear)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.background)
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DockIconButton(
                icon = JarvisIcons.History,
                label = "Clear",
                active = false,
                onClick = onClear
            )
            DockIconButton(
                icon = if (micMuted) JarvisIcons.MicOff else JarvisIcons.Mic,
                label = if (micMuted) "Unmute" else "Mute",
                active = micMuted,
                onClick = onToggleMute
            )
            // Elevated center glowing crimson Stop/Mic circle
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(palette.accent.copy(alpha = 0.22f))
                    .border(1.5.dp, palette.accent.copy(alpha = 0.7f), CircleShape)
                    .clickable(onClick = onToggleSession)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(palette.cyan, palette.accent)
                            )
                        )
                ) {
                    Icon(
                        imageVector = if (sessionActive) JarvisIcons.StopSquare else JarvisIcons.Mic,
                        contentDescription = if (sessionActive) "Stop" else "Speak",
                        tint = Color.White,
                        modifier = Modifier.size(if (sessionActive) 18.dp else 22.dp)
                    )
                }
            }
            DockIconButton(
                icon = JarvisIcons.Tool,
                label = "Flow",
                active = false,
                onClick = onOpenWorkflow
            )
            DockIconButton(
                icon = JarvisIcons.Bell,
                label = "Tasks",
                active = false,
                onClick = onOpenSchedule
            )
        }
    }
}

@Composable
private fun DockIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) palette.accent else palette.secondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(fontSize = 10.sp),
            color = if (active) palette.accent else palette.secondary
        )
    }
}
