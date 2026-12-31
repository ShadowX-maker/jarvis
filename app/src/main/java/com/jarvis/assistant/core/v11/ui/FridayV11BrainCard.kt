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
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Compact Obsidian HUD card for F.R.I.D.A.Y. v11.0 Adaptive Autonomous AI Brain.
 * Shows Operating Mode selector, live Battery/Thermal/RAM snapshot, Self-Diagnostics, and Prediction.
 * All inspection runs asynchronously on `Dispatchers.IO` (zero UI lag!).
 */
@Composable
fun FridayV11BrainCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val activeMode by CognitiveCore.operatingMode.collectAsState()

    var resource by remember { mutableStateOf<AdaptiveResourceIntelligence.ResourceSnapshot?>(null) }
    var diag by remember { mutableStateOf<SelfDiagnosticEngine.DiagnosticReport?>(null) }
    var prediction by remember { mutableStateOf<PredictiveIntelligenceEngine.Prediction?>(null) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            Triple(
                runCatching { AdaptiveResourceIntelligence.inspect(context) }.getOrNull(),
                runCatching { SelfDiagnosticEngine.runDiagnostics(context) }.getOrNull(),
                runCatching { PredictiveIntelligenceEngine.getInstance(context).predictNext() }.getOrNull()
            )
        }
        resource = loaded.first
        diag = loaded.second
        prediction = loaded.third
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
                text = "v11.0 ADAPTIVE BRAIN",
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
    }
}
