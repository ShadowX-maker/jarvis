package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Screen 30: Sidebar Menu & Shortcuts — Obsidian Glass slide-in navigation drawer
 * linking all core, productivity, intelligence, automation, and system screens.
 */
@Composable
fun SidebarDrawerOverlay(
    userName: String,
    activeModelLabel: String,
    sessionActive: Boolean,
    onDismiss: () -> Unit,
    onOpenConversations: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenFocus: () -> Unit,
    onOpenMedia: () -> Unit,
    onOpenVision: () -> Unit,
    onOpenWorkflow: () -> Unit,
    onOpenKnowledge: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenAutomation: () -> Unit,
    onOpenConnectedApps: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenTelemetry: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalJarvisPalette.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(292.dp)
                .background(palette.surfaceVariant)
                .border(1.dp, palette.accent.copy(alpha = 0.18f), RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accentContainer)
                            .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    ) {
                        Canvas(modifier = Modifier.size(20.dp)) {
                            val r = size.minDimension / 2f
                            drawCircle(color = palette.accent, radius = r, style = Stroke(width = 2.dp.toPx()))
                            drawCircle(color = palette.cyan.copy(alpha = 0.8f), radius = r * 0.5f, style = Stroke(width = 1.4.dp.toPx()))
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "F.R.I.D.A.Y.",
                            style = JarvisTypography.titleLight.copy(fontWeight = FontWeight.Bold),
                            color = palette.primary
                        )
                        Text(
                            text = if (userName.isNotBlank()) "Boss: $userName · v5.5" else "Version 5.5",
                            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                            color = palette.secondary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (sessionActive) palette.success else palette.accent)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Active engine status pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.background)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = activeModelLabel,
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                    color = palette.cyan
                )
                Text(
                    text = if (sessionActive) "LIVE" else "STANDBY",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                    color = if (sessionActive) palette.success else palette.textMuted
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Compact live Media shortcut row (matching Screen 30 header)
            val context = androidx.compose.ui.platform.LocalContext.current
            val drawerNowPlaying = remember(sessionActive) {
                com.jarvis.assistant.tools.MediaSessionBridge.readNowPlaying(context)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accentContainer.copy(alpha = 0.65f))
                    .border(1.dp, palette.accent.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                    .clickable {
                        onDismiss()
                        onOpenMedia()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(JarvisIcons.Speaker, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (drawerNowPlaying.hasTrack) drawerNowPlaying.title else "Media Player",
                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                        color = palette.primary,
                        maxLines = 1
                    )
                }
                Text(
                    text = if (drawerNowPlaying.isPlaying) "PLAYING" else "OPEN",
                    style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                    color = if (drawerNowPlaying.isPlaying) palette.success else palette.cyan
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            DrawerSectionLabel("CORE & VOICE")
            DrawerItem(JarvisIcons.Mic, "Conversations", onDismiss, onOpenConversations)
            DrawerItem(JarvisIcons.History, "Schedule & Tasks", onDismiss, onOpenSchedule)
            DrawerItem(JarvisIcons.Skills, "Focus Mode", onDismiss, onOpenFocus)
            DrawerItem(JarvisIcons.Speaker, "Media Control", onDismiss, onOpenMedia)

            Spacer(modifier = Modifier.height(12.dp))
            DrawerSectionLabel("INTELLIGENCE")
            DrawerItem(JarvisIcons.SoundWave, "Lens Vision", onDismiss, onOpenVision)
            DrawerItem(JarvisIcons.Tool, "Agent Workflow", onDismiss, onOpenWorkflow)
            DrawerItem(JarvisIcons.Globe, "Knowledge Graph", onDismiss, onOpenKnowledge)
            DrawerItem(JarvisIcons.Memory, "Memory & Notes", onDismiss, onOpenMemory)

            Spacer(modifier = Modifier.height(12.dp))
            DrawerSectionLabel("AUTOMATION & SYSTEM")
            DrawerItem(JarvisIcons.Skills, "Routines & Skills", onDismiss, onOpenSkills)
            DrawerItem(JarvisIcons.Proactive, "Automation Engine", onDismiss, onOpenAutomation)
            DrawerItem(JarvisIcons.PhoneControl, "Connected Apps", onDismiss, onOpenConnectedApps)
            DrawerItem(JarvisIcons.Shield, "Security & Privacy", onDismiss, onOpenSecurity)
            DrawerItem(JarvisIcons.Bell, "System Health", onDismiss, onOpenTelemetry)
            DrawerItem(JarvisIcons.Settings, "Preferences", onDismiss, onOpenSettings)
        }
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    val palette = LocalJarvisPalette.current
    Text(
        text = text,
        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
        color = palette.textMuted,
        modifier = Modifier.padding(start = 10.dp, bottom = 6.dp)
    )
}

@Composable
private fun DrawerItem(
    icon: ImageVector,
    label: String,
    onDismiss: () -> Unit,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                onDismiss()
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 11.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.cyan.copy(alpha = 0.85f),
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium, fontSize = 14.sp),
            color = palette.primary
        )
    }
}
