package com.jarvis.assistant.ui.settings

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.TranscriptBuffer
import com.jarvis.assistant.tools.ToolDispatcher
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ActivityFilter(val label: String) {
    ALL("All"),
    CONVERSATIONS("Conversations"),
    TOOLS("Tools")
}

/**
 * Modern Activity & Conversation History view with segmented Skills | Activity tabs,
 * filter pills, avatar chat items, monospace tool badges, and in-memory footer.
 */
@Composable
fun ActivityView(
    transcript: List<TranscriptBuffer.TranscriptEntry>,
    auditLog: List<ToolDispatcher.AuditEntry>,
    onClear: () -> Unit,
    onOpenSkillsTab: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }
    var filter by remember { mutableStateOf(ActivityFilter.ALL) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Skills",
                style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        JarvisSegmentedTabs(
            leftLabel = "Skills",
            rightLabel = "Activity",
            leftSelected = false,
            onSelectLeft = onOpenSkillsTab,
            onSelectRight = {}
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Filter Pills
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActivityFilter.entries.forEach { option ->
                    val selected = filter == option
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) palette.accentBlue.copy(alpha = 0.16f) else palette.surfaceVariant)
                            .border(
                                1.dp,
                                if (selected) palette.accentBlue else palette.divider,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable { filter = option }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = option.label,
                            style = JarvisTypography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (selected) palette.accentBlue else palette.secondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val showConversations = filter == ActivityFilter.ALL || filter == ActivityFilter.CONVERSATIONS
            val showTools = filter == ActivityFilter.ALL || filter == ActivityFilter.TOOLS

            if (showConversations) {
                if (transcript.isEmpty() && filter == ActivityFilter.CONVERSATIONS) {
                    EmptyActivityCard("No voice turns yet.", "Start a conversation to see live transcripts here.")
                } else {
                    transcript.forEach { entry ->
                        val isUser = entry.speaker == TranscriptBuffer.Speaker.USER
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(if (isUser) palette.surfaceVariant else palette.accentContainer)
                                    .border(
                                        1.dp,
                                        if (isUser) palette.divider else palette.accent.copy(alpha = 0.4f),
                                        CircleShape
                                    )
                            ) {
                                Icon(
                                    imageVector = if (isUser) JarvisIcons.Person else JarvisIcons.Proactive,
                                    contentDescription = null,
                                    tint = if (isUser) palette.secondary else palette.cyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isUser) "You" else "Jarvis",
                                        style = JarvisTypography.labelLarge.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = if (isUser) palette.primary else palette.accentBlue
                                    )
                                    Text(
                                        text = timeFmt.format(Date(entry.timestampMs)),
                                        style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                                        color = palette.secondary
                                    )
                                }
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = entry.text,
                                    style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                                    color = palette.primary
                                )
                            }
                        }
                        HairlineDivider(Modifier.padding(start = 42.dp))
                    }
                }
            }

            if (showTools && auditLog.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                JarvisSectionHeader("Tool Actions (${auditLog.size})")
                JarvisCard {
                    auditLog.asReversed().forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "tool: ${item.tool}",
                                    style = JarvisTypography.statusMono,
                                    color = if (item.ok) palette.cyan else palette.error
                                )
                                Text(
                                    text = TranscriptBuffer.formatToolLabel(item.tool),
                                    style = JarvisTypography.bodySmall,
                                    color = palette.secondary
                                )
                            }
                            Text(
                                text = "${if (item.ok) "ok" else "failed"} · ${timeFmt.format(Date(item.timestampMs))}",
                                style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                                color = if (item.ok) palette.success else palette.error
                            )
                        }
                        if (idx < auditLog.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 14.dp))
                        }
                    }
                }
            } else if (filter == ActivityFilter.TOOLS && auditLog.isEmpty()) {
                EmptyActivityCard("No tool actions yet.", "Actions Jarvis executes will appear here (without sensitive input).")
            } else if (filter == ActivityFilter.ALL && transcript.isEmpty() && auditLog.isEmpty()) {
                EmptyActivityCard("No activity yet.", "Transcripts and tool logs stay in-memory only and clear when the app closes.")
            }
        }

        // Bottom status + Clear pill bar
        HairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.background)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${transcript.size} turns · In-memory only",
                style = JarvisTypography.bodySmall,
                color = palette.secondary
            )
            if (transcript.isNotEmpty() || auditLog.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onClear)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Clear",
                        style = JarvisTypography.labelMedium,
                        color = palette.accentBlue
                    )
                }
            }
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.SKILLS,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun EmptyActivityCard(title: String, subtitle: String) {
    val palette = LocalJarvisPalette.current
    JarvisCard {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp)
        ) {
            Icon(
                imageVector = JarvisIcons.History,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = JarvisTypography.titleLight.copy(fontSize = 16.sp),
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = JarvisTypography.bodySmall,
                color = palette.secondary
            )
        }
    }
}
