package com.jarvis.assistant.phantom.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.phantom.EvidenceClass
import com.jarvis.assistant.phantom.FridayPhantomSupervisor
import com.jarvis.assistant.phantom.InvestigationDepth
import com.jarvis.assistant.phantom.InvestigationScope
import com.jarvis.assistant.phantom.PhantomDatabase
import com.jarvis.assistant.phantom.PhantomDossier
import com.jarvis.assistant.phantom.PhantomInvestigation
import com.jarvis.assistant.phantom.PhantomReportExporter
import com.jarvis.assistant.phantom.PhantomStage
import com.jarvis.assistant.phantom.StatementType
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * F.R.I.D.A.Y. INTELLIGENCE DIVISION — PROJECT PHANTOM Interactive Intelligence Room.
 * Obsidian + Crimson workstation covering Screens A–J:
 * Command Center, Live Progress, Subject Overview, Evidence Room, Timeline,
 * Relationship Map, Source Reliability, Final Briefing (PDF Export), and Ask Friday.
 */
@Composable
fun IntelligenceRoomScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val scope = rememberCoroutineScope()
    val liveRun by FridayPhantomSupervisor.liveState.collectAsState()

    val tabs = listOf("Command", "Overview", "Evidence", "Timeline", "Map", "Briefing", "Ask Friday")
    var activeTab by remember { mutableStateOf("Command") }

    var savedList by remember { mutableStateOf(emptyList<PhantomInvestigation>()) }
    var activeDossier by remember { mutableStateOf<PhantomDossier?>(null) }
    var statusBanner by remember { mutableStateOf("") }

    // Input form state (Screen A)
    var fullName by remember { mutableStateOf("") }
    var org by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    var profileUrl by remember { mutableStateOf("") }
    var selectedScope by remember { mutableStateOf(InvestigationScope.COMPLETE) }
    var selectedDepth by remember { mutableStateOf(InvestigationDepth.STANDARD) }
    var consentChecked by remember { mutableStateOf(false) }

    // Evidence filter (Screen E)
    var evFilter by remember { mutableStateOf<EvidenceClass?>(null) }

    // Ask Friday (Screen J)
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }

    fun refreshList() {
        scope.launch {
            val list = withContext(Dispatchers.IO) {
                PhantomDatabase.getInstance(context).listInvestigations()
            }
            savedList = list
        }
    }

    LaunchedEffect(Unit) { refreshList() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "PROJECT PHANTOM",
                    color = palette.primary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Every lead matters. Every claim needs evidence.",
                    color = palette.secondary,
                    fontSize = 10.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(10.dp))
                    .clickable { onBack() }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Back", color = palette.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Tab Strip
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tabs.forEach { tab ->
                val selected = activeTab == tab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) palette.accentContainer else palette.surfaceVariant)
                        .border(1.dp, if (selected) palette.accent else palette.divider, RoundedCornerShape(999.dp))
                        .clickable { activeTab = tab }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = tab,
                        color = if (selected) palette.primary else palette.secondary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (statusBanner.isNotBlank()) {
            Text(text = statusBanner, color = palette.cyan, fontSize = 11.sp)
        }

        // Live Progress Bar (Screen B)
        if (liveRun.running) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .premiumGlassCard(cornerRadius = 14.dp, activeGlow = true, accentColor = palette.accent)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "LIVE STAGE ${liveRun.stage.order}/${PhantomStage.entries.size}: ${liveRun.stage.label}",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(text = liveRun.statusText, color = palette.secondary, fontSize = 11.sp)
                liveRun.activeInvestigationId?.let { id ->
                    Text(
                        text = "Cancel Investigation",
                        color = palette.warning,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { FridayPhantomSupervisor.requestCancel(id) }
                    )
                }
            }
        }

        when (activeTab) {
            "Command" -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .premiumGlassCard(cornerRadius = 16.dp, activeGlow = true, accentColor = palette.accent)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("INITIATE PUBLIC-SOURCE INVESTIGATION", color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = fullName, onValueChange = { fullName = it },
                        label = { Text("Full Name (Public Professional)") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    OutlinedTextField(
                        value = org, onValueChange = { org = it },
                        label = { Text("Organization / Company (recommended)") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    OutlinedTextField(
                        value = role, onValueChange = { role = it },
                        label = { Text("Role / Title (optional)") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    OutlinedTextField(
                        value = profileUrl, onValueChange = { profileUrl = it },
                        label = { Text("Public Profile URL (optional)") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )

                    Text("Depth", color = palette.secondary, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        InvestigationDepth.entries.forEach { d ->
                            val sel = selectedDepth == d
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) palette.accentContainer else palette.surfaceVariant)
                                    .border(1.dp, if (sel) palette.accent else palette.divider, RoundedCornerShape(8.dp))
                                    .clickable { selectedDepth = d }
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                            ) {
                                Text(d.label, color = if (sel) palette.primary else palette.secondary, fontSize = 10.sp)
                            }
                        }
                    }

                    // Pre-start consent notice
                    Text(
                        text = (if (consentChecked) "[✓] " else "[ ] ") +
                            "I confirm this is a public-source professional investigation (no private dossiers, no face ID, stored locally).",
                        color = if (consentChecked) palette.success else palette.warning,
                        fontSize = 10.sp,
                        modifier = Modifier.clickable { consentChecked = !consentChecked }
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (consentChecked && fullName.isNotBlank()) palette.accent else palette.surfaceVariant)
                            .clickable {
                                if (!consentChecked || fullName.isBlank()) {
                                    statusBanner = "Enter a name and confirm the public-source consent notice first."
                                } else {
                                    scope.launch {
                                        statusBanner = "Starting PROJECT PHANTOM..."
                                        val res = FridayPhantomSupervisor.runInvestigation(
                                            context = context,
                                            fullName = fullName,
                                            profileUrl = profileUrl,
                                            organization = org,
                                            role = role,
                                            scope = selectedScope,
                                            depth = selectedDepth,
                                            consentConfirmed = true
                                        )
                                        res.onSuccess { d ->
                                            activeDossier = d
                                            activeTab = "Overview"
                                            statusBanner = "Completed: ${d.sources.size} sources, ${d.claims.size} claims."
                                            refreshList()
                                        }.onFailure { err ->
                                            statusBanner = "Error: ${err.message}"
                                        }
                                    }
                                }
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("START INVESTIGATION", color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (savedList.isNotEmpty()) {
                    Text("Saved Investigations", color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    savedList.forEach { inv ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumGlassCard(cornerRadius = 12.dp, activeGlow = false, accentColor = palette.divider)
                                .clickable {
                                    scope.launch {
                                        val d = withContext(Dispatchers.IO) { PhantomDatabase.getInstance(context).loadDossier(inv.id) }
                                        activeDossier = d
                                        activeTab = "Overview"
                                    }
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(inv.title, color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("${inv.depth.label} · ${inv.status.name}", color = palette.secondary, fontSize = 10.sp)
                            }
                            Text(
                                text = "Delete",
                                color = palette.accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { PhantomDatabase.getInstance(context).deleteInvestigation(inv.id) }
                                        if (activeDossier?.investigation?.id == inv.id) activeDossier = null
                                        refreshList()
                                        statusBanner = "Investigation deleted locally."
                                    }
                                }
                            )
                        }
                    }
                }
            }

            "Overview" -> {
                val d = activeDossier
                if (d == null) {
                    Text("Select or run an investigation from Command Center.", color = palette.secondary, fontSize = 12.sp)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .premiumGlassCard(cornerRadius = 14.dp, activeGlow = true, accentColor = palette.accent)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(d.subject.fullName, color = palette.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Identity Match: ${d.subject.identityMatch.label}", color = palette.cyan, fontSize = 11.sp)
                        Text(d.subject.identityNotes, color = palette.secondary, fontSize = 10.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Sources: ${d.sources.size} · Evidence: ${d.evidence.size} · Claims: ${d.claims.size} · Timeline: ${d.timeline.size}",
                            color = palette.primary, fontSize = 11.sp
                        )
                        Text(d.investigation.limitationsNote, color = palette.warning, fontSize = 10.sp)
                    }
                }
            }

            "Evidence" -> {
                val d = activeDossier
                if (d == null) {
                    Text("No active investigation loaded.", color = palette.secondary, fontSize = 12.sp)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(null, *EvidenceClass.entries.toTypedArray()).forEach { cls ->
                            val sel = evFilter == cls
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (sel) palette.accentContainer else palette.surfaceVariant)
                                    .clickable { evFilter = cls }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(cls?.label ?: "All", color = if (sel) palette.primary else palette.secondary, fontSize = 10.sp)
                            }
                        }
                    }
                    val shown = if (evFilter == null) d.evidence else d.evidence.filter { it.classification == evFilter }
                    shown.forEach { ev ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumGlassCard(cornerRadius = 12.dp, activeGlow = false, accentColor = palette.divider)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("${ev.id} · ${ev.classification.label} · ${ev.reliability.name}", color = palette.cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(ev.sourceTitle, color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(ev.excerpt, color = palette.secondary, fontSize = 11.sp)
                            Text(ev.sourceUrl, color = palette.warning, fontSize = 9.sp)
                        }
                    }
                }
            }

            "Timeline" -> {
                val d = activeDossier
                if (d == null) Text("No active investigation loaded.", color = palette.secondary, fontSize = 12.sp)
                else d.timeline.forEach { t ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .premiumGlassCard(cornerRadius = 12.dp, activeGlow = false, accentColor = palette.divider)
                            .padding(10.dp)
                    ) {
                        Text(
                            "${t.dateDisplay} · ${t.precision.name}" + if (t.hasConflict) " · CONFLICT" else "",
                            color = if (t.hasConflict) palette.warning else palette.cyan,
                            fontSize = 10.sp, fontWeight = FontWeight.Bold
                        )
                        Text(t.milestone, color = palette.primary, fontSize = 11.sp)
                        Text("Ref: ${t.evidenceId}", color = palette.secondary, fontSize = 9.sp)
                    }
                }
            }

            "Map" -> {
                val d = activeDossier
                if (d == null) Text("No active investigation loaded.", color = palette.secondary, fontSize = 12.sp)
                else d.relationships.forEach { r ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .premiumGlassCard(cornerRadius = 10.dp, activeGlow = false, accentColor = palette.divider)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${r.fromEntity} —[${r.relation}]→ ${r.toEntity}", color = palette.primary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text(r.evidenceId, color = palette.cyan, fontSize = 9.sp)
                    }
                }
            }

            "Briefing" -> {
                val d = activeDossier
                if (d == null) Text("No active investigation loaded.", color = palette.secondary, fontSize = 12.sp)
                else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accent)
                            .clickable {
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) { PhantomReportExporter.exportPdf(context, d) }
                                    statusBanner = res.fold(
                                        onSuccess = { "PDF exported: ${it.name}" },
                                        onFailure = { "Export failed: ${it.message}" }
                                    )
                                }
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("EXPORT 23-SECTION PDF REPORT", color = palette.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    listOf(StatementType.FACT, StatementType.ASSESSMENT, StatementType.OPEN_QUESTION, StatementType.UNKNOWN).forEach { st ->
                        val items = d.claims.filter { it.statementType == st }
                        if (items.isNotEmpty()) {
                            Text(st.label, color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            items.forEach { c ->
                                Text("• ${c.text}", color = palette.secondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            "Ask Friday" -> {
                val d = activeDossier
                if (d == null) Text("Load an investigation first to ask evidence-grounded questions.", color = palette.secondary, fontSize = 12.sp)
                else {
                    OutlinedTextField(
                        value = question, onValueChange = { question = it },
                        label = { Text("Ask strictly from saved evidence...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.accent)
                            .clickable { answer = FridayPhantomSupervisor.askFriday(d, question) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("Query Dossier", color = palette.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (answer.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .premiumGlassCard(cornerRadius = 12.dp, activeGlow = false, accentColor = palette.cyan)
                                .padding(12.dp)
                        ) {
                            Text(answer, color = palette.primary, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}
