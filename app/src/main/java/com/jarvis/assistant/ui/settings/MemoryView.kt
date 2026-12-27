package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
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
 * Screen 21: Memory & Second Brain — rebuilt fresh to match v5.0 poster:
 * Search bar + category pills + clean timestamped fact cards + notes/tasks + encrypted backup actions.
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
    onOpenMemoryVault: () -> Unit = {},
    onClearAll: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val dateFmt = remember { SimpleDateFormat("MMM d · h:mm a", Locale.US) }
    var search by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("all") }

    val filteredFacts = remember(memoryItems, search, activeFilter) {
        val q = search.trim().lowercase(Locale.US)
        memoryItems.filter { item ->
            val catOk = activeFilter == "all" || item.category.key == activeFilter
            val qOk = q.isEmpty() || item.text.lowercase(Locale.US).contains(q) || item.category.label.lowercase(Locale.US).contains(q)
            catOk && qOk
        }.sortedByDescending { it.updatedAtMs }
    }

    val filteredNotes = remember(notes, search) {
        val q = search.trim().lowercase(Locale.US)
        notes.filter { q.isEmpty() || it.text.lowercase(Locale.US).contains(q) }
    }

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
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(onClick = onBack)
                ) {
                    Icon(JarvisIcons.Back, contentDescription = "Back", tint = palette.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Memory", style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold), color = palette.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accentContainer)
                            .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenMemoryVault)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Vault", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.accent)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accentContainer)
                            .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenKnowledgeGraph)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Graph", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.cyan)
                    }
                }
            }

            // Sleek Search Bar (matching Screen 21)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Icon(JarvisIcons.Memory, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (search.isEmpty()) {
                        Text("Search memories, facts, notes...", style = JarvisTypography.bodyLight, color = palette.textMuted)
                    }
                    BasicTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (search.isNotEmpty()) {
                    Text("×", style = JarvisTypography.titleLight, color = palette.secondary, modifier = Modifier.clickable { search = "" })
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Category Filter Pills
            val chips = listOf(
                "all" to "All (${memoryItems.size})",
                "preference" to "Prefs",
                "project" to "Projects",
                "people" to "People",
                "goal" to "Goals",
                "habit" to "Habits",
                "watchlist" to "Watchlist"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                chips.forEach { (key, label) ->
                    val selected = activeFilter == key
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) palette.accent else palette.surfaceVariant)
                            .border(1.dp, if (selected) palette.accent else palette.divider, RoundedCornerShape(999.dp))
                            .clickable { activeFilter = key }
                            .padding(horizontal = 13.dp, vertical = 6.dp)
                    ) {
                        Text(label, style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), color = if (selected) Color.White else palette.secondary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Compact Stats Strip
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MemoryStatChip("Facts", "${memoryItems.size}", palette.cyan, Modifier.weight(1f))
                MemoryStatChip("Notes", "${notes.size}", palette.accent, Modifier.weight(1f))
                MemoryStatChip("Tasks", "$completedToday/${pendingTasks + completedToday}", palette.success, Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Auto-Remembered Timestamped Fact Cards
            JarvisSectionHeader("REMEMBERED FACTS (${filteredFacts.size})")
            if (filteredFacts.isEmpty()) {
                JarvisCard {
                    Text(
                        text = if (search.isNotBlank()) "No matching memories found." else "Tell Friday \"yaad rakhna...\" or just chat naturally — key facts save automatically.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    filteredFacts.forEach { item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(15.dp))
                                .background(palette.surfaceVariant)
                                .border(1.dp, palette.accent.copy(alpha = 0.16f), RoundedCornerShape(15.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.category.label.uppercase(Locale.US),
                                    style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = palette.cyan
                                )
                                Text(
                                    text = dateFmt.format(Date(item.updatedAtMs)),
                                    style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                                    color = palette.textMuted
                                )
                            }
                            Spacer(modifier = Modifier.height(5.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.text,
                                    style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                                    color = palette.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Forget",
                                    style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                    color = palette.stopFg,
                                    modifier = Modifier.clickable { onForgetFact(item.text) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Quick Notes
            JarvisSectionHeader("SAVED NOTES (${filteredNotes.size})")
            if (filteredNotes.isEmpty()) {
                JarvisCard {
                    Text("No saved notes yet.", style = JarvisTypography.bodySmall, color = palette.secondary, modifier = Modifier.padding(16.dp))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filteredNotes.forEach { note ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.surfaceVariant)
                                .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(note.text, style = JarvisTypography.bodyLight, color = palette.primary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text(dateFmt.format(Date(note.createdAtMs)), style = JarvisTypography.statusMono.copy(fontSize = 9.sp), color = palette.textMuted)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Del", style = JarvisTypography.labelMedium.copy(fontSize = 11.sp), color = palette.stopFg, modifier = Modifier.clickable { onDeleteNote(note.id) })
                        }
                    }
                }
            }

            if (tasks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    JarvisSectionHeader("TASKS (${tasks.size})")
                    if (tasks.any { it.done }) {
                        Text("Clear done", style = JarvisTypography.labelMedium.copy(fontSize = 11.sp), color = palette.cyan, modifier = Modifier.clickable(onClick = onClearCompletedTasks))
                    }
                }
                JarvisCard {
                    tasks.take(6).forEachIndexed { idx, t ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleTask(t.id, !t.done) }
                                .padding(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(if (t.done) palette.success else Color.Transparent)
                                    .border(1.5.dp, if (t.done) palette.success else palette.cyan, CircleShape)
                            ) {
                                if (t.done) Text("✓", style = JarvisTypography.statusMono.copy(fontSize = 9.sp), color = Color.Black)
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = t.title,
                                style = JarvisTypography.bodyLight.copy(textDecoration = if (t.done) TextDecoration.LineThrough else TextDecoration.None),
                                color = if (t.done) palette.textMuted else palette.primary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("Del", style = JarvisTypography.labelMedium.copy(fontSize = 11.sp), color = palette.stopFg, modifier = Modifier.clickable { onDeleteTask(t.id) })
                        }
                        if (idx < tasks.take(6).lastIndex) HairlineDivider(Modifier.padding(start = 42.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Encrypted Backup & Clear Controls
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onExportBackup)
                        .padding(vertical = 11.dp)
                ) {
                    Text("Export", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.cyan)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .clickable(onClick = onImportBackup)
                        .padding(vertical = 11.dp)
                ) {
                    Text("Restore", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.stopBg)
                        .border(1.dp, palette.stopFg.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onClearAll)
                        .padding(vertical = 11.dp)
                ) {
                    Text("Clear All", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.stopFg)
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        JarvisBottomNav(selectedTab = JarvisNavTab.MEMORY, onSelectTab = onSelectNavTab)
    }
}

@Composable
private fun MemoryStatChip(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    val palette = LocalJarvisPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.accent.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .padding(vertical = 10.dp)
    ) {
        Text(value, style = JarvisTypography.titleLight.copy(fontWeight = FontWeight.Bold), color = color)
        Text(label, style = JarvisTypography.statusMono.copy(fontSize = 9.sp), color = palette.textMuted)
    }
}
