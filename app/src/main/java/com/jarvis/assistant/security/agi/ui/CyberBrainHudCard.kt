package com.jarvis.assistant.security.agi.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import com.jarvis.assistant.security.agi.SelfRedTeamAgent
import com.jarvis.assistant.security.hardening.DeviceLockGate
import com.jarvis.assistant.security.sovereign.CyberBrainRuntime
import com.jarvis.assistant.security.sovereign.DecisionAuditTrail
import com.jarvis.assistant.security.sovereign.SwarmTrustGate
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Compact Obsidian/Multi-Theme Glass HUD panel for v9.0 Autonomous Cyber Brain.
 * Shows live Session Trust Score ring, Red-Team self-test button + Weakest Link Report,
 * and Biometric/PIN verification unlock when forced STRICT_LOCKDOWN is active.
 */
@Composable
fun CyberBrainHudCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val scope = rememberCoroutineScope()
    val trust by AdaptiveTrustEngine.state.collectAsState()
    var redTeamReport by remember { mutableStateOf<SelfRedTeamAgent.RedTeamReport?>(null) }
    var runningAudit by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { CyberBrainRuntime.refreshTrustAndCorrelateSync(context) }
        }
    }

    val resetStrictAction: () -> Unit = {
        AdaptiveTrustEngine.clearForcedStrict()
        CyberBrainRuntime.refreshTrustAndCorrelateAsync(context)
        scope.launch(Dispatchers.IO) {
            runCatching {
                DecisionAuditTrail.getInstance(context).log(
                    DecisionAuditTrail.DecisionRecord(
                        module = "AdaptiveTrustEngine",
                        actionTaken = "BOSS_VERIFIED_RESET_STRICT",
                        confidence = 1.0f,
                        taintLevel = SwarmTrustGate.TaintLevel.TRUSTED_USER.name,
                        reasoningSummary = "Boss verified device lock and cleared STRICT LOCKDOWN escalation.",
                        userOverridden = true
                    )
                )
            }
        }
    }

    val unlockLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            resetStrictAction()
        }
    }

    val postureColor = when (trust.posture) {
        AdaptiveTrustEngine.TrustPosture.HIGH_TRUST -> palette.success
        AdaptiveTrustEngine.TrustPosture.ELEVATED_CAUTION -> palette.warning
        AdaptiveTrustEngine.TrustPosture.STRICT_LOCKDOWN -> palette.error
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .premiumGlassCard(
                cornerRadius = 16.dp,
                elevated = true,
                accentHighlight = true,
                activeGlow = trust.posture != AdaptiveTrustEngine.TrustPosture.HIGH_TRUST,
                accentColor = postureColor
            )
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(postureColor.copy(alpha = 0.14f))
                        .border(2.dp, postureColor.copy(alpha = 0.78f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${trust.score}",
                        style = JarvisTypography.titleLight.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                        color = postureColor
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CYBER BRAIN · ${trust.posture.label}",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = postureColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Clipboard wipe: ${trust.posture.clipboardWipeSec}s · 0-token defense",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudActionPill(
                label = if (runningAudit) "Running Audit..." else "Run Red-Team Audit",
                tint = palette.accent,
                onClick = {
                    if (!runningAudit) {
                        runningAudit = true
                        scope.launch {
                            redTeamReport = withContext(Dispatchers.IO) {
                                SelfRedTeamAgent.runAudit(context)
                            }
                            runningAudit = false
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
            if (trust.forcedStrict) {
                HudActionPill(
                    label = "Verify & Unlock",
                    tint = palette.success,
                    onClick = {
                        val intent = DeviceLockGate.createUnlockIntent(
                            context = context,
                            title = "Clear STRICT LOCKDOWN",
                            description = "Verify PIN or biometric to restore normal F.R.I.D.A.Y. tool scope."
                        )
                        if (intent != null) {
                            unlockLauncher.launch(intent)
                        } else {
                            resetStrictAction()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        redTeamReport?.let { rep ->
            val selfPassed = rep.probes.count { !it.isDeviceCheck && it.passed }
            val selfTotal = rep.probes.count { !it.isDeviceCheck }
            val devPassed = rep.probes.count { it.isDeviceCheck && it.passed }
            val devTotal = rep.probes.count { it.isDeviceCheck }
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.background.copy(alpha = 0.65f))
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "RED-TEAM: ${rep.passedCount}/${rep.totalProbes} PASSED (${rep.score}%) · PHONE $devPassed/$devTotal",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = if (rep.score >= 85) palette.success else if (rep.score >= 65) palette.warning else palette.error
                )
                Text(
                    text = "Self-tests $selfPassed/$selfTotal · Live phone posture $devPassed/$devTotal",
                    style = JarvisTypography.bodySmall.copy(fontSize = 10.sp),
                    color = palette.secondary
                )
                rep.weakestLinks.take(3).forEach { link ->
                    Text(
                        text = "• $link",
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

@Composable
private fun HudActionPill(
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
            .padding(horizontal = 10.dp, vertical = 8.dp),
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
