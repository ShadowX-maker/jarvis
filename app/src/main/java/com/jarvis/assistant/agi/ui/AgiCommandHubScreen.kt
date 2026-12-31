package com.jarvis.assistant.agi.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.agi.EcoBudgetController
import com.jarvis.assistant.agi.ExpenseLedgerEngine
import com.jarvis.assistant.agi.HabitPatternLearner
import com.jarvis.assistant.agi.NotificationTriageEngine
import com.jarvis.assistant.agi.PersonalRagEngine
import com.jarvis.assistant.agi.WorkflowTemplateEngine
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.util.Locale

/**
 * Unified Obsidian/Multi-Theme Glass Hub for F.R.I.D.A.Y. v8.6 AGI modules:
 * #1 Notification Triage, #3 Offline RAG, #4 Habit Automator, #5 Workflow Templates,
 * #7 Local Expense Ledger, and #8 Eco Mode Report Card.
 */
@Composable
fun AgiCommandHubScreen(
    onRunWorkflow: (String) -> Unit,
    onIndexRag: () -> Int,
    onBack: () -> Unit,
    onOpenFileManager: () -> Unit = {},
    onOpenSmartGallery: () -> Unit = {},
    onOpenStorageBrain: () -> Unit = {},
    onOpenPhantom: () -> Unit = {}
) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current

    var ecoManual by remember { mutableStateOf(false) }
    var report by remember {
        mutableStateOf(
            EcoBudgetController.EfficiencyReport(
                totalCalls = 0,
                zeroApiOrCachedCalls = 0,
                cloudCalls = 0,
                savedPercent = 0,
                estimatedTokensUsed = 0,
                ecoActive = false,
                ragChunks = 0,
                habitSuggestions = 0,
                headline = "Loading..."
            )
        )
    }
    var statusBanner by remember { mutableStateOf("") }
    var ragCount by remember { mutableStateOf(0) }
    var triageRecent by remember { mutableStateOf(emptyList<NotificationTriageEngine.TriagedNotification>()) }
    var habits by remember { mutableStateOf(emptyList<HabitPatternLearner.HabitSuggestion>()) }
    var monthExpenses by remember { mutableStateOf(emptyList<ExpenseLedgerEngine.ExpenseEntry>()) }
    var storageFreePct by remember { mutableStateOf(-1) }
    val monthTotal = remember(monthExpenses) { monthExpenses.sumOf { it.amountInr } }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val eco = runCatching { EcoBudgetController.isManualEcoEnabled(context) }.getOrDefault(false)
            val rep = runCatching { EcoBudgetController.buildWeeklyReport(context) }.getOrNull()
            val rag = runCatching { PersonalRagEngine.getInstance(context).getChunkCount() }.getOrDefault(0)
            val tri = runCatching { NotificationTriageEngine.recent(15) }.getOrDefault(emptyList())
            val hab = runCatching { HabitPatternLearner.getInstance(context).getSuggestions() }.getOrDefault(emptyList())
            val exp = runCatching { ExpenseLedgerEngine.getInstance(context).getCurrentMonthEntries() }.getOrDefault(emptyList())
            val freePct = runCatching {
                val stat = android.os.StatFs(android.os.Environment.getExternalStorageDirectory().path)
                val total = stat.totalBytes.coerceAtLeast(1L)
                ((stat.availableBytes * 100L) / total).toInt().coerceIn(0, 100)
            }.getOrDefault(0)
            listOf(eco, rep, rag, tri, hab, exp, freePct)
        }
        ecoManual = loaded[0] as Boolean
        (loaded[1] as? EcoBudgetController.EfficiencyReport)?.let { report = it }
        ragCount = loaded[2] as Int
        @Suppress("UNCHECKED_CAST")
        triageRecent = loaded[3] as List<NotificationTriageEngine.TriagedNotification>
        @Suppress("UNCHECKED_CAST")
        habits = loaded[4] as List<HabitPatternLearner.HabitSuggestion>
        @Suppress("UNCHECKED_CAST")
        monthExpenses = loaded[5] as List<ExpenseLedgerEngine.ExpenseEntry>
        storageFreePct = loaded[6] as Int
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.68f)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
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
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp)
                    .clickable(onClick = onBack)
            ) {
                Icon(JarvisIcons.Back, contentDescription = "Back", tint = palette.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "AGI Hub",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        "Zero-token local intelligence & workflows",
                        style = JarvisTypography.bodySmall,
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (report.ecoActive) palette.success.copy(alpha = 0.16f) else palette.accentContainer)
                    .border(1.dp, if (report.ecoActive) palette.success.copy(alpha = 0.55f) else palette.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    if (report.ecoActive) "ECO ON" else "${report.savedPercent}% SAVED",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = if (report.ecoActive) palette.success else palette.accent,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (statusBanner.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .premiumGlassCard(cornerRadius = 12.dp, accentHighlight = true)
                    .padding(10.dp)
            ) {
                Text(statusBanner, style = JarvisTypography.bodySmall, color = palette.primary)
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        // PROJECT PHANTOM — Intelligence Division Entry Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .premiumGlassCard(cornerRadius = 14.dp, activeGlow = true, accentColor = palette.accent)
                .clickable { onOpenPhantom() }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PROJECT PHANTOM",
                    style = JarvisTypography.statusMono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    color = palette.accent
                )
                Text(
                    text = "Public-Source OSINT Intelligence Room",
                    style = JarvisTypography.bodySmall,
                    color = palette.secondary
                )
            }
            Text(
                text = "OPEN →",
                color = palette.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
        Spacer(modifier = Modifier.height(10.dp))

        // #8 Eco Mode & Efficiency Report Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .premiumGlassCard(cornerRadius = 16.dp, elevated = true, accentHighlight = true)
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ECO BUDGET & REPORT", style = JarvisTypography.statusMono.copy(fontSize = 10.sp), color = palette.accent)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(report.headline, style = JarvisTypography.bodyLight, color = palette.primary)
                }
                Switch(
                    checked = ecoManual,
                    onCheckedChange = {
                        ecoManual = it
                        EcoBudgetController.setManualEcoEnabled(context, it)
                        report = EcoBudgetController.buildWeeklyReport(context)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.success,
                        checkedTrackColor = palette.success.copy(alpha = 0.35f)
                    )
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricPill("ZERO-API", "${report.zeroApiOrCachedCalls}", palette.success, Modifier.weight(1f))
                MetricPill("CLOUD", "${report.cloudCalls}", palette.cyan, Modifier.weight(1f))
                MetricPill("RAG", "$ragCount", palette.accent, Modifier.weight(1f))
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // #5 One-Command Workflow Templates
        SectionLabel("WORKFLOW TEMPLATES")
        Spacer(modifier = Modifier.height(8.dp))
        WorkflowTemplateEngine.templates.forEach { tpl ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .premiumGlassCard(cornerRadius = 14.dp)
                    .clickable {
                        onRunWorkflow(tpl.id)
                        statusBanner = "Started '${tpl.title}' workflow on HUD."
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tpl.title, style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                    Text(tpl.subtitle, style = JarvisTypography.bodySmall, color = palette.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text("Run", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.Bold), color = palette.accent)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // #3 Offline Personal RAG
        SectionLabel("OFFLINE KNOWLEDGE RAG")
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .premiumGlassCard(cornerRadius = 14.dp)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("$ragCount indexed chunks", style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                Text("Notes + Documents/FRIDAY/ (.txt, .md, .csv) · 0 tokens", style = JarvisTypography.bodySmall, color = palette.secondary)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.accentContainer)
                    .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                    .clickable {
                        ragCount = onIndexRag()
                        statusBanner = "Offline RAG re-indexed: $ragCount chunks ready."
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Index", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.accent)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // #1 Smart Notification Triage
        SectionLabel("SMART NOTIFICATION TRIAGE")
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .premiumGlassCard(cornerRadius = 14.dp)
                .padding(12.dp)
        ) {
            Text(
                NotificationTriageEngine.buildBriefingSummary(triageRecent),
                style = JarvisTypography.bodySmall,
                color = palette.primary
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // #4 Habit Suggestions
        SectionLabel("AUTO-SKILL HABIT SUGGESTIONS")
        Spacer(modifier = Modifier.height(8.dp))
        if (habits.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .premiumGlassCard(cornerRadius = 14.dp)
                    .padding(12.dp)
            ) {
                Text("Keep using Friday — repeated routines (3+ hits) appear here automatically.", style = JarvisTypography.bodySmall, color = palette.secondary)
            }
        } else {
            habits.forEach { h ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .premiumGlassCard(cornerRadius = 14.dp, accentHighlight = true)
                        .padding(12.dp)
                ) {
                    Text("${h.suggestedName} · ${h.timeLabel}", style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                    Text("Actions: ${h.actions.joinToString(", ")} (${h.totalHits}x)", style = JarvisTypography.bodySmall, color = palette.secondary)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // #7 Local Expense Ledger
        SectionLabel("EXPENSE LEDGER (THIS MONTH)")
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .premiumGlassCard(cornerRadius = 14.dp)
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("₹${"%.0f".format(monthTotal)}", style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold), color = palette.primary)
                Text("${monthExpenses.size} logged entries · 0 bank app access", style = JarvisTypography.bodySmall, color = palette.secondary)
            }
            val topCat = monthExpenses.groupBy { it.category }.maxByOrNull { e -> e.value.sumOf { it.amountInr } }?.key ?: "—"
            Text(topCat.uppercase(Locale.US), style = JarvisTypography.statusMono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold), color = palette.cyan)
        }

        Spacer(modifier = Modifier.height(14.dp))
        com.jarvis.assistant.core.v11.ui.FridayV11BrainCard()

        Spacer(modifier = Modifier.height(14.dp))
        SectionLabel("SYSTEM VITALITY (v10.0)")
        Spacer(modifier = Modifier.height(8.dp))
        val trustSnap = com.jarvis.assistant.security.agi.AdaptiveTrustEngine.state.value
        com.jarvis.assistant.ui.components.SystemVitalityStrip(
            trustScore = trustSnap.score,
            freePercent = if (storageFreePct >= 0) storageFreePct else 0,
            auditStatus = if (trustSnap.score >= 70) "CLEAN" else "REVIEW"
        )

        Spacer(modifier = Modifier.height(12.dp))
        SectionLabel("FILES · GALLERY · STORAGE (v9.9)")
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricPill(
                label = "FILE MGR",
                value = "Zip / Ops",
                tint = palette.warning,
                modifier = Modifier.weight(1f).clickable { onOpenFileManager() }
            )
            MetricPill(
                label = "GALLERY",
                value = "EXIF / OCR",
                tint = palette.cyan,
                modifier = Modifier.weight(1f).clickable { onOpenSmartGallery() }
            )
            MetricPill(
                label = "STORAGE",
                value = "Clean / ROI",
                tint = palette.success,
                modifier = Modifier.weight(1f).clickable { onOpenStorageBrain() }
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun SectionLabel(text: String) {
    val palette = LocalJarvisPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(palette.accent))
        Text(text, style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = palette.secondary)
    }
}

@Composable
private fun MetricPill(label: String, value: String, tint: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.12f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = JarvisTypography.titleLight.copy(fontWeight = FontWeight.Bold), color = palette.primary)
        Text(label, style = JarvisTypography.statusMono.copy(fontSize = 9.sp), color = tint)
    }
}
