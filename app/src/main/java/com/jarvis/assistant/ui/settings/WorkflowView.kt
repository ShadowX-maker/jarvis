package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.tools.ToolDispatcher
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * F.R.I.D.A.Y. v4.5 — Screen 04: Agentic Workflow & Tools.
 * Vertical node-based multi-step orchestration flowchart with live tool counts,
 * active tool chips, and real audit execution health progress bar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkflowView(
    auditLog: List<ToolDispatcher.AuditEntry>,
    activeModelShortLabel: String,
    activeToolLabel: String?,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val totalCalls = auditLog.size
    val okCalls = auditLog.count { it.ok }
    val successPct = if (totalCalls == 0) 100 else ((okCalls * 100f) / totalCalls).toInt().coerceIn(0, 100)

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
                Column {
                    Text(
                        text = "Agentic Workflow & Tools",
                        style = JarvisTypography.titleLight.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.primary
                    )
                    Text(
                        text = "Task, Document & Multi-Step Execution",
                        style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                        color = palette.secondary
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Step 1: Input Recognition
            FlowNodeCard(
                stepLabel = "Step 1",
                title = "Input Recognition",
                subtitle = "Voice PCM · Screen · Camera · Share",
                accent = Color(0xFF4ADE80),
                modifier = Modifier.fillMaxWidth(0.76f)
            )

            // Branching connectors (1 -> 2 & 2B)
            FlowConnector(branchOut = true)

            // Step 2 & Step 2B side-by-side
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlowNodeCard(
                    stepLabel = "Step 2",
                    title = "Memory & Context",
                    subtitle = "48h Buffer · Facts · Graph",
                    accent = Color(0xFF60A5FA),
                    modifier = Modifier.weight(1f)
                )
                FlowNodeCard(
                    stepLabel = "Step 2B",
                    title = "Tool Dispatch",
                    subtitle = activeToolLabel ?: "112 Live Android Tools",
                    accent = palette.accent,
                    modifier = Modifier.weight(1f)
                )
            }

            // Merging connectors (2 & 2B -> 3)
            FlowConnector(branchOut = false)

            // Step 3: Reasoning & Synthesis
            FlowNodeCard(
                stepLabel = "Step 3",
                title = "Reasoning & Synthesis",
                subtitle = "Model: $activeModelShortLabel · Auto-Fallback",
                accent = Color(0xFFFFC857),
                modifier = Modifier.fillMaxWidth(0.84f)
            )

            // Vertical arrow 3 -> 4
            FlowSingleArrow()

            // Step 4: Final Response
            FlowNodeCard(
                stepLabel = "Step 4",
                title = "Final Voice Response",
                subtitle = "Live Audio + Persistent Turn Log",
                accent = palette.cyan,
                modifier = Modifier.fillMaxWidth(0.76f)
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Tools Active panel (2x2 chips grid matching mockup)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = "Tools Active",
                    style = JarvisTypography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = palette.primary
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ActiveToolBadge("Search · Tavily", palette.success)
                    ActiveToolBadge("Google Maps", palette.cyan)
                    ActiveToolBadge("Clock & IST", Color(0xFFFFC857))
                    ActiveToolBadge("Auto-Memory", Color(0xFF60A5FA))
                    ActiveToolBadge("Calls & Contacts", palette.accent)
                    ActiveToolBadge("Vision & Lens", palette.cyan)
                }

                if (auditLog.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HairlineDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                    val avgMs = auditLog.map { it.durationMs }.filter { it > 0L }.average().let { if (it.isNaN()) 0L else it.toLong() }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recent Dispatches",
                            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                            color = palette.secondary
                        )
                        if (avgMs > 0L) {
                            Text(
                                text = "Avg ${avgMs}ms",
                                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                                color = palette.cyan
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    auditLog.takeLast(4).reversed().forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.tool,
                                style = JarvisTypography.statusMono.copy(fontSize = 11.sp),
                                color = palette.primary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (entry.durationMs > 0L) {
                                    Text(
                                        text = "${entry.durationMs}ms",
                                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                                        color = palette.textMuted
                                    )
                                }
                                Text(
                                    text = if (entry.ok) "OK" else "FAIL",
                                    style = JarvisTypography.statusMono.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (entry.ok) palette.success else palette.error
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Crimson Execution Health Progress Bar (matching mockup bottom card)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (totalCalls == 0) "System Ready · 112 Tools" else "Careful Execution ($okCalls/$totalCalls)",
                        style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = palette.primary
                    )
                    Text(
                        text = "$successPct%",
                        style = JarvisTypography.statusMono.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.cyan
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.background)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = successPct / 100f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(palette.accent, palette.cyan)
                                )
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.SKILLS,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun FlowNodeCard(
    stepLabel: String,
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = stepLabel,
            style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = accent
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = title,
            style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = palette.primary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = JarvisTypography.bodySmall.copy(fontSize = 10.sp),
            color = palette.secondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FlowConnector(branchOut: Boolean) {
    val palette = LocalJarvisPalette.current
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
    ) {
        val midX = size.width / 2f
        val leftX = size.width * 0.25f
        val rightX = size.width * 0.75f
        val c = palette.accent.copy(alpha = 0.75f)
        val sw = 1.8.dp.toPx()
        if (branchOut) {
            drawLine(c, Offset(midX, 0f), Offset(midX, size.height * 0.45f), sw, StrokeCap.Round)
            drawLine(c, Offset(leftX, size.height * 0.45f), Offset(rightX, size.height * 0.45f), sw, StrokeCap.Round)
            drawLine(c, Offset(leftX, size.height * 0.45f), Offset(leftX, size.height), sw, StrokeCap.Round)
            drawLine(c, Offset(rightX, size.height * 0.45f), Offset(rightX, size.height), sw, StrokeCap.Round)
        } else {
            drawLine(c, Offset(leftX, 0f), Offset(leftX, size.height * 0.55f), sw, StrokeCap.Round)
            drawLine(c, Offset(rightX, 0f), Offset(rightX, size.height * 0.55f), sw, StrokeCap.Round)
            drawLine(c, Offset(leftX, size.height * 0.55f), Offset(rightX, size.height * 0.55f), sw, StrokeCap.Round)
            drawLine(c, Offset(midX, size.height * 0.55f), Offset(midX, size.height), sw, StrokeCap.Round)
        }
    }
}

@Composable
private fun FlowSingleArrow() {
    val palette = LocalJarvisPalette.current
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
    ) {
        val midX = size.width / 2f
        val c = palette.accent.copy(alpha = 0.75f)
        val sw = 1.8.dp.toPx()
        drawLine(c, Offset(midX, 0f), Offset(midX, size.height), sw, StrokeCap.Round)
        drawLine(c, Offset(midX - 5.dp.toPx(), size.height - 6.dp.toPx()), Offset(midX, size.height), sw, StrokeCap.Round)
        drawLine(c, Offset(midX + 5.dp.toPx(), size.height - 6.dp.toPx()), Offset(midX, size.height), sw, StrokeCap.Round)
    }
}

@Composable
private fun ActiveToolBadge(label: String, dotColor: Color) {
    val palette = LocalJarvisPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.background)
            .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
            color = palette.primary
        )
    }
}
