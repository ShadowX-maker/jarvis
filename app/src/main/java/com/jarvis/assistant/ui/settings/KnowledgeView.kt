package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisContactStore
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.data.JarvisModeStore
import com.jarvis.assistant.data.JarvisTaskStore
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class GraphNode(
    val label: String,
    val group: String,
    val weight: Float
)

/**
 * F.R.I.D.A.Y. Screen 03 — Context & Knowledge Network:
 * Displays extracted entity chips and a Stark-style crimson radial node graph
 * linking saved memories, contacts/aliases, modes, and active tasks to Friday's core.
 */
@OptIn(ExperimentalLayoutApi::class)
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

    val nodes = remember(memoryItems, tasks, aliases, vips, modes) {
        buildList {
            memoryItems.take(6).forEach { add(GraphNode(it.text.take(18), it.category.label, 1.0f)) }
            aliases.take(4).forEach { add(GraphNode(it.alias, "Alias", 0.9f)) }
            vips.take(3).forEach { add(GraphNode(it, "VIP", 1.1f)) }
            modes.take(3).forEach { add(GraphNode(it.name, "Mode", 0.85f)) }
            tasks.filterNot { it.done }.take(4).forEach { add(GraphNode(it.title.take(16), "Task", 0.8f)) }
        }.take(16)
    }

    val entityChips = remember(memoryItems, aliases, vips, activeModeName) {
        buildList {
            if (activeModeName.isNotBlank()) add("Mode: $activeModeName")
            vips.take(4).forEach { add("VIP: $it") }
            aliases.take(4).forEach { add("${it.alias} → ${it.target.take(14)}") }
            memoryItems.map { it.category.label }.distinct().forEach { add(it) }
        }.distinct().take(12)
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            SettingsTopBar(title = "Knowledge Graph", backLabel = "back", onBack = onBack)

            // Context summary card
            JarvisCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp, horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    GraphStat("Memories", memoryItems.size.toString(), palette.accent)
                    GraphStat("Contacts", (aliases.size + vips.size).toString(), palette.cyan)
                    GraphStat("Modes", modes.size.toString(), palette.teal)
                    GraphStat("Tasks", tasks.count { !it.done }.toString(), palette.warning)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            JarvisSectionHeader("Entities & Active Context")
            JarvisCard {
                if (entityChips.isEmpty()) {
                    Text(
                        text = "Teach Friday facts, aliases, or modes to populate your context graph.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        entityChips.forEach { chip ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.accentContainer)
                                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = chip,
                                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                                    color = palette.primary
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            JarvisSectionHeader("Network / Knowledge (${nodes.size} nodes)")
            JarvisCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(270.dp)
                        .padding(12.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val orbitOuter = (size.minDimension / 2f) * 0.80f
                        val orbitInner = orbitOuter * 0.56f

                        // Faint concentric radar rings.
                        drawCircle(
                            color = palette.accent.copy(alpha = 0.14f),
                            radius = orbitOuter,
                            center = Offset(cx, cy),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                        )
                        drawCircle(
                            color = palette.accent.copy(alpha = 0.10f),
                            radius = orbitInner,
                            center = Offset(cx, cy),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
                        )

                        // Compute node positions on inner & outer orbits.
                        val positions = nodes.mapIndexed { idx, _ ->
                            val isInner = idx % 2 == 0
                            val r = if (isInner) orbitInner else orbitOuter
                            val angle = (idx * (360f / nodes.size.coerceAtLeast(1)) - 90f) * (PI / 180.0)
                            Offset(
                                cx + cos(angle).toFloat() * r,
                                cy + sin(angle).toFloat() * r
                            )
                        }

                        // Draw crimson connecting edges from core & cross-links.
                        positions.forEachIndexed { idx, pos ->
                            drawLine(
                                color = palette.accent.copy(alpha = 0.42f),
                                start = Offset(cx, cy),
                                end = pos,
                                strokeWidth = 1.2.dp.toPx()
                            )
                            if (idx > 0 && idx % 2 == 0) {
                                drawLine(
                                    color = palette.cyan.copy(alpha = 0.22f),
                                    start = positions[idx - 1],
                                    end = pos,
                                    strokeWidth = 0.9.dp.toPx()
                                )
                            }
                        }

                        // Draw satellite nodes.
                        positions.forEachIndexed { idx, pos ->
                            val node = nodes[idx]
                            val nodeColor = when (node.group) {
                                "VIP" -> palette.accent
                                "Alias" -> palette.cyan
                                "Mode" -> palette.success
                                "Task" -> palette.warning
                                else -> palette.teal
                            }
                            drawCircle(
                                color = nodeColor.copy(alpha = 0.22f),
                                radius = (11f * node.weight).dp.toPx(),
                                center = pos
                            )
                            drawCircle(
                                color = nodeColor,
                                radius = (5.5f * node.weight).dp.toPx(),
                                center = pos
                            )
                        }

                        // Central Friday Core Brain node with radial glow.
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    palette.accent.copy(alpha = 0.55f),
                                    Color.Transparent
                                ),
                                center = Offset(cx, cy),
                                radius = 34.dp.toPx()
                            ),
                            radius = 34.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = palette.accent,
                            radius = 12.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.9f),
                            radius = 4.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                    }

                    // Legend overlay at bottom.
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        LegendDot("VIP", palette.accent)
                        LegendDot("Alias", palette.cyan)
                        LegendDot("Memory", palette.teal)
                        LegendDot("Mode", palette.success)
                        LegendDot("Task", palette.warning)
                    }
                }
            }

            if (nodes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                JarvisSectionHeader("Linked Nodes")
                JarvisCard {
                    nodes.forEachIndexed { idx, node ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = node.label,
                                style = JarvisTypography.bodyLight,
                                color = palette.primary
                            )
                            Text(
                                text = node.group,
                                style = JarvisTypography.statusMono,
                                color = palette.cyan
                            )
                        }
                        if (idx < nodes.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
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
private fun GraphStat(label: String, value: String, color: Color) {
    val palette = LocalJarvisPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = color
        )
        Text(
            text = label,
            style = JarvisTypography.bodySmall,
            color = palette.secondary
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    val palette = LocalJarvisPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(color)
                .height(6.dp)
                .padding(start = 6.dp)
        )
        Text(
            text = label,
            style = JarvisTypography.bodySmall.copy(fontSize = 10.sp),
            color = palette.secondary
        )
    }
}
