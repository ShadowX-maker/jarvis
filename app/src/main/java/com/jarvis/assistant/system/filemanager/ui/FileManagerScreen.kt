package com.jarvis.assistant.system.filemanager.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.system.filemanager.ConflictStrategy
import com.jarvis.assistant.system.filemanager.FileItem
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import com.jarvis.assistant.system.filemanager.FileProperties
import com.jarvis.assistant.system.filemanager.OrganizePlan
import com.jarvis.assistant.system.filemanager.SafeArchiveEngine
import com.jarvis.assistant.system.filemanager.SmartFileOrganizer
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FileManagerScreen(
    onBack: () -> Unit,
    initialFolder: String = "Download"
) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val scope = rememberCoroutineScope()
    val fileOps = remember { FileOperationsEngine(context) }

    var currentDir by remember { mutableStateOf(fileOps.resolveDirectory(initialFolder)) }
    var searchQuery by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var clipboardPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var clipboardIsMove by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }
    var showZipDialog by remember { mutableStateOf(false) }
    var zipNameInput by remember { mutableStateOf("archive.zip") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var organizePreview by remember { mutableStateOf<OrganizePlan?>(null) }
    var infoProps by remember { mutableStateOf<FileProperties?>(null) }

    fun refresh() {
        scope.launch {
            isBusy = true
            val list = withContext(Dispatchers.IO) { fileOps.listDirectory(currentDir, searchQuery) }
            items = list
            isBusy = false
        }
    }

    LaunchedEffect(currentDir, searchQuery) {
        refresh()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeaderBadge("←", palette.primary) { onBack() }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "File Manager & Archive",
                        color = palette.primary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Zero-root · Zip-Slip Guarded",
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                }
                if (fileOps.getLastUndo() != null) {
                    HeaderBadge("↺", palette.warning) {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { fileOps.undoLastOperation() }
                            statusMessage = res.message
                            refresh()
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                HeaderBadge("✦", palette.success) {
                    scope.launch {
                        val plan = withContext(Dispatchers.IO) { SmartFileOrganizer.buildPlan(currentDir) }
                        if (plan.items.isEmpty()) {
                            statusMessage = "Folder already clean hai — organize karne layak files nahi mili."
                        } else {
                            organizePreview = plan
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Download", "Documents", "Pictures", "DCIM", "FRIDAY").forEach { alias ->
                    val target = fileOps.resolveDirectory(alias)
                    val active = currentDir.absolutePath == target.absolutePath
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (active) palette.accentContainer else palette.surfaceVariant)
                            .border(1.dp, if (active) palette.accent else palette.divider, RoundedCornerShape(20.dp))
                            .clickable {
                                selectedPaths = emptySet()
                                currentDir = target
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = alias,
                            color = if (active) palette.primary else palette.secondary,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = currentDir.absolutePath,
                color = palette.textMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search files or folders...", color = palette.textMuted, fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            statusMessage?.let { msg ->
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .premiumGlassCard(cornerRadius = 12.dp, accentColor = palette.success)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(msg, color = palette.primary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(
                        "OK",
                        color = palette.success,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { statusMessage = null }
                    )
                }
            }

            if (clipboardPaths.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .premiumGlassCard(cornerRadius = 12.dp, activeGlow = true, accentColor = palette.warning)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${clipboardPaths.size} ready to ${if (clipboardIsMove) "Move" else "Copy"}",
                        color = palette.primary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { clipboardPaths = emptyList() }) {
                        Text("Cancel", color = palette.secondary, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            val srcs = clipboardPaths.map { File(it) }
                            val move = clipboardIsMove
                            clipboardPaths = emptyList()
                            scope.launch {
                                isBusy = true
                                val res = withContext(Dispatchers.IO) {
                                    fileOps.copyOrMoveFiles(srcs, currentDir, move, ConflictStrategy.RENAME_AUTO)
                                }
                                statusMessage = res.message
                                refresh()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                    ) {
                        Text("Paste", fontSize = 12.sp)
                    }
                }
            }

            if (selectedPaths.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .premiumGlassCard(cornerRadius = 12.dp, activeGlow = true, accentColor = palette.accent)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${selectedPaths.size} sel",
                        color = palette.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    ActionTextChip("Copy", palette.primary) {
                        clipboardPaths = selectedPaths.toList()
                        clipboardIsMove = false
                        selectedPaths = emptySet()
                    }
                    ActionTextChip("Move", palette.primary) {
                        clipboardPaths = selectedPaths.toList()
                        clipboardIsMove = true
                        selectedPaths = emptySet()
                    }
                    ActionTextChip("Zip", palette.success) {
                        zipNameInput = "friday_${System.currentTimeMillis() % 10000}.zip"
                        showZipDialog = true
                    }
                    if (selectedPaths.size == 1) {
                        val sole = items.firstOrNull { it.absolutePath == selectedPaths.first() }
                        if (sole?.isZip == true) {
                            ActionTextChip("Unzip", palette.warning) {
                                scope.launch {
                                    isBusy = true
                                    val zipFile = File(sole.absolutePath)
                                    val dest = File(currentDir, zipFile.nameWithoutExtension)
                                    val res = withContext(Dispatchers.IO) {
                                        SafeArchiveEngine.extractArchive(zipFile, dest, ConflictStrategy.RENAME_AUTO)
                                    }
                                    statusMessage = res.message
                                    selectedPaths = emptySet()
                                    refresh()
                                }
                            }
                        }
                        ActionTextChip("Rename", palette.primary) {
                            renameInput = sole?.name.orEmpty()
                            showRenameDialog = true
                        }
                        ActionTextChip("Info", palette.cyan) {
                            sole?.let { item ->
                                scope.launch {
                                    infoProps = withContext(Dispatchers.IO) { fileOps.getProperties(File(item.absolutePath), true) }
                                }
                            }
                        }
                    }
                    ActionTextChip("Share", palette.primary) {
                        val files = selectedPaths.map { File(it) }
                        if (!fileOps.shareFiles(files)) {
                            statusMessage = "Selected items share nahi ho sake."
                        }
                    }
                    ActionTextChip("Delete", palette.error) {
                        showDeleteConfirm = true
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isBusy) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.accent)
                }
            } else if (items.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Folder khaali hai ya koi match nahi mila.", color = palette.textMuted, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items, key = { it.absolutePath }) { item ->
                        val isSelected = selectedPaths.contains(item.absolutePath)
                        FileRowCard(
                            item = item,
                            isSelected = isSelected,
                            onClick = {
                                if (selectedPaths.isNotEmpty()) {
                                    selectedPaths = if (isSelected) selectedPaths - item.absolutePath else selectedPaths + item.absolutePath
                                } else if (item.isDirectory) {
                                    currentDir = File(item.absolutePath)
                                } else {
                                    selectedPaths = setOf(item.absolutePath)
                                }
                            },
                            onToggleSelect = {
                                selectedPaths = if (isSelected) selectedPaths - item.absolutePath else selectedPaths + item.absolutePath
                            }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(76.dp)) }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                newFolderName = ""
                showNewFolderDialog = true
            },
            containerColor = palette.accent,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
        ) {
            Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val name = newFolderName
                    showNewFolderDialog = false
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { fileOps.createFolder(name, currentDir) }
                        statusMessage = res.message
                        refresh()
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showRenameDialog && selectedPaths.size == 1) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val target = File(selectedPaths.first())
                    val newName = renameInput
                    showRenameDialog = false
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { fileOps.renameFile(target, newName) }
                        statusMessage = res.message
                        selectedPaths = emptySet()
                        refresh()
                    }
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showZipDialog) {
        AlertDialog(
            onDismissRequest = { showZipDialog = false },
            title = { Text("Create Zip Archive") },
            text = {
                OutlinedTextField(
                    value = zipNameInput,
                    onValueChange = { zipNameInput = it },
                    label = { Text("Archive name (.zip)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val raw = zipNameInput.trim().let { if (it.endsWith(".zip", true)) it else "$it.zip" }
                    val targets = selectedPaths.map { File(it) }
                    val outFile = File(currentDir, raw)
                    showZipDialog = false
                    scope.launch {
                        isBusy = true
                        val res = withContext(Dispatchers.IO) { SafeArchiveEngine.compressFiles(targets, outFile) }
                        statusMessage = res.message
                        selectedPaths = emptySet()
                        refresh()
                    }
                }) { Text("Zip Now") }
            },
            dismissButton = {
                TextButton(onClick = { showZipDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Confirm Safe Delete") },
            text = { Text("${selectedPaths.size} selected item(s) permanently delete karne ke liye confirm karein. Action DecisionAuditTrail mein log hoga.") },
            confirmButton = {
                Button(
                    onClick = {
                        val targets = selectedPaths.map { File(it) }
                        showDeleteConfirm = false
                        scope.launch {
                            isBusy = true
                            val res = withContext(Dispatchers.IO) { fileOps.deleteFiles(targets, userConfirmed = true) }
                            statusMessage = res.message
                            selectedPaths = emptySet()
                            refresh()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    organizePreview?.let { plan ->
        AlertDialog(
            onDismissRequest = { organizePreview = null },
            title = { Text("Smart Organize Preview") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(plan.toSummaryText(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    plan.categoryCounts.forEach { (cat, count) ->
                        Text("• $count file(s) -> $cat/", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val p = plan
                    organizePreview = null
                    scope.launch {
                        isBusy = true
                        val res = withContext(Dispatchers.IO) { SmartFileOrganizer.applyPlan(p, fileOps) }
                        statusMessage = res.message
                        refresh()
                    }
                }) { Text("Organize Now") }
            },
            dismissButton = {
                TextButton(onClick = { organizePreview = null }) { Text("Cancel") }
            }
        )
    }

    infoProps?.let { props ->
        val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(props.item.lastModifiedMs))
        AlertDialog(
            onDismissRequest = { infoProps = null },
            title = { Text(props.item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Size: ${FileOperationsEngine.formatBytes(props.item.sizeBytes)}", fontSize = 12.sp)
                    Text("Type: ${props.item.mimeType}", fontSize = 12.sp)
                    Text("Modified: $dateStr", fontSize = 12.sp)
                    Text("Path: ${props.item.absolutePath}", fontSize = 11.sp, color = palette.textMuted)
                    props.sha256?.let {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("SHA-256:\n$it", fontSize = 10.sp, color = palette.cyan)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { infoProps = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun HeaderBadge(symbol: String, tint: Color, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = tint, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ActionTextChip(label: String, tint: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FileRowCard(
    item: FileItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onToggleSelect: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val badge = when {
        item.isDirectory -> "DIR"
        item.isZip -> "ZIP"
        item.mimeType.startsWith("image/") -> "IMG"
        item.mimeType.startsWith("video/") -> "VID"
        else -> item.extension.take(3).uppercase().ifEmpty { "FIL" }
    }
    val tint = when {
        item.isDirectory -> palette.warning
        item.isZip -> palette.accent
        item.mimeType.startsWith("image/") -> palette.success
        item.mimeType.startsWith("video/") -> palette.cyan
        else -> palette.secondary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .premiumGlassCard(
                cornerRadius = 14.dp,
                activeGlow = isSelected,
                accentColor = if (isSelected) palette.accent else null
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Text(badge, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                color = palette.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = if (item.isDirectory) {
                "${item.childCount} item(s)"
            } else {
                FileOperationsEngine.formatBytes(item.sizeBytes) + if (item.extension.isNotEmpty()) " · ${item.extension.uppercase()}" else ""
            }
            Text(text = meta, color = palette.textMuted, fontSize = 11.sp)
        }
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (isSelected) palette.accent else Color.Transparent)
                .border(1.5.dp, if (isSelected) palette.accent else palette.divider, CircleShape)
                .clickable(onClick = onToggleSelect),
            contentAlignment = Alignment.Center
        ) {
            if (isSelected) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
