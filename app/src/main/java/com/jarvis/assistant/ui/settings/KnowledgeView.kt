package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisContactStore
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.data.JarvisModeStore
import com.jarvis.assistant.data.JarvisTaskStore
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * F.R.I.D.A.Y. v4.5 — Screen 05: Knowledge & Second Brain.
 * Dark search bar, interactive crimson radial node graph (7 core categories),
 * category filter pill row, and 2x2 grid of compact memory cards.
 */
@Composable
fun KnowledgeView(
    memoryItems: List<JarvisMemoryStore.MemoryItem>,
    tasks: List<JarvisTaskStore.TaskItem>,
    aliases: List<JarvisContactStore.ContactAlias>,
    vips: List<String>,
    modes: List<JarvisModeStore.ModeProfile>,
    activeModeName: String,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("all") }

    val categories = listOf(
        "project" to "Projects",
        "people" to "People",
        "goal" to "Goals",
        "habit" to "Habits",
        "preference" to "Prefs",
        "watchlist" to "Watchlist",
        "general" to "General"
    )

    val counts = remember(memoryItems, aliases, vips, tasks) {
        mapOf(
            "project" to memoryItems.count { it.category == JarvisMemoryStore.MemoryCategory.PROJECT },
            "people" to memoryItems.count { it.category == JarvisMemoryStore.MemoryCategory.PEOPLE } + aliases.size + vips.size,
            "goal" to memoryItems.count { it.category == JarvisMemoryStore.MemoryCategory.GOAL } + tasks.count { !it.done },
            "habit" to memoryItems.count { it.category == JarvisMemoryStore.MemoryCategory.HABIT },
            "preference" to memoryItems.count { it.category == JarvisMemoryStore.MemoryCategory.PREFERENCE },
            "watchlist" to memoryItems.count { it.category == JarvisMemoryStore.MemoryCategory.WATCHLIST },
            "general" to memoryItems.count { it.category == JarvisMemoryStore.MemoryCategory.GENERAL }
        )
    }

    val filteredMemories = remember(memoryItems, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        memoryItems.filter { item ->
            val catOk = selectedCategory == "all" || item.category.key == selectedCategory
            val qOk = q.isEmpty() || item.text.lowercase().contains(q) || item.category.label.lowercase().contains(q)
            catOk && qOk
        }.sortedByDescending { it.updatedAtMs }
    }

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
            verticalAlignment = Alignment.CenterVertically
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
                    text = "Knowledge & Second Brain",
                    style = JarvisTypography.titleLight.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = palette.primary
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            // Dark Search Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                Canvas(modifier = Modifier.size(14.dp)) {
                    drawCircle(
                        color = palette.secondary,
                        radius = size.minDimension * 0.34f,
                        center = Offset(size.width * 0.42f, size.height * 0.42f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6.dp.toPx())
                    )
                    drawLine(
                        color = palette.secondary,
                        start = Offset(size.width * 0.68f, size.height * 0.68f),
                        end = Offset(size.width * 0.94f, size.height * 0.94f),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Search memories, notes, files...",
                            style = JarvisTypography.bodySmall.copy(fontSize = 13.sp),
                            color = palette.secondary
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = JarvisTypography.bodySmall.copy(fontSize = 13.sp, color = palette.primary),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Radial Node Graph (bright glowing crimson core -> 7 outer category nodes)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(256.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.28f), RoundedCornerShape(22.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val radius = (size.minDimension * 0.36f)

                    // Volumetric crimson bloom halo
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.accent.copy(alpha = 0.42f), palette.accent.copy(alpha = 0.12f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = radius * 1.45f
                        ),
                        radius = radius * 1.45f,
                        center = Offset(cx, cy)
                    )

                    // Dual subtle orbital rings
                    drawCircle(
                        color = palette.accent.copy(alpha = 0.20f),
                        radius = radius,
                        center = Offset(cx, cy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                    )
                    drawCircle(
                        color = palette.cyan.copy(alpha = 0.12f),
                        radius = radius * 0.56f,
                        center = Offset(cx, cy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.9.dp.toPx())
                    )

                    categories.forEachIndexed { idx, (key, _) ->
                        val angle = (-PI / 2.0) + (2.0 * PI * idx / categories.size)
                        val nx = cx + (cos(angle) * radius).toFloat()
                        val ny = cy + (sin(angle) * radius).toFloat()
                        val active = selectedCategory == key
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    if (active) palette.cyan else palette.accent.copy(alpha = 0.72f),
                                    if (active) palette.accent else palette.accent.copy(alpha = 0.28f)
                                ),
                                start = Offset(cx, cy),
                                end = Offset(nx, ny)
                            ),
                            start = Offset(cx, cy),
                            end = Offset(nx, ny),
                            strokeWidth = if (active) 2.2.dp.toPx() else 1.2.dp.toPx()
                        )
                        drawCircle(
                            color = palette.accent.copy(alpha = if (active) 0.35f else 0.14f),
                            radius = if (active) 25.dp.toPx() else 20.dp.toPx(),
                            center = Offset(nx, ny)
                        )
                        drawCircle(
                            color = if (active) palette.accent else palette.surfaceElevated,
                            radius = if (active) 19.dp.toPx() else 16.dp.toPx(),
                            center = Offset(nx, ny)
                        )
                        drawCircle(
                            color = if (active) palette.cyan else palette.accent.copy(alpha = 0.58f),
                            radius = if (active) 19.dp.toPx() else 16.dp.toPx(),
                            center = Offset(nx, ny),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4.dp.toPx())
                        )
                    }

                    // Radiant center crimson hub with soft white-hot core
                    drawCircle(
                        color = palette.accent.copy(alpha = 0.30f),
                        radius = 30.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFFD6D1), palette.cyan, palette.accent),
                            center = Offset(cx, cy),
                            radius = 22.dp.toPx()
                        ),
                        radius = 20.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                }

                // Tappable outer node labels positioned around the ring
                androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val w = maxWidth
                    val h = maxHeight
                    val r = (minOf(w, h) * 0.36f)
                    categories.forEachIndexed { idx, (key, label) ->
                        val angle = (-PI / 2.0) + (2.0 * PI * idx / categories.size)
                        val dx = (cos(angle) * r.value).dp
                        val dy = (sin(angle) * r.value).dp
                        val count = counts[key] ?: 0
                        val active = selectedCategory == key
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(
                                    start = if (dx.value > 0) dx * 2 else 0.dp,
                                    end = if (dx.value < 0) (-dx) * 2 else 0.dp,
                                    top = if (dy.value > 0) dy * 2 else 0.dp,
                                    bottom = if (dy.value < 0) (-dy) * 2 else 0.dp
                                )
                                .clickable {
                                    selectedCategory = if (selectedCategory == key) "all" else key
                                }
                        ) {
                            Text(
                                text = "$count",
                                style = JarvisTypography.labelMedium.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (active) Color.White else palette.primary
                            )
                            Text(
                                text = label,
                                style = JarvisTypography.statusMono.copy(fontSize = 8.sp),
                                color = if (active) palette.cyan else palette.secondary,
                                maxLines = 1
                            )
                        }
                    }

                    // Center core count badge
                    Text(
                        text = "${memoryItems.size}",
                        style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Category Filter Pill Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KnowledgePill("All", selectedCategory == "all") { selectedCategory = "all" }
                categories.forEach { (key, label) ->
                    KnowledgePill(label, selectedCategory == key) {
                        selectedCategory = if (selectedCategory == key) "all" else key
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Memory Cards",
                    style = JarvisTypography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = palette.primary
                )
                Text(
                    text = "Manage all",
                    style = JarvisTypography.labelMedium,
                    color = palette.cyan,
                    modifier = Modifier.clickable { onSelectNavTab(JarvisNavTab.MEMORY) }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2x2 Compact Memory Cards Grid (matching mockup)
            if (filteredMemories.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                        .padding(20.dp)
                ) {
                    Text(
                        text = "No memories match this filter yet. Tell Friday \"yaad rakh...\" or just chat naturally—Auto-Memory captures key facts automatically!",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val displayItems = filteredMemories.take(8)
                val rows = displayItems.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { item ->
                                MemoryGridCard(
                                    categoryLabel = item.category.label,
                                    text = item.text,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (activeModeName.isNotBlank() || modes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Active Mode: ${activeModeName.ifBlank { "Default" }} · ${modes.size} saved profile(s)",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                    color = palette.secondary
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.MEMORY,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun KnowledgePill(label: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) palette.accent else palette.surfaceVariant)
            .border(1.dp, if (active) palette.accent else palette.divider, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(
                fontSize = 11.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (active) Color.White else palette.primary
        )
    }
}

@Composable
private fun MemoryGridCard(
    categoryLabel: String,
    text: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(palette.accent)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = categoryLabel,
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = palette.cyan
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = text,
            style = JarvisTypography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = palette.primary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}
