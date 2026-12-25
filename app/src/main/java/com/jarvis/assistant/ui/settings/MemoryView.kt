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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.data.JarvisTaskStore
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Modern Memory & Planner view: Daily Digest, Goal & Task checklist,
 * categorized Episodic Memory items, and Quick Notes.
 */
@Composable
fun MemoryView(
    memoryItems: List<JarvisMemoryStore.MemoryItem>,
    notes: List<JarvisMemoryStore.NoteEntry>,
    tasks: List<JarvisTaskStore.TaskItem>,
    completedToday: Int,
    pendingTasks: Int,
    onToggleTask: (Int, Boolean) -> Unit,
    onDeleteTask: (Int) -> Unit,
    onClearCompletedTasks: () -> Unit,
    onForgetFact: (String) -> Unit,
    onDeleteNote: (Int) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onOpenKnowledgeGraph: () -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val dateFmt = remember { SimpleDateFormat("MMM d", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Memory",
                    style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = palette.primary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accentContainer)
                        .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenKnowledgeGraph)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Graph",
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.cyan
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Daily digest, goal tasks, categorized memories, and quick notes — stored locally.",
                style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                color = palette.secondary
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Daily Digest card
            JarvisSectionHeader("Daily Digest")
            JarvisCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp, horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    DigestStat("Done", completedToday.toString(), palette.success)
                    DigestStat("Pending", pendingTasks.toString(), palette.warning)
                    DigestStat("Facts", memoryItems.size.toString(), palette.cyan)
                    DigestStat("Notes", notes.size.toString(), palette.accent)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Tasks & Goals section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                JarvisSectionHeader("Tasks & Goals (${tasks.size})")
                if (tasks.any { it.done }) {
                    Text(
                        text = "Clear done",
                        style = JarvisTypography.labelMedium,
                        color = palette.accentBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onClearCompletedTasks)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            JarvisCard {
                if (tasks.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.Proactive,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "  Say \"Plan my exam prep\" or \"Add a task...\"",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                } else {
                    tasks.forEachIndexed { idx, task ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleTask(task.id, !task.done) }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(if (task.done) palette.success else Color.Transparent)
                                    .border(
                                        1.5.dp,
                                        if (task.done) palette.success else palette.secondary,
                                        CircleShape
                                    )
                            ) {
                                if (task.done) {
                                    Text(
                                        text = "✓",
                                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                        color = palette.background
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    style = JarvisTypography.bodyLight.copy(
                                        fontSize = 14.sp,
                                        textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (task.done) palette.secondary else palette.primary
                                )
                                if (task.goal.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = task.goal,
                                        style = JarvisTypography.statusMono,
                                        color = palette.cyan
                                    )
                                }
                            }
                            Text(
                                text = "Remove",
                                style = JarvisTypography.labelMedium,
                                color = palette.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onDeleteTask(task.id) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (idx < tasks.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 48.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Categorized Episodic Memory
            JarvisSectionHeader("Remembered Facts (${memoryItems.size})")
            JarvisCard {
                if (memoryItems.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.Proactive,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "  Say \"remember that...\" during a call.",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                } else {
                    memoryItems.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = item.text,
                                    style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                                    color = palette.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.accentContainer)
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = item.category.label.uppercase(Locale.US),
                                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                                        color = palette.cyan
                                    )
                                }
                            }
                            Text(
                                text = "Remove",
                                style = JarvisTypography.labelMedium,
                                color = palette.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onForgetFact(item.text) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (idx < memoryItems.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Quick Notes (${notes.size})")
            JarvisCard {
                if (notes.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.Memory,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "  Say \"save a note...\" during a call.",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                } else {
                    notes.forEachIndexed { idx, note ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = note.text,
                                    style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                                    color = palette.primary
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "#${note.id} · ${dateFmt.format(Date(note.createdAtMs))}",
                                    style = JarvisTypography.statusMono,
                                    color = palette.secondary
                                )
                            }
                            Text(
                                text = "Remove",
                                style = JarvisTypography.labelMedium,
                                color = palette.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onDeleteNote(note.id) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (idx < notes.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Encrypted Brain Backup")
            JarvisCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accentBlue)
                            .clickable(onClick = onExportBackup)
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Export Backup",
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.background)
                            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                            .clickable(onClick = onImportBackup)
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Restore Backup",
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.cyan
                        )
                    }
                }
            }

            if (memoryItems.isNotEmpty() || notes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onClearAll)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Clear Facts & Notes",
                        style = JarvisTypography.labelMedium,
                        color = palette.error
                    )
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.MEMORY,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun DigestStat(label: String, value: String, color: Color) {
    val palette = LocalJarvisPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = color
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = JarvisTypography.bodySmall,
            color = palette.secondary
        )
    }
}
