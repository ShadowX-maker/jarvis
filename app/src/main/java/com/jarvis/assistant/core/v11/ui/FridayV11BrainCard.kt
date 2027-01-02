package com.jarvis.assistant.core.v11.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.v11.AdaptiveResourceIntelligence
import com.jarvis.assistant.core.v11.CognitiveCore
import com.jarvis.assistant.core.v11.FridayOperatingMode
import com.jarvis.assistant.core.v11.PredictiveIntelligenceEngine
import com.jarvis.assistant.core.v11.SelfDiagnosticEngine
import com.jarvis.assistant.core.v12.ContinuousImprovementCoach
import com.jarvis.assistant.core.v12.PersonalDigitalTwin
import com.jarvis.assistant.core.v12.SituationalIntelligence
import com.jarvis.assistant.core.v14.AutonomousMissionTracker
import com.jarvis.assistant.core.v14.CognitiveModeController
import com.jarvis.assistant.core.v14.ThinkingMode
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Compact Obsidian HUD card for F.R.I.D.A.Y. v14.0 Cognitive Core.
 * Shows Thinking Mode & Operating Mode selectors, live Battery/Thermal/RAM snapshot,
 * Self-Diagnostics, Prediction, Situational posture, Digital Twin badge, active mission,
 * and top Improvement Coach tip. All inspection runs asynchronously on `Dispatchers.IO`.
 */
@Composable
fun FridayV11BrainCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val activeMode by CognitiveCore.operatingMode.collectAsState()
    val thinkingMode by CognitiveModeController.activeMode.collectAsState()
    val activeMission by AutonomousMissionTracker.activeMission.collectAsState()

    var resource by remember { mutableStateOf<AdaptiveResourceIntelligence.ResourceSnapshot?>(null) }
    var diag by remember { mutableStateOf<SelfDiagnosticEngine.DiagnosticReport?>(null) }
    var prediction by remember { mutableStateOf<PredictiveIntelligenceEngine.Prediction?>(null) }
    var situation by remember { mutableStateOf<SituationalIntelligence.SituationFrame?>(null) }
    var twin by remember { mutableStateOf<PersonalDigitalTwin.TwinProfile?>(null) }
    var coachTip by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        data class BrainSnapshot(
            val r: AdaptiveResourceIntelligence.ResourceSnapshot?,
            val d: SelfDiagnosticEngine.DiagnosticReport?,
            val p: PredictiveIntelligenceEngine.Prediction?,
            val s: SituationalIntelligence.SituationFrame?,
            val t: PersonalDigitalTwin.TwinProfile?,
            val tip: String?
        )
        val snap = withContext(Dispatchers.IO) {
            BrainSnapshot(
                r = runCatching { AdaptiveResourceIntelligence.inspect(context) }.getOrNull(),
                d = runCatching { SelfDiagnosticEngine.runDiagnostics(context) }.getOrNull(),
                p = runCatching { PredictiveIntelligenceEngine.getInstance(context).predictNext() }.getOrNull(),
                s = runCatching { SituationalIntelligence.capture(context) }.getOrNull(),
                t = runCatching { PersonalDigitalTwin.load(context) }.getOrNull(),
                tip = runCatching {
                    ContinuousImprovementCoach.buildReport(context).get("summary")?.asString
                }.getOrNull()
            )
        }
        resource = snap.r
        diag = snap.d
        prediction = snap.p
        situation = snap.s
        twin = snap.t
        coachTip = snap.tip
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .premiumGlassCard(cornerRadius = 16.dp, activeGlow = true, accentColor = palette.accent)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "v14.0 COGNITIVE CORE",
                color = palette.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            diag?.let { d ->
                Text(
                    text = if (d.overallHealthy) "NOMINAL" else "CHECK",
                    color = if (d.overallHealthy) palette.success else palette.warning,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // v14.0 Thinking Mode Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ThinkingMode.entries.forEach { tm ->
                val selected = thinkingMode == tm
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) palette.cyan.copy(alpha = 0.22f) else palette.surfaceVariant)
                        .border(1.dp, if (selected) palette.cyan else palette.divider, RoundedCornerShape(999.dp))
                        .clickable { CognitiveModeController.setMode(tm) }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = tm.label.uppercase(),
                        color = if (selected) palette.primary else palette.secondary,
                        fontSize = 9.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        activeMission?.let { m ->
            Text(
                text = "Mission: ${m.title} · ${m.status.name}",
                color = palette.cyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // Operating Mode Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FridayOperatingMode.entries.forEach { mode ->
                val selected = activeMode == mode
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) palette.accentContainer else palette.surfaceVariant)
                        .border(1.dp, if (selected) palette.accent else palette.divider, RoundedCornerShape(999.dp))
                        .clickable { CognitiveCore.setOperatingMode(mode) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = mode.name,
                        color = if (selected) palette.primary else palette.secondary,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        resource?.let { r ->
            Text(
                text = "Battery ${r.batteryPercent}% · ${r.temperatureCelsius}°C · RAM ${r.availableRamMb} MB free",
                color = palette.secondary,
                fontSize = 11.sp
            )
        }

        situation?.let { s ->
            Text(
                text = s.postureSummary,
                color = if (s.isConstrained) palette.warning else palette.secondary,
                fontSize = 10.sp
            )
        }

        twin?.let { t ->
            Text(
                text = "Twin: ${t.preferredLanguage} · Peak ${t.peakWorkStartHour}:00–${t.peakWorkEndHour}:00" +
                    if (t.privacyStrictMode) " · Strict Privacy" else "",
                color = palette.secondary,
                fontSize = 10.sp
            )
        }

        diag?.let { d ->
            Text(
                text = d.summary,
                color = if (d.overallHealthy) palette.success else palette.warning,
                fontSize = 11.sp
            )
        }

        prediction?.let { p ->
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = p.displaySuggestion,
                color = palette.cyan,
                fontSize = 11.sp
            )
        }

        coachTip?.takeIf { it.isNotBlank() }?.let { tip ->
            Text(
                text = "Coach: $tip",
                color = palette.secondary,
                fontSize = 10.sp
            )
        }
    }
}
