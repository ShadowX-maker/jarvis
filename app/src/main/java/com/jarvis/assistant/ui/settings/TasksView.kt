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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.data.JarvisTaskStore
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

private enum class TaskFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    COMPLETED("Completed")
}

/**
 * Screen 15: Tasks Engine — real checkable tasks backed by JarvisTaskStore
 * with All / Pending / Completed filter tabs and inline + Add Task dialog.
 */
@Composable
fun TasksView(
    tasks: List<JarvisTaskStore.TaskItem>,
    onAddTask: (title: String, goal: String) -> Unit,
    onToggleTask: (Int, Boolean) -> Unit,
    onDeleteTask: (Int) -> Unit,
    onClearCompleted: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    var filter by remember { mutableStateOf(TaskFilter.ALL) }
    var dialogOpen by remember { mutableStateOf(false) }
    var titleDraft by remember { mutableStateOf("") }
    var goalDraft by remember { mutableStateOf("") }

    val filtered = remember(tasks, filter) {
        when (filter) {
            TaskFilter.ALL -> tasks
            TaskFilter.PENDING -> tasks.filterNot { it.done }
            TaskFilter.COMPLETED -> tasks.filter { it.done }
        }
    }
    val completedCount = tasks.count { it.done }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SettingsTopBar(title = "Tasks Engine", onBack = onBack)
                }
                if (completedCount > 0) {
                    Text(
                        text = "Clear Done",
                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                        color = palette.cyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.surfaceVariant)
                            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                            .clickable(onClick = onClearCompleted)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            // Segmented Filter Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TaskFilter.entries.forEach { tab ->
                    val selected = filter == tab
                    val count = when (tab) {
                        TaskFilter.ALL -> tasks.size
                        TaskFilter.PENDING -> tasks.count { !it.done }
                        TaskFilter.COMPLETED -> completedCount
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (selected) palette.accent else palette.surfaceVariant)
                            .border(1.dp, if (selected) palette.accent else palette.divider, RoundedCornerShape(24.dp))
                            .clickable { filter = tab }
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            text = "${tab.label} ($count)",
                            style = JarvisTypography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (selected) Color.White else palette.primary,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (filtered.isEmpty()) {
                JarvisCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No tasks here",
                            style = JarvisTypography.labelLarge,
                            color = palette.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap + Add Task below or ask Friday by voice.",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filtered.forEach { task ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.surfaceVariant)
                                .border(
                                    1.dp,
                                    if (task.done) palette.success.copy(alpha = 0.25f) else palette.accent.copy(alpha = 0.14f),
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { onToggleTask(task.id, !task.done) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(if (task.done) palette.success else Color.Transparent)
                                    .border(
                                        1.8.dp,
                                        if (task.done) palette.success else palette.cyan,
                                        CircleShape
                                    )
                            ) {
                                if (task.done) {
                                    Text(
                                        text = "✓",
                                        style = JarvisTypography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                        color = Color.Black
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    style = JarvisTypography.bodyLight.copy(
                                        fontWeight = FontWeight.Medium,
                                        textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None
                                    ),
                                    color = if (task.done) palette.textMuted else palette.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (task.goal.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = task.goal,
                                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                                        color = palette.cyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Del",
                                style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                color = palette.stopFg,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onDeleteTask(task.id) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Bottom CTA: + Add Task
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.accent)
                    .clickable {
                        titleDraft = ""
                        goalDraft = ""
                        dialogOpen = true
                    }
                    .padding(vertical = 13.dp)
            ) {
                Text(
                    text = "+ Add Task",
                    style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.PROACTIVE,
            onSelectTab = onSelectNavTab
        )
    }

    if (dialogOpen) {
        Dialog(onDismissRequest = { dialogOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    .padding(20.dp)
            ) {
                Text(
                    text = "New Task",
                    style = JarvisTypography.titleLight,
                    color = palette.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (titleDraft.isEmpty()) {
                        Text("Task title...", style = JarvisTypography.bodyLight, color = palette.secondary)
                    }
                    BasicTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it },
                        singleLine = true,
                        textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (goalDraft.isEmpty()) {
                        Text("Goal / category (optional)...", style = JarvisTypography.bodyLight, color = palette.secondary)
                    }
                    BasicTextField(
                        value = goalDraft,
                        onValueChange = { goalDraft = it },
                        singleLine = true,
                        textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.background)
                            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                            .clickable { dialogOpen = false }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("Cancel", style = JarvisTypography.labelMedium, color = palette.secondary)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accent)
                            .clickable {
                                val clean = titleDraft.trim()
                                if (clean.isNotEmpty()) {
                                    onAddTask(clean, goalDraft.trim())
                                    dialogOpen = false
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "Add",
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
