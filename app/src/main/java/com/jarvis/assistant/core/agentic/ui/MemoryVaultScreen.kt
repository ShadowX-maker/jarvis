package com.jarvis.assistant.core.agentic.ui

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.agentic.memory.EpisodicMemoryManager
import com.jarvis.assistant.core.agentic.models.MemoryCategory
import com.jarvis.assistant.core.agentic.models.MemoryEntry
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.util.Locale
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard

/**
 * Searchable Obsidian HUD for F.R.I.D.A.Y.'s long-term Episodic Memory Vault.
 * Supports viewing, filtering by category, adding, pinning, editing, and deleting entries.
 */
@Composable
fun MemoryVaultScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val manager = remember { EpisodicMemoryManager(context) }

    var entries by remember { mutableStateOf(manager.listAll()) }
    var search by remember { mutableStateOf("") }
    var activeCategory by remember { mutableStateOf<MemoryCategory?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<MemoryEntry?>(null) }

    fun refresh() {
        entries = manager.listAll()
    }

    val filtered = remember(entries, search, activeCategory) {
        val q = search.trim().lowercase(Locale.US)
        entries.filter { entry ->
            val catOk = activeCategory == null || entry.category == activeCategory
            val qOk = q.isEmpty() ||
                entry.key.lowercase(Locale.US).contains(q) ||
                entry.value.lowercase(Locale.US).contains(q) ||
                entry.category.label.lowercase(Locale.US).contains(q)
            catOk && qOk
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(onClick = onBack)
            ) {
                Icon(
                    JarvisIcons.Back,
                    contentDescription = "Back",
                    tint = palette.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Memory Vault",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${entries.size} episodic memories · token-diet top-5 retrieval",
                        style = JarvisTypography.bodySmall,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.accentContainer)
                    .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                    .clickable { showAddDialog = true }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "+ Add",
                    style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.accent
                )
            }
        }

        // Search input
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .premiumGlassCard(cornerRadius = 12.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                JarvisIcons.Memory,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (search.isEmpty()) {
                    Text(
                        text = "Search aliases, habits, projects...",
                        style = JarvisTypography.bodyLight,
                        color = palette.textMuted
                    )
                }
                BasicTextField(
                    value = search,
                    onValueChange = { search = it },
                    textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                    cursorBrush = SolidColor(palette.accent),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Category pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CategoryPill(
                label = "All",
                selected = activeCategory == null,
                onClick = { activeCategory = null }
            )
            MemoryCategory.values().forEach { cat ->
                CategoryPill(
                    label = cat.label,
                    selected = activeCategory == cat,
                    onClick = { activeCategory = cat }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (entries.isEmpty()) {
                        "No episodic memories yet.\nF.R.I.D.A.Y. learns automatically after multi-step goals."
                    } else {
                        "No matching memories found."
                    },
                    style = JarvisTypography.bodyLight,
                    color = palette.textMuted
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.id }) { entry ->
                    MemoryEntryCard(
                        entry = entry,
                        onTogglePin = {
                            manager.setPinned(entry.id, !entry.isPinned)
                            refresh()
                        },
                        onEdit = { editingEntry = entry },
                        onDelete = {
                            manager.delete(entry.id)
                            refresh()
                        }
                    )
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }

    if (showAddDialog) {
        AddMemoryDialog(
            onDismiss = { showAddDialog = false },
            onSave = { cat, key, value ->
                manager.remember(cat, key, value, confidence = 1.0f)
                showAddDialog = false
                refresh()
            }
        )
    }

    editingEntry?.let { entry ->
        EditMemoryDialog(
            entry = entry,
            onDismiss = { editingEntry = null },
            onSave = { newVal ->
                manager.update(entry.id, newVal)
                editingEntry = null
                refresh()
            }
        )
    }
}

@Composable
private fun CategoryPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) palette.accentContainer else palette.surfaceVariant)
            .border(
                1.dp,
                if (selected) palette.accent.copy(alpha = 0.65f) else palette.divider,
                RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (selected) palette.accent else palette.secondary,
            maxLines = 1
        )
    }
}

@Composable
private fun MemoryEntryCard(
    entry: MemoryEntry,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceVariant)
            .border(
                1.dp,
                if (entry.isPinned) palette.accent.copy(alpha = 0.45f) else palette.divider,
                RoundedCornerShape(14.dp)
            )
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.accentContainer)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = entry.category.label.uppercase(Locale.US),
                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = palette.accent,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = entry.key,
                    style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "hits:${entry.hitCount}",
                style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                color = palette.textMuted
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = entry.value,
            style = JarvisTypography.bodyLight,
            color = palette.secondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            VaultActionText(
                label = if (entry.isPinned) "Unpin" else "Pin",
                color = if (entry.isPinned) palette.warning else palette.secondary,
                onClick = onTogglePin
            )
            Spacer(modifier = Modifier.width(14.dp))
            VaultActionText(label = "Edit", color = palette.cyan, onClick = onEdit)
            Spacer(modifier = Modifier.width(14.dp))
            VaultActionText(label = "Delete", color = palette.error, onClick = onDelete)
        }
    }
}

@Composable
private fun VaultActionText(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Text(
        text = label,
        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = color,
        modifier = Modifier.clickable(onClick = onClick)
    )
}

@Composable
private fun AddMemoryDialog(
    onDismiss: () -> Unit,
    onSave: (MemoryCategory, String, String) -> Unit
) {
    val palette = LocalJarvisPalette.current
    var category by remember { mutableStateOf(MemoryCategory.FACT) }
    var key by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceVariant,
        title = { Text("Add Memory", color = palette.primary, style = JarvisTypography.titleLight) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryCategory.values().forEach { cat ->
                        CategoryPill(
                            label = cat.label,
                            selected = category == cat,
                            onClick = { category = cat }
                        )
                    }
                }
                DialogField(label = "Key (e.g. preferred_ride)", value = key, onValueChange = { key = it })
                DialogField(label = "Value (e.g. Rapido Auto)", value = value, onValueChange = { value = it })
            }
        },
        confirmButton = {
            TextButton(onClick = { if (key.isNotBlank() && value.isNotBlank()) onSave(category, key, value) }) {
                Text("Save", color = palette.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.secondary)
            }
        }
    )
}

@Composable
private fun EditMemoryDialog(
    entry: MemoryEntry,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val palette = LocalJarvisPalette.current
    var value by remember(entry.id) { mutableStateOf(entry.value) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceVariant,
        title = { Text("Edit '${entry.key}'", color = palette.primary, style = JarvisTypography.titleLight) },
        text = {
            DialogField(label = "Memory value", value = value, onValueChange = { value = it })
        },
        confirmButton = {
            TextButton(onClick = { if (value.isNotBlank()) onSave(value) }) {
                Text("Update", color = palette.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.secondary)
            }
        }
    )
}

@Composable
private fun DialogField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    val palette = LocalJarvisPalette.current
    Column {
        Text(label, style = JarvisTypography.bodySmall, color = palette.textMuted)
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.background)
                .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
