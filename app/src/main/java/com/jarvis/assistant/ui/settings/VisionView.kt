package com.jarvis.assistant.ui.settings

import android.content.Intent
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.tools.CameraSnapshotActivity
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * F.R.I.D.A.Y. v4.5 — Screen 03: Multimodal Lens & Vision.
 * Obsidian glass viewfinder with glowing crimson corner brackets, reticle grid,
 * live voice-vision launch triggers (camera & screen), and honest scan status bar.
 */
@Composable
fun VisionView(
    accessibilityEnabled: Boolean,
    onStartVoiceVision: (String) -> Unit,
    onSaveNote: (String) -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    var selectedMode by remember { mutableStateOf("Inspect") }
    var statusText by remember { mutableStateOf("Ready to inspect camera frame or current screen.") }
    var savedBanner by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        // Header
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
                Text(
                    text = "Multimodal Lens & Vision",
                    style = JarvisTypography.titleLight.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = palette.primary
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), CircleShape)
                    .clickable {
                        runCatching {
                            context.startActivity(
                                Intent(context, CameraSnapshotActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                            statusText = "Camera lens launched for snapshot inspection."
                        }.onFailure {
                            statusText = "Ask Friday live to inspect via camera."
                        }
                    }
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    drawCircle(
                        color = palette.accent,
                        radius = size.minDimension * 0.42f,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx())
                    )
                    drawCircle(
                        color = palette.cyan,
                        radius = size.minDimension * 0.16f
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            // Viewfinder card with crisp glowing crimson brackets & technical grid
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF14171F),
                                Color(0xFF0C0E13),
                                Color(0xFF171114)
                            )
                        )
                    )
                    .border(1.dp, palette.divider, RoundedCornerShape(22.dp))
            ) {
                // Subtle reticle grid + corner brackets + target box
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val gridColor = palette.accent.copy(alpha = 0.08f)
                    for (i in 1..4) {
                        val x = w * i / 5f
                        drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    }
                    for (i in 1..4) {
                        val y = h * i / 5f
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    }

                    // Ambient scan glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.accent.copy(alpha = 0.18f), Color.Transparent),
                            center = Offset(w / 2f, h * 0.46f),
                            radius = w * 0.42f
                        ),
                        radius = w * 0.42f,
                        center = Offset(w / 2f, h * 0.46f)
                    )

                    // Outer crimson corner brackets
                    val pad = 20.dp.toPx()
                    val len = 30.dp.toPx()
                    val sw = 2.6.dp.toPx()
                    val c = palette.accent
                    // Top-left
                    drawLine(c, Offset(pad, pad), Offset(pad + len, pad), sw, StrokeCap.Round)
                    drawLine(c, Offset(pad, pad), Offset(pad, pad + len), sw, StrokeCap.Round)
                    // Top-right
                    drawLine(c, Offset(w - pad, pad), Offset(w - pad - len, pad), sw, StrokeCap.Round)
                    drawLine(c, Offset(w - pad, pad), Offset(w - pad, pad + len), sw, StrokeCap.Round)
                    // Bottom-left
                    drawLine(c, Offset(pad, h - pad), Offset(pad + len, h - pad), sw, StrokeCap.Round)
                    drawLine(c, Offset(pad, h - pad), Offset(pad, h - pad - len), sw, StrokeCap.Round)
                    // Bottom-right
                    drawLine(c, Offset(w - pad, h - pad), Offset(w - pad - len, h - pad), sw, StrokeCap.Round)
                    drawLine(c, Offset(w - pad, h - pad), Offset(w - pad, h - pad - len), sw, StrokeCap.Round)
                }

                // Target bounding tag chips (top-right / bottom-left schematic style)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 34.dp, end = 34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xCC1B1215))
                        .border(1.dp, palette.accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (accessibilityEnabled) "SCREEN READY" else "LENS STANDBY",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = if (accessibilityEnabled) palette.success else palette.cyan
                    )
                }

                // Center viewfinder focus prompt
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 36.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(palette.accentContainer.copy(alpha = 0.72f))
                            .border(1.2.dp, palette.accent.copy(alpha = 0.7f), CircleShape)
                            .clickable {
                                onStartVoiceVision("Camera dekho aur samjhao kya dikh raha hai")
                            }
                    ) {
                        Canvas(modifier = Modifier.size(30.dp)) {
                            val r = size.minDimension / 2f
                            drawCircle(
                                color = palette.accent,
                                radius = r,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                            )
                            drawCircle(
                                color = palette.cyan,
                                radius = r * 0.42f
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Multimodal Focus Ready",
                        style = JarvisTypography.labelLarge.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap the lens or use Live Screen below to analyze objects, notes, schematics, charts, or UI screenshots.",
                        style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
                        color = palette.secondary,
                        textAlign = TextAlign.Center
                    )
                }

                // Bottom-left tag chip
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = 32.dp, start = 34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xCC1B1215))
                        .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "MODE: ${selectedMode.uppercase()}",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = palette.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Analysis summary bar (matching mockup dark glass strip)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = "What would you like Friday to inspect?",
                    style = JarvisTypography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = palette.primary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (savedBanner) "Saved vision note locally." else statusText,
                    style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
                    color = if (savedBanner) palette.success else palette.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Inspect", "Schematic", "Read Text").forEach { mode ->
                        val active = selectedMode == mode
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) palette.accentContainer else palette.background)
                                .border(
                                    1.dp,
                                    if (active) palette.accent else palette.divider,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    selectedMode = mode
                                    savedBanner = false
                                    statusText = "$mode mode armed — tap Live Voice below."
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                text = mode,
                                style = JarvisTypography.labelMedium.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (active) palette.cyan else palette.primary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3 Bottom Vision Action Tiles (matching mockup: Live Screen | Scan Camera | Save Note)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VisionActionTile(
                    title = "Live Screen",
                    active = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onStartVoiceVision("Screen dekh kar batao kya dikh raha hai")
                    }
                )
                VisionActionTile(
                    title = "Scan Camera",
                    active = false,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onStartVoiceVision("Camera open karke inspect karo")
                    }
                )
                VisionActionTile(
                    title = "Save Note",
                    active = false,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onSaveNote("Vision check ($selectedMode): $statusText")
                        savedBanner = true
                    }
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.HOME,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun VisionActionTile(
    title: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) palette.accentContainer else palette.surfaceVariant)
            .border(
                1.dp,
                if (active) palette.accent.copy(alpha = 0.7f) else palette.divider,
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (active) palette.accent.copy(alpha = 0.25f) else palette.background)
        ) {
            Icon(
                imageVector = if (title == "Live Screen") JarvisIcons.PhoneControl
                else if (title == "Scan Camera") JarvisIcons.SoundWave
                else JarvisIcons.Book,
                contentDescription = title,
                tint = if (active) palette.accent else palette.secondary,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            style = JarvisTypography.labelMedium.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            ),
            color = if (active) palette.cyan else palette.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
