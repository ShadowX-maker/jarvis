package com.jarvis.assistant.media.gallery.ui

import android.net.Uri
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.jarvis.assistant.media.gallery.agi.EventTimelineClusterer
import com.jarvis.assistant.media.gallery.agi.MediaForensicsLens
import com.jarvis.assistant.media.gallery.agi.NotesToStudyBridge
import com.jarvis.assistant.media.gallery.agi.ReceiptExpenseExtractor
import com.jarvis.assistant.media.gallery.data.GalleryIndexDao
import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity
import com.jarvis.assistant.media.gallery.engine.GalleryHygieneAnalyzer
import com.jarvis.assistant.media.gallery.engine.LocalPhotoIndexer
import com.jarvis.assistant.media.gallery.engine.SemanticGallerySearch
import com.jarvis.assistant.media.gallery.engine.SmartPhotoActionBridge
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class GalleryFilter(val label: String) {
    ALL("All"),
    SCREENSHOTS("Screenshots"),
    DOCS("Documents"),
    DUPLICATES("Duplicates"),
    BLURRY("Blurry"),
    SENSITIVE("Sensitive"),
    CLUSTERS("Event Clusters"),
    RECEIPTS("Receipts")
}

@Composable
fun SmartGalleryScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(GalleryFilter.ALL) }
    var allItems by remember { mutableStateOf<List<GalleryIndexEntity>>(emptyList()) }
    var hygiene by remember { mutableStateOf<GalleryHygieneAnalyzer.HygieneReport?>(null) }
    var clusters by remember { mutableStateOf<List<EventTimelineClusterer.EventCluster>>(emptyList()) }
    var receipts by remember { mutableStateOf<List<ReceiptExpenseExtractor.ExtractedReceipt>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var exifReport by remember { mutableStateOf<MediaForensicsLens.ExifReport?>(null) }
    var selectedPhoto by remember { mutableStateOf<GalleryIndexEntity?>(null) }

    fun loadAll(syncFirst: Boolean = false) {
        scope.launch {
            isLoading = true
            val result = withContext(Dispatchers.IO) {
                val stats = if (syncFirst) LocalPhotoIndexer.syncIncremental(context) else null
                val items = GalleryIndexDao.getInstance(context).getRecent(350)
                val rep = GalleryHygieneAnalyzer.analyzeItems(items)
                val cls = EventTimelineClusterer.cluster(items)
                val rcp = ReceiptExpenseExtractor.syncReceiptsToLedger(context, items)
                Triple(stats, items, Triple(rep, cls, rcp))
            }
            val (stats, items, extra) = result
            allItems = items
            hygiene = extra.first
            clusters = extra.second
            receipts = extra.third
            if (stats != null) {
                statusBanner = "Indexed ${stats.scannedCount} new photo(s) · Total ${stats.totalIndexedCount}"
            }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        val count = withContext(Dispatchers.IO) { GalleryIndexDao.getInstance(context).count() }
        loadAll(syncFirst = count == 0)
    }

    val filteredPhotos = remember(allItems, searchQuery, activeFilter, hygiene) {
        val base = if (searchQuery.isNotBlank()) {
            SemanticGallerySearch.rankCandidates(allItems, searchQuery, limit = 60).map { it.item }
        } else {
            allItems
        }
        when (activeFilter) {
            GalleryFilter.ALL -> base
            GalleryFilter.SCREENSHOTS -> base.filter { it.isScreenshot }
            GalleryFilter.DOCS -> base.filter { it.labels.contains("document") || it.labels.contains("notes") }
            GalleryFilter.DUPLICATES -> hygiene?.duplicateGroups?.flatMap { it.extrasToReview }.orEmpty()
            GalleryFilter.BLURRY -> hygiene?.blurryShots.orEmpty()
            GalleryFilter.SENSITIVE -> hygiene?.sensitiveScreenshots.orEmpty()
            GalleryFilter.CLUSTERS, GalleryFilter.RECEIPTS -> base
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.primary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Smart Gallery Brain",
                    color = palette.primary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${allItems.size} indexed · 100% offline · 0 tokens",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = { loadAll(syncFirst = true) }) {
                Icon(Icons.Default.Refresh, contentDescription = "Sync Gallery", tint = palette.accent)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("e.g. kal wala screenshot, bill, notes...", color = palette.textMuted, fontSize = 13.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GalleryFilter.entries.forEach { filter ->
                val active = activeFilter == filter
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (active) palette.accentContainer else palette.surfaceVariant)
                        .border(1.dp, if (active) palette.accent else palette.divider, RoundedCornerShape(18.dp))
                        .clickable { activeFilter = filter }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = filter.label,
                        color = if (active) palette.primary else palette.secondary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        // Hygiene summary strip
        hygiene?.let { rep ->
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .premiumGlassCard(cornerRadius = 14.dp, accentColor = palette.warning)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricMini("Duplicates", "${rep.duplicateGroups.sumOf { it.extrasToReview.size }}", palette.warning)
                MetricMini("Blurry", "${rep.blurryShots.size}", palette.secondary)
                MetricMini("Sensitive", "${rep.sensitiveScreenshots.size}", palette.error)
                MetricMini("Save", FileOperationsEngine.formatBytes(rep.estimatedRecoverableBytes), palette.success)
            }
        }

        statusBanner?.let { msg ->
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
                    modifier = Modifier.clickable { statusBanner = null }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = palette.accent)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                when (activeFilter) {
                    GalleryFilter.CLUSTERS -> {
                        if (clusters.isEmpty()) {
                            item { EmptyHint("Abhi koi event cluster nahi mila. Sync button dabayein.") }
                        } else {
                            items(clusters, key = { it.id }) { cluster ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .premiumGlassCard(cornerRadius = 14.dp)
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(palette.cyan.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Timeline, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(20.dp))
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cluster.title, color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text("Bucket: ${cluster.bucketHint} · ${cluster.count} photos", color = palette.textMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    GalleryFilter.RECEIPTS -> {
                        if (receipts.isEmpty()) {
                            item { EmptyHint("Abhi koi receipt/bill OCR se detect nahi hua.") }
                        } else {
                            items(receipts, key = { it.mediaId }) { r ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .premiumGlassCard(cornerRadius = 14.dp, accentColor = palette.success)
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(palette.success.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = palette.success, modifier = Modifier.size(20.dp))
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(r.vendor, color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(r.displayName, color = palette.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        text = "₹${String.format(Locale.US, "%.0f", r.amountInr)}",
                                        color = palette.success,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        if (filteredPhotos.isEmpty()) {
                            item { EmptyHint("Is filter mein koi photo nahi mila. Top-right Sync try karein.") }
                        } else {
                            items(filteredPhotos, key = { it.mediaId }) { item ->
                                PhotoIndexCard(
                                    item = item,
                                    onOpen = { SmartPhotoActionBridge.openPhoto(context, item) },
                                    onExif = {
                                        selectedPhoto = item
                                        scope.launch {
                                            exifReport = withContext(Dispatchers.IO) {
                                                MediaForensicsLens.inspect(context, Uri.parse(item.uri))
                                            }
                                        }
                                    },
                                    onToNotes = {
                                        scope.launch {
                                            val res = withContext(Dispatchers.IO) {
                                                NotesToStudyBridge.exportPhotoToNotes(context, item)
                                            }
                                            statusBanner = res.message
                                        }
                                    },
                                    onShare = { SmartPhotoActionBridge.sharePhoto(context, Uri.parse(item.uri)) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    exifReport?.let { report ->
        AlertDialog(
            onDismissRequest = { exifReport = null },
            title = { Text("EXIF Forensics Inspector") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Camera: ${listOfNotNull(report.cameraMake, report.cameraModel).joinToString(" ").ifBlank { "Unknown" }}", fontSize = 12.sp)
                    Text("Captured: ${report.dateTime ?: "Unknown"}", fontSize = 12.sp)
                    Text("Editor Tag: ${report.softwareEditor ?: "None"}${if (report.likelyEdited) " (Likely Edited)" else ""}", fontSize = 12.sp)
                    Text(
                        text = if (report.hasGpsLeak) "GPS Leak: ${report.latitude}, ${report.longitude}" else "GPS Leak: None detected",
                        fontSize = 12.sp,
                        color = if (report.hasGpsLeak) palette.error else palette.success
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val photo = selectedPhoto
                        exifReport = null
                        if (photo != null) {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    MediaForensicsLens.stripMetadataAndShare(context, Uri.parse(photo.uri))
                                }
                                statusBanner = if (res.isSuccess) "EXIF stripped & share sheet opened." else "Metadata strip failed."
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) {
                    Text("Strip & Share")
                }
            },
            dismissButton = {
                TextButton(onClick = { exifReport = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun MetricMini(label: String, value: String, color: Color) {
    val palette = LocalJarvisPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(label, color = palette.textMuted, fontSize = 10.sp)
    }
}

@Composable
private fun EmptyHint(text: String) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = palette.textMuted, fontSize = 13.sp)
    }
}

@Composable
private fun PhotoIndexCard(
    item: GalleryIndexEntity,
    onOpen: () -> Unit,
    onExif: () -> Unit,
    onToNotes: () -> Unit,
    onShare: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val dateStr = remember(item.dateTakenMs) {
        SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()).format(Date(item.dateTakenMs))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .premiumGlassCard(
                cornerRadius = 14.dp,
                accentColor = if (item.hasSensitiveText) palette.error else null
            )
            .clickable(onClick = onOpen)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background((if (item.hasSensitiveText) palette.error else palette.accent).copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.hasSensitiveText) Icons.Default.Security else Icons.Default.Image,
                    contentDescription = null,
                    tint = if (item.hasSensitiveText) palette.error else palette.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.displayName, color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "$dateStr · ${item.bucketName} · ${FileOperationsEngine.formatBytes(item.sizeBytes)}",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MiniTextAction(Icons.Default.Policy, "EXIF", palette.cyan, onExif)
            MiniTextAction(Icons.Default.Description, "To Notes", palette.success, onToNotes)
            MiniTextAction(Icons.Default.Share, "Share", palette.primary, onShare)
            if (item.hasSensitiveText) {
                Spacer(modifier = Modifier.weight(1f))
                Text("SENSITIVE", color = palette.error, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            } else if (item.labels.isNotBlank()) {
                Spacer(modifier = Modifier.weight(1f))
                Text(item.labels.substringBefore(',').uppercase(), color = palette.warning, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun MiniTextAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
