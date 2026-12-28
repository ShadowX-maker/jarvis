package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.R
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.delay
import com.jarvis.assistant.ui.components.ambientScreenBackground

/**
 * Screen 19: Focus Mode — real circular countdown ring with atmospheric focus backdrop artwork.
 */
@Composable
fun FocusModeView(
    focusActive: Boolean,
    focusLabel: String,
    focusEndMs: Long,
    onStartFocus: (minutes: Int, label: String) -> Unit,
    onStopFocus: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val durations = listOf(15, 25, 45, 60)
    var selectedMinutes by remember { mutableIntStateOf(25) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(focusActive, focusEndMs) {
        while (focusActive && focusEndMs > System.currentTimeMillis()) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
        nowMs = System.currentTimeMillis()
    }

    val remainingMs = if (focusActive) (focusEndMs - nowMs).coerceAtLeast(0L) else selectedMinutes * 60_000L
    val totalMs = if (focusActive) {
        maxOf(remainingMs, selectedMinutes * 60_000L).coerceAtLeast(60_000L)
    } else {
        (selectedMinutes * 60_000L).coerceAtLeast(60_000L)
    }
    val progress = if (focusActive) (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) else 1f
    val mins = (remainingMs / 60_000L).toInt()
    val secs = ((remainingMs % 60_000L) / 1000L).toInt()
    val timeText = String.format("%02d:%02d", mins, secs)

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
            SettingsTopBar(title = "Focus Mode", onBack = onBack)

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (focusActive) focusLabel.ifBlank { "Deep Focus" } else "Ready for deep work",
                style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (focusActive) palette.cyan else palette.secondary
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Glowing crimson circular countdown ring with real atmospheric backdrop
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(244.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(204.dp)
                        .clip(CircleShape)
                ) {
                    Image(
                        painter = painterResource(R.drawable.focus_backdrop),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.48f))
                    )
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 12.dp.toPx()
                    val inset = strokeW / 2f + 10.dp.toPx()
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                palette.accent.copy(alpha = if (focusActive) 0.16f else 0.08f),
                                Color.Transparent
                            )
                        )
                    )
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
                            colors = listOf(palette.accent, palette.cyan, palette.accent)
                        ),
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = timeText,
                        style = JarvisTypography.displayTitle.copy(
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (focusActive) "ACTIVE SESSION" else "DEEP FOCUS",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = if (focusActive) palette.success else palette.textMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Quick duration pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                durations.forEach { d ->
                    val selected = selectedMinutes == d
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (selected) palette.accentContainer else palette.surfaceVariant)
                            .border(
                                1.dp,
                                if (selected) palette.accent else palette.divider,
                                RoundedCornerShape(24.dp)
                            )
                            .clickable { selectedMinutes = d }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = "${d}m",
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) palette.cyan else palette.secondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Start / Stop controls
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (focusActive) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.stopBg)
                            .border(1.dp, palette.stopFg.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                            .clickable(onClick = onStopFocus)
                            .padding(horizontal = 28.dp, vertical = 14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = JarvisIcons.StopSquare,
                                contentDescription = "Stop Focus",
                                tint = palette.stopFg,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Stop Session",
                                style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.stopFg
                            )
                        }
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(palette.accent)
                            .clickable { onStartFocus(selectedMinutes, "Deep Focus") }
                            .padding(horizontal = 32.dp, vertical = 14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = JarvisIcons.Skills,
                                contentDescription = "Start Focus",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Start ${selectedMinutes}m Focus",
                                style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            JarvisCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "FOCUS COACHING",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = palette.cyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Ask Friday \"check my focus\" anytime or say \"stop focus\" to end early. Usage-based distraction alerts work when Usage Access is granted in Privacy Shield.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.HOME,
            onSelectTab = onSelectNavTab
        )
    }
}
