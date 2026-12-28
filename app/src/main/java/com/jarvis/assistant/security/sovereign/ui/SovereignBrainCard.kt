package com.jarvis.assistant.security.sovereign.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.security.agi.AdaptiveTrustEngine
import com.jarvis.assistant.security.sovereign.AutonomousHunterAgent
import com.jarvis.assistant.security.sovereign.DecisionAuditTrail
import com.jarvis.assistant.security.sovereign.DynamicScopeLimiter
import com.jarvis.assistant.security.sovereign.PredictiveDefenseEngine
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Compact Obsidian/Multi-Theme Glass HUD panel for v9.5 Sovereign Agentic Brain.
 * Shows top Predicted Risk, live Scope Limiter posture (FULL/CAUTION/LOCKED),
 * Threat Hunt status, and expandable Decision Audit Trail loaded off the UI thread.
 */
@Composable
fun SovereignBrainCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val scope = rememberCoroutineScope()
    val trust by AdaptiveTrustEngine.state.collectAsState()

    val scopeMode = when (trust.posture) {
        AdaptiveTrustEngine.TrustPosture.HIGH_TRUST -> DynamicScopeLimiter.ScopeMode.FULL
        AdaptiveTrustEngine.TrustPosture.ELEVATED_CAUTION -> DynamicScopeLimiter.ScopeMode.CAUTION
        AdaptiveTrustEngine.TrustPosture.STRICT_LOCKDOWN -> DynamicScopeLimiter.ScopeMode.LOCKED
    }
    val scopeColor = when (scopeMode) {
        DynamicScopeLimiter.ScopeMode.FULL -> palette.success
        DynamicScopeLimiter.ScopeMode.CAUTION -> palette.warning
        DynamicScopeLimiter.ScopeMode.LOCKED -> palette.error
    }

    var topRisk by remember { mutableStateOf<PredictiveDefenseEngine.PredictedRisk?>(null) }
    var scanningExposure by remember { mutableStateOf(true) }
    var huntFindings by remember { mutableStateOf<List<AutonomousHunterAgent.HuntFinding>>(emptyList()) }
    var huntFlagged by remember { mutableStateOf<Int?>(null) }
    var runningHunt by remember { mutableStateOf(false) }
    var showDecisions by remember { mutableStateOf(false) }
    var decisions by remember { mutableStateOf<List<DecisionAuditTrail.DecisionRecord>>(emptyList()) }

    LaunchedEffect(Unit) {
        topRisk = withContext(Dispatchers.IO) {
            runCatching { PredictiveDefenseEngine.evaluateDevice(context).firstOrNull() }.getOrNull()
        }
        scanningExposure = false
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .premiumGlassCard(
                cornerRadius = 16.dp,
                elevated = true,
                accentHighlight = true,
                activeGlow = scopeMode != DynamicScopeLimiter.ScopeMode.FULL,
                accentColor = scopeColor
            )
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SOVEREIGN BRAIN · v9.7",
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = palette.accent
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(scopeColor.copy(alpha = 0.14f))
                    .border(1.dp, scopeColor.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "SCOPE: ${scopeMode.label}",
                    style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    color = scopeColor
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = when {
                scanningExposure -> "Analyzing OS patch & app risk posture..."
                topRisk != null -> "Top forecast (${topRisk!!.probabilityPct}%): ${topRisk!!.title}"
                else -> "Exposure profile clean."
            },
            style = JarvisTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = palette.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SovereignPill(
                label = when {
                    runningHunt -> "Hunting..."
                    huntFlagged == null -> "Run Threat Hunt"
                    huntFlagged == 0 -> "Hunt: Clean"
                    else -> "Hunt: $huntFlagged Flag"
                },
                tint = palette.cyan,
                onClick = {
                    if (!runningHunt) {
                        runningHunt = true
                        scope.launch {
                            val findings = withContext(Dispatchers.IO) {
                                AutonomousHunterAgent.runHunt(context)
                            }
                            huntFindings = findings
                            huntFlagged = findings.count { it.status != AutonomousHunterAgent.HuntStatus.DISMISSED }
                            runningHunt = false
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
            SovereignPill(
                label = if (showDecisions) "Hide Audit" else "Decision Log",
                tint = palette.accent,
                onClick = {
                    val next = !showDecisions
                    showDecisions = next
                    if (next) {
                        scope.launch {
                            decisions = withContext(Dispatchers.IO) {
                                DecisionAuditTrail.getInstance(context).getRecent(6)
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }

        AnimatedVisibility(visible = huntFindings.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.background.copy(alpha = 0.65f))
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                huntFindings.forEach { f ->
                    val statusColor = when (f.status) {
                        AutonomousHunterAgent.HuntStatus.DISMISSED -> palette.success
                        AutonomousHunterAgent.HuntStatus.SUSPICIOUS -> palette.warning
                        AutonomousHunterAgent.HuntStatus.CONFIRMED -> palette.error
                    }
                    Text(
                        text = "[${f.hypothesisId} · ${f.status.name}] ${f.evidenceSummary}",
                        style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                        color = statusColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        AnimatedVisibility(visible = showDecisions) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.background.copy(alpha = 0.65f))
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (decisions.isEmpty()) {
                    Text(
                        "No autonomous blocks recorded yet.",
                        style = JarvisTypography.bodySmall,
                        color = palette.textMuted
                    )
                } else {
                    decisions.forEach { d ->
                        Text(
                            text = "[${d.module}] ${d.actionTaken} — ${d.reasoningSummary}",
                            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                            color = palette.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SovereignPill(
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.50f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
