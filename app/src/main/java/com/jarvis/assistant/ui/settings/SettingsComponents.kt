package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlin.math.abs
import kotlin.math.sin

enum class JarvisNavTab(val label: String) {
    HOME("Home"),
    SKILLS("Skills"),
    MEMORY("Memory"),
    PROACTIVE("Proactive"),
    SETTINGS("Settings")
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(palette.divider.copy(alpha = 0.7f))
    )
}

@Composable
fun SettingsTopBar(
    title: String,
    backLabel: String = "back",
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBack
                )
                .padding(vertical = 6.dp, horizontal = 2.dp)
        ) {
            Icon(
                imageVector = JarvisIcons.Back,
                contentDescription = backLabel,
                tint = palette.primary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = title.replaceFirstChar { it.uppercase() },
                style = JarvisTypography.titleLarge,
                color = palette.primary
            )
        }
    }
}

@Composable
fun JarvisSectionHeader(
    text: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Text(
        text = text,
        style = JarvisTypography.labelMedium.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp
        ),
        color = palette.accentBlue,
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp)
    )
}

@Composable
fun JarvisCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalJarvisPalette.current
    val shape = RoundedCornerShape(16.dp)
    val bg = if (elevated) palette.surfaceElevated else palette.surfaceVariant
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, palette.accent.copy(alpha = if (palette.isDark) 0.14f else 0.12f), shape),
        content = content
    )
}

@Composable
fun JarvisListRow(
    icon: ImageVector,
    label: String,
    value: String? = null,
    valueColor: Color = LocalJarvisPalette.current.secondary,
    showChevron: Boolean = true,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.cyan.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                    color = palette.primary
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    style = JarvisTypography.bodySmall.copy(fontSize = 13.sp),
                    color = valueColor
                )
            }
            if (showChevron) {
                Icon(
                    imageVector = JarvisIcons.ChevronRight,
                    contentDescription = null,
                    tint = palette.secondary.copy(alpha = 0.75f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun MonochromeSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val trackColor = if (checked) palette.accent else palette.divider
    val thumbColor = Color.White

    Box(
        modifier = Modifier
            .width(46.dp)
            .height(26.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(
                1.dp,
                if (checked) palette.cyan.copy(alpha = 0.55f) else palette.divider,
                CircleShape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
fun JarvisSegmentedTabs(
    leftLabel: String,
    rightLabel: String,
    leftSelected: Boolean,
    onSelectLeft: () -> Unit,
    onSelectRight: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            SegmentTabItem(
                label = leftLabel,
                selected = leftSelected,
                onClick = onSelectLeft,
                modifier = Modifier.weight(1f)
            )
            SegmentTabItem(
                label = rightLabel,
                selected = !leftSelected,
                onClick = onSelectRight,
                modifier = Modifier.weight(1f)
            )
        }
        HairlineDivider()
    }
}

@Composable
private fun SegmentTabItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (selected) palette.accent else palette.secondary,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(if (selected) palette.accent else Color.Transparent)
        )
    }
}

@Composable
fun JarvisBottomNav(
    selectedTab: JarvisNavTab,
    onSelectTab: (JarvisNavTab) -> Unit,
    modifier: Modifier = Modifier,
    onCenterMicTap: (() -> Unit)? = null,
    centerMicActive: Boolean = false
) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(palette.surfaceVariant)
                .border(
                    1.dp,
                    palette.accent.copy(alpha = if (palette.isDark) 0.24f else 0.16f),
                    RoundedCornerShape(32.dp)
                )
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onCenterMicTap != null) {
                PillNavItem(JarvisNavTab.HOME, selectedTab == JarvisNavTab.HOME, onSelectTab)
                PillNavItem(JarvisNavTab.SKILLS, selectedTab == JarvisNavTab.SKILLS, onSelectTab)
                Spacer(modifier = Modifier.width(62.dp))
                PillNavItem(JarvisNavTab.MEMORY, selectedTab == JarvisNavTab.MEMORY, onSelectTab)
                PillNavItem(JarvisNavTab.SETTINGS, selectedTab == JarvisNavTab.SETTINGS, onSelectTab)
            } else {
                JarvisNavTab.entries.forEach { tab ->
                    PillNavItem(tab, tab == selectedTab, onSelectTab)
                }
            }
        }

        if (onCenterMicTap != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        (if (centerMicActive) palette.stopFg else palette.accent).copy(alpha = 0.18f)
                    )
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(if (centerMicActive) palette.stopBg else palette.accent)
                        .border(
                            1.8.dp,
                            if (centerMicActive) palette.stopFg else palette.cyan.copy(alpha = 0.78f),
                            CircleShape
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onCenterMicTap
                        )
                ) {
                    Icon(
                        imageVector = if (centerMicActive) JarvisIcons.StopSquare else JarvisIcons.Mic,
                        contentDescription = if (centerMicActive) "Stop voice" else "Start voice",
                        tint = if (centerMicActive) palette.stopFg else Color.White,
                        modifier = Modifier.size(if (centerMicActive) 20.dp else 24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PillNavItem(
    tab: JarvisNavTab,
    selected: Boolean,
    onSelectTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val tint = if (selected) palette.accent else palette.iconInactive
    val icon = when (tab) {
        JarvisNavTab.HOME -> JarvisIcons.Home
        JarvisNavTab.SKILLS -> JarvisIcons.History
        JarvisNavTab.MEMORY -> JarvisIcons.Globe
        JarvisNavTab.PROACTIVE -> JarvisIcons.Proactive
        JarvisNavTab.SETTINGS -> JarvisIcons.Settings
    }
    val label = when (tab) {
        JarvisNavTab.HOME -> "Home"
        JarvisNavTab.SKILLS -> "Schedule"
        JarvisNavTab.MEMORY -> "Knowledge"
        JarvisNavTab.PROACTIVE -> "Alerts"
        JarvisNavTab.SETTINGS -> "Settings"
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onSelectTab(tab) }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .width(18.dp)
                .height(2.dp)
                .clip(CircleShape)
                .background(if (selected) palette.accent else Color.Transparent)
        )
        Spacer(modifier = Modifier.height(5.dp))
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
fun JarvisInlineEqualizer(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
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

    Canvas(modifier = modifier.size(width = 58.dp, height = 16.dp)) {
        val bars = 12
        val gap = 2.dp.toPx()
        val barW = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1.5.dp.toPx())
        for (i in 0 until bars) {
            val amp = if (active) {
                (0.25f + 0.75f * abs(sin(elapsed * 6f + i * 0.75f)))
            } else {
                0.2f
            }
            val h = (size.height * amp).coerceAtLeast(2.dp.toPx())
            drawRoundRect(
                color = color.copy(alpha = if (active) 0.85f else 0.4f),
                topLeft = Offset(i * (barW + gap), (size.height - h) / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}
