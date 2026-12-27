package com.jarvis.assistant.security.voiceid.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.security.voiceid.data.VoicePermission
import com.jarvis.assistant.security.voiceid.data.VoiceProfile
import com.jarvis.assistant.security.voiceid.data.VoiceProfileStore
import com.jarvis.assistant.security.voiceid.data.VoiceRole
import com.jarvis.assistant.security.voiceid.data.VoiceVerificationResult
import com.jarvis.assistant.security.voiceid.ml.SpeakerEmbeddingEngine
import com.jarvis.assistant.security.voiceid.ml.VoiceIdVerifier
import com.jarvis.assistant.security.voiceid.ml.VoiceModelManager
import com.jarvis.assistant.ui.responsive.LocalFridayDimens
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.LocalFridayColors
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private val ENROLLMENT_PROMPTS = listOf(
    "\"Hey Friday, kaise ho?\"",
    "\"Friday, abhi time kya hua hai?\"",
    "\"Play some music on Spotify\"",
    "\"Friday, mera phone lock kar do\""
)

/**
 * Obsidian / Multi-Theme HUD screen for offline On-Device Speaker Verification (Voice ID):
 * model download/delete, strictness slider, 4-sample voice enrollment, role permissions,
 * and live 2-second "Test My Voice" verification.
 */
@Composable
fun VoiceProfilesScreen(onBack: () -> Unit) {
    val colors = LocalFridayColors.current
    val dimens = LocalFridayDimens.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val store = remember { VoiceProfileStore.getInstance(context) }
    val modelMgr = remember { VoiceModelManager(context) }

    val profiles by store.profilesFlow.collectAsState()
    val voiceIdEnabled by store.enabledFlow.collectAsState()
    val silentIgnore by store.silentIgnoreFlow.collectAsState()
    val storedThreshold by store.strictnessFlow.collectAsState()
    val modelState by modelMgr.state.collectAsState()

    var threshold by remember(storedThreshold) { mutableFloatStateOf(storedThreshold) }
    var enrollingTarget by remember { mutableStateOf<Pair<String, VoiceRole>?>(null) }
    var enrollExistingId by remember { mutableStateOf<String?>(null) }
    var showAddMember by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = dimens.horizontalPadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(1.dp, colors.cardBorder, CircleShape)
                    .clickable(onClick = onBack)
            ) {
                Icon(JarvisIcons.Back, contentDescription = "Back", tint = colors.textPrimary)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Voice ID & Profiles", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("100% Offline · Role-Based Voice Gate", color = colors.textSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        // Security Warning Banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.warning.copy(alpha = 0.12f))
                .border(1.dp, colors.warning.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            Text(
                "⚠ Voice ID high-quality recordings se fool ho sakti hai. Pattern/PIN Unlock ke saath Trusted Home Wi-Fi check ON rakhein.",
                color = colors.warning,
                fontSize = 11.sp
            )
        }

        // Master Toggles
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Enable Voice ID Gate", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Reject unknown voices before Local/API calls (0 tokens)", color = colors.textSecondary, fontSize = 11.sp)
                }
                Switch(
                    checked = voiceIdEnabled,
                    onCheckedChange = { store.setVoiceIdEnabled(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.primary)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ignore Unknown Voices Silently", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("OFF = polite TTS reply on unknown voice", color = colors.textSecondary, fontSize = 11.sp)
                }
                Switch(
                    checked = silentIgnore,
                    onCheckedChange = { store.setSilentIgnoreEnabled(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = colors.success)
                )
            }
        }

        // Model Status Card (On-demand download, zero APK bloat)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("OFFLINE SPEAKER MODEL", color = colors.orbGlow, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            when (val s = modelState) {
                is VoiceModelManager.DownloadState.NotDownloaded -> {
                    Text("Not Downloaded (native 32-dim acoustic Voice ID active immediately)", color = colors.textSecondary, fontSize = 11.sp)
                    Button(
                        onClick = { scope.launch { modelMgr.downloadModel() } },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Download Offline INT8 Model", color = Color.White, fontSize = 12.sp) }
                }
                is VoiceModelManager.DownloadState.Downloading -> {
                    Text(
                        String.format(Locale.US, "Downloading %d%% (%.1f / %.1f MB)", s.progressPct, s.downloadedMb, s.totalMb),
                        color = colors.textPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace
                    )
                    LinearProgressIndicator(
                        progress = { s.progressPct / 100f },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                        color = colors.primary
                    )
                }
                is VoiceModelManager.DownloadState.Ready -> {
                    Text("Downloaded (${modelMgr.formatSizeMb(s.sizeBytes)}) · SHA ${s.sha256Short}", color = colors.success, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    OutlinedButton(
                        onClick = { modelMgr.deleteOfflineModel() },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Delete Offline Model", color = colors.primary, fontSize = 12.sp) }
                }
                is VoiceModelManager.DownloadState.Error -> {
                    Text(s.message, color = colors.error, fontSize = 11.sp)
                    Button(
                        onClick = { scope.launch { modelMgr.downloadModel() } },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Retry Download", color = Color.White, fontSize = 12.sp) }
                }
            }
        }

        // Strictness Slider
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Match Strictness", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(String.format(Locale.US, "%.2f", threshold), color = colors.primary, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = threshold,
                onValueChange = {
                    threshold = it
                    store.setGlobalThreshold(it)
                },
                valueRange = 0.60f..0.85f,
                colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Relaxed (0.62)", color = colors.textSecondary, fontSize = 10.sp)
                Text("Balanced (0.72)", color = colors.textSecondary, fontSize = 10.sp)
                Text("Strict (0.82)", color = colors.textSecondary, fontSize = 10.sp)
            }
        }

        // Live Quick Test
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !testing,
                onClick = {
                    scope.launch {
                        testing = true
                        testStatus = "Listening for 2 seconds..."
                        val rec = SpeakerEmbeddingEngine.recordSamplePcm(context, 2_000L)
                        val pcm = rec.getOrNull()
                        if (pcm == null) {
                            testStatus = rec.exceptionOrNull()?.message ?: "Mic error."
                        } else {
                            val quality = SpeakerEmbeddingEngine.checkQuality(pcm)
                            if (!quality.ok) {
                                testStatus = quality.message
                            } else {
                                val vec = SpeakerEmbeddingEngine.extractEmbedding(pcm)
                                val res = VoiceIdVerifier.verify(vec, profiles, voiceIdEnabled = true, globalThreshold = threshold)
                                testStatus = when (res) {
                                    is VoiceVerificationResult.Matched -> "${res.profile.displayName} · ${(res.score * 100).toInt()}% MATCH"
                                    is VoiceVerificationResult.Rejected -> "Rejected · ${(res.bestScore * 100).toInt()}% (closest: ${res.closestName.ifBlank { "none" }})"
                                    VoiceVerificationResult.Bypassed -> "No profiles enrolled yet."
                                }
                            }
                        }
                        testing = false
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                modifier = Modifier.weight(1f)
            ) { Text(if (testing) "Listening..." else "Test My Voice", color = Color.White, fontSize = 12.sp) }

            OutlinedButton(
                onClick = { showAddMember = true },
                modifier = Modifier.weight(1f)
            ) { Text("+ Add Member", color = colors.textPrimary, fontSize = 12.sp) }
        }

        if (testStatus.isNotBlank()) {
            Text(
                testStatus,
                color = if (testStatus.contains("MATCH")) colors.success else colors.warning,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.cardBorder, RoundedCornerShape(10.dp))
                    .padding(10.dp)
            )
        }

        // Quick default enroll buttons if Boss/Mummy/Papa missing
        if (profiles.isEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { enrollExistingId = null; enrollingTarget = "Boss" to VoiceRole.OWNER }, modifier = Modifier.weight(1f)) {
                    Text("Enroll Boss", color = colors.primary, fontSize = 11.sp)
                }
                OutlinedButton(onClick = { enrollExistingId = null; enrollingTarget = "Mummy" to VoiceRole.FAMILY }, modifier = Modifier.weight(1f)) {
                    Text("Enroll Mummy", color = colors.success, fontSize = 11.sp)
                }
                OutlinedButton(onClick = { enrollExistingId = null; enrollingTarget = "Papa" to VoiceRole.FAMILY }, modifier = Modifier.weight(1f)) {
                    Text("Enroll Papa", color = colors.success, fontSize = 11.sp)
                }
            }
        }

        // Enrolled Profile Cards
        profiles.forEach { profile ->
            VoiceProfileCard(
                profile = profile,
                onToggleEnabled = { store.toggleProfileEnabled(profile.id, it) },
                onTogglePerm = { perm, on -> store.togglePermission(profile.id, perm, on) },
                onReEnroll = {
                    enrollExistingId = profile.id
                    enrollingTarget = profile.displayName to profile.role
                },
                onDelete = { store.deleteProfile(profile.id) }
            )
        }
        Spacer(Modifier.height(20.dp))
    }

    if (showAddMember) {
        var memberName by remember { mutableStateOf("") }
        var memberRole by remember { mutableStateOf(VoiceRole.FAMILY) }
        Dialog(onDismissRequest = { showAddMember = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.cardBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Add Voice Profile", color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = memberName, onValueChange = { memberName = it }, label = { Text("Name (e.g., Mummy, Papa)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VoiceRole.entries.forEach { r ->
                        val on = memberRole == r
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (on) colors.primary else colors.background)
                                .clickable { memberRole = r }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(r.label, color = if (on) Color.White else colors.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Button(
                    onClick = {
                        if (memberName.isNotBlank()) {
                            enrollExistingId = null
                            enrollingTarget = memberName.trim() to memberRole
                            showAddMember = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Start 4-Sample Enrollment", color = Color.White) }
            }
        }
    }

    enrollingTarget?.let { (name, role) ->
        EnrollmentWizardDialog(
            name = name,
            role = role,
            onDismiss = { enrollingTarget = null },
            onComplete = { centroid ->
                val id = enrollExistingId ?: UUID.randomUUID().toString().take(8)
                store.upsertProfile(
                    VoiceProfile(
                        id = id,
                        displayName = name,
                        role = role,
                        embeddingVectors = listOf(centroid),
                        allowedPermissions = VoicePermission.defaultForRole(role),
                        similarityThreshold = threshold
                    )
                )
                enrollingTarget = null
            }
        )
    }
}

@Composable
private fun VoiceProfileCard(
    profile: VoiceProfile,
    onToggleEnabled: (Boolean) -> Unit,
    onTogglePerm: (VoicePermission, Boolean) -> Unit,
    onReEnroll: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalFridayColors.current
    var expanded by remember { mutableStateOf(false) }
    val roleColor = if (profile.role == VoiceRole.OWNER) colors.primary else colors.success

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(1.dp, colors.cardBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(profile.displayName, color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(roleColor.copy(alpha = 0.16f)).padding(horizontal = 6.dp, vertical = 2.dp)
                    ) { Text(profile.role.label, color = roleColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace) }
                }
                Text("${profile.allowedPermissions.size}/${VoicePermission.entries.size} perms · threshold ${String.format(Locale.US, "%.2f", profile.similarityThreshold)}", color = colors.textSecondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
            Switch(checked = profile.isEnabled, onCheckedChange = onToggleEnabled, colors = SwitchDefaults.colors(checkedTrackColor = roleColor))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (expanded) "Hide Perms" else "Permissions", color = colors.orbGlow, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { expanded = !expanded })
            Text("Re-enroll", color = colors.textSecondary, fontSize = 11.sp, modifier = Modifier.clickable(onClick = onReEnroll))
            Text("Delete", color = colors.primary, fontSize = 11.sp, modifier = Modifier.clickable(onClick = onDelete))
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                VoicePermission.entries.forEach { perm ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = perm in profile.allowedPermissions,
                            onCheckedChange = { onTogglePerm(perm, it) },
                            colors = CheckboxDefaults.colors(checkedColor = roleColor)
                        )
                        Text(perm.label, color = colors.textPrimary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun EnrollmentWizardDialog(
    name: String,
    role: VoiceRole,
    onDismiss: () -> Unit,
    onComplete: (FloatArray) -> Unit
) {
    val colors = LocalFridayColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val samples = remember { mutableStateListOf<FloatArray>() }
    var recording by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("Tap Record & speak clearly (2.5 sec).") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surface)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Enroll $name (${role.label})", color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            val idx = samples.size.coerceAtMost(ENROLLMENT_PROMPTS.lastIndex)
            Text("Sample ${samples.size + 1} / 4", color = colors.orbGlow, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            Text(ENROLLMENT_PROMPTS[idx], color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            LinearProgressIndicator(progress = { samples.size / 4f }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)), color = colors.success)
            Text(feedback, color = colors.textSecondary, fontSize = 11.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel", color = colors.textPrimary) }
                Button(
                    enabled = !recording,
                    onClick = {
                        scope.launch {
                            recording = true
                            feedback = "Recording (2.5s)..."
                            val res = SpeakerEmbeddingEngine.recordSamplePcm(context, 2_500L)
                            val pcm = res.getOrNull()
                            if (pcm == null) {
                                feedback = res.exceptionOrNull()?.message ?: "Mic failed."
                            } else {
                                val q = SpeakerEmbeddingEngine.checkQuality(pcm)
                                if (!q.ok) {
                                    feedback = q.message
                                } else {
                                    val emb = SpeakerEmbeddingEngine.extractEmbedding(pcm)
                                    samples.add(emb)
                                    if (samples.size >= 4) {
                                        onComplete(SpeakerEmbeddingEngine.computeCentroid(samples.toList()))
                                    } else {
                                        feedback = "Great! Next sample ready."
                                    }
                                }
                            }
                            recording = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                    modifier = Modifier.weight(1f)
                ) { Text(if (recording) "Listening..." else "Record", color = Color.White) }
            }
        }
    }
}
