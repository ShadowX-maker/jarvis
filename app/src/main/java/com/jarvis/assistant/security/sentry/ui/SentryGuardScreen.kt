package com.jarvis.assistant.security.sentry.ui

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.biometrics.BiometricPrompt
import android.media.ExifInterface
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.jarvis.assistant.security.sentry.IntruderEventEntity
import com.jarvis.assistant.security.sentry.SentryGuardController
import com.jarvis.assistant.security.sentry.SentrySensitivity
import com.jarvis.assistant.security.sentry.SentryState
import com.jarvis.assistant.security.sentry.SilentIntruderCamera
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Obsidian HUD / Multi-Theme control screen for Natural-Language Intruder / Anti-Touch Sentry Guard.
 */
@Composable
fun SentryGuardScreen(onBack: () -> Unit) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val controller = remember { SentryGuardController.getInstance(context) }
    val snap by controller.snapshot.collectAsState()
    val events by controller.events.collectAsState()
    val cfg = snap.config

    var statusBanner by remember { mutableStateOf("") }
    var fullScreenEvent by remember { mutableStateOf<IntruderEventEntity?>(null) }
    var activeModalPath by remember { mutableStateOf<String?>(null) }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        statusBanner = if (granted) {
            "Camera permission granted. Silent front+back capture ready."
        } else {
            "Camera permission denied — siren/logs will work, photos won't capture."
        }
    }

    @Suppress("DEPRECATION")
    val deviceCredentialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            statusBanner = controller.disarm(by = "device_credential")
        } else {
            statusBanner = "Authentication cancelled — Sentry stays active."
        }
    }

    DisposableEffect(Unit) {
        controller.refreshEvents()
        controller.refreshVoiceCacheStatus()
        controller.startLiveMeterPreview()
        onDispose {
            controller.stopLiveMeterPreviewIfDisarmed()
        }
    }

    fun requestSecureDisarm() {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km == null || !km.isDeviceSecure) {
            statusBanner = controller.disarm(by = "manual_unlocked_device")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val prompt = BiometricPrompt.Builder(context)
                .setTitle("Disarm Sentry Guard")
                .setSubtitle("Verify Boss identity to stand down")
                .setNegativeButton("Cancel", context.mainExecutor) { _, _ ->
                    statusBanner = "Disarm cancelled — Sentry remains active."
                }
                .build()
            runCatching {
                prompt.authenticate(
                    CancellationSignal(),
                    context.mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            statusBanner = controller.disarm(by = "biometric")
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS) {
                                @Suppress("DEPRECATION")
                                val intent = km.createConfirmDeviceCredentialIntent("Disarm Sentry", "Verify to stand down")
                                if (intent != null) deviceCredentialLauncher.launch(intent)
                                else statusBanner = controller.disarm(by = "fallback")
                            } else {
                                statusBanner = errString?.toString() ?: "Biometric check failed."
                            }
                        }
                    }
                )
            }.onFailure {
                statusBanner = controller.disarm(by = "fallback_error")
            }
        } else {
            @Suppress("DEPRECATION")
            val intent = km.createConfirmDeviceCredentialIntent("Disarm Sentry", "Verify to stand down")
            if (intent != null) deviceCredentialLauncher.launch(intent)
            else statusBanner = controller.disarm(by = "manual_legacy")
        }
    }

    val ringColor = when (snap.state) {
        SentryState.DISARMED -> palette.secondary
        SentryState.ARMING_GRACE -> palette.warning
        SentryState.ARMED -> palette.success
        SentryState.TRIGGERED -> palette.accent
    }
    val ringText = when (snap.state) {
        SentryState.DISARMED -> "DISARMED"
        SentryState.ARMING_GRACE -> "ARMING ${snap.graceRemainingSec}s"
        SentryState.ARMED -> "ARMED"
        SentryState.TRIGGERED -> "ALERT TRIGGERED"
    }
    val pulseScale = if (snap.state == SentryState.ARMED || snap.state == SentryState.TRIGGERED) {
        val inf = rememberInfiniteTransition(label = "sentryPulse")
        inf.animateFloat(
            initialValue = 1f,
            targetValue = if (snap.state == SentryState.TRIGGERED) 1.08f else 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(if (snap.state == SentryState.TRIGGERED) 420 else 950, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseScale"
        ).value
    } else 1f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(JarvisIcons.Back, contentDescription = "Back", tint = palette.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Sentry Guard", color = palette.primary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Natural-Language Anti-Touch · Private Vault",
                    color = palette.secondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Big Pulsing Status Ring
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, ringColor.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                .padding(vertical = 22.dp, horizontal = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(144.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(ringColor.copy(alpha = 0.14f))
                    .border(3.dp, ringColor, CircleShape)
                    .clickable {
                        if (snap.state == SentryState.DISARMED) {
                            val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            if (!hasCam) {
                                cameraPermLauncher.launch(Manifest.permission.CAMERA)
                            }
                            statusBanner = controller.arm(speakAck = true)
                        } else {
                            requestSecureDisarm()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = ringText,
                        color = ringColor,
                        fontSize = 15.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (snap.state == SentryState.DISARMED) "Tap to Arm (${cfg.graceSeconds}s)" else "Tap to Disarm",
                        color = palette.secondary,
                        fontSize = 11.sp
                    )
                }
            }

            Text(
                text = "Voice cue: \"Main paani peene ja raha hoon, phone ka dhyaan rakhna\"",
                color = palette.secondary,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                        if (!hasCam) {
                            cameraPermLauncher.launch(Manifest.permission.CAMERA)
                        } else {
                            controller.triggerManualTest()
                            statusBanner = "Test alert triggered — check Intruder Log below."
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Test Capture", color = palette.primary, fontSize = 12.sp)
                }
                Button(
                    onClick = {
                        if (snap.state == SentryState.DISARMED) {
                            statusBanner = controller.arm(speakAck = true)
                        } else {
                            requestSecureDisarm()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (snap.state == SentryState.DISARMED) palette.success else palette.accent
                    )
                ) {
                    Text(
                        if (snap.state == SentryState.DISARMED) "Arm Guard" else "Disarm",
                        color = Color.White,
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (statusBanner.isNotBlank() || !snap.returnSummary.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = statusBanner.ifBlank { snap.returnSummary.orEmpty() },
                color = palette.warning,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            )
        }

        Spacer(Modifier.height(12.dp))

        // Sensitivity Slider + Live Accelerometer Delta Meter
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Motion Sensitivity", color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${cfg.sensitivity.label} (≥ ${cfg.sensitivity.deltaThresholdMs2} m/s²)",
                    color = palette.cyan,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = cfg.sensitivity.sliderPos,
                onValueChange = { pos ->
                    val sens = SentrySensitivity.fromSlider(pos)
                    controller.updateConfig { it.copy(sensitivity = sens) }
                },
                steps = 1,
                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
            )
            val normDelta = (snap.liveAccelDelta / 5.0f).coerceIn(0f, 1f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Live Vibration Meter", color = palette.secondary, fontSize = 11.sp)
                Text(
                    String.format(Locale.US, "%.2f m/s²", snap.liveAccelDelta),
                    color = if (snap.liveAccelDelta >= cfg.sensitivity.deltaThresholdMs2) palette.accent else palette.success,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            LinearProgressIndicator(
                progress = { normDelta },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                color = if (snap.liveAccelDelta >= cfg.sensitivity.deltaThresholdMs2) palette.accent else palette.success,
                trackColor = palette.background
            )
        }

        Spacer(Modifier.height(12.dp))

        // Friday Own Voice Cache Card (Replaces robotic Android TTS)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Friday Alert Voice", color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        snap.voiceCacheStatus.ifBlank { "Tap Sync to cache Friday's own voice offline" },
                        color = if (snap.voiceCacheStatus.contains("ready", ignoreCase = true)) palette.success else palette.warning,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                OutlinedButton(
                    onClick = {
                        controller.syncFridayVoice(forceRefresh = true) { msg ->
                            statusBanner = msg
                        }
                    }
                ) {
                    Text("Sync Voice", color = palette.primary, fontSize = 11.sp)
                }
            }
            Text(
                "Caches warning, arm & welcome-back clips offline using your selected Friday voice (0 tokens per alert, plays before siren).",
                color = palette.secondary,
                fontSize = 11.sp
            )
        }

        Spacer(Modifier.height(12.dp))

        // Trigger & Response Toggles
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Triggers & Response", color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            SentryToggleRow("Motion / Pickup", "Triggers if phone moves for 250ms", cfg.motionEnabled) { v ->
                controller.updateConfig { it.copy(motionEnabled = v) }
            }
            SentryToggleRow("Charger Unplug", "Triggers if power cable is pulled while charging", cfg.unplugEnabled) { v ->
                controller.updateConfig { it.copy(unplugEnabled = v) }
            }
            SentryToggleRow("Screen Touch / Wake", "Detects wake, unlock, or screen touch", cfg.touchEnabled) { v ->
                controller.updateConfig { it.copy(touchEnabled = v) }
            }
            SentryToggleRow("Capture Back Camera Too", "Saves BOTH Front selfie + Back camera shots", cfg.captureBackCamera) { v ->
                controller.updateConfig { it.copy(captureBackCamera = v) }
            }
            SentryToggleRow("Silent Capture Only", "Photo + log only (no siren or voice warning)", cfg.silentCaptureOnly) { v ->
                controller.updateConfig { it.copy(silentCaptureOnly = v) }
            }
            SentryToggleRow("Voice Warning Message", "Plays Friday warning cleanly before siren", cfg.voiceWarningEnabled) { v ->
                controller.updateConfig { it.copy(voiceWarningEnabled = v) }
            }
            SentryToggleRow("Double-Shot Front Fallback", "If back camera is off, snaps 2 front frames (0s & 1.5s)", cfg.doubleShotEnabled) { v ->
                controller.updateConfig { it.copy(doubleShotEnabled = v) }
            }
            SentryToggleRow("Volume Down ×3 Disarm", "Emergency silent disarm within 1 second", cfg.volumeDownEmergencyDisarm) { v ->
                controller.updateConfig { it.copy(volumeDownEmergencyDisarm = v) }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Intruder Photo Log Gallery
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Intruder Log (${events.size})",
                color = palette.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (events.isNotEmpty()) {
                Text(
                    "Clear All",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { controller.clearAllEvents() }
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        if (events.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                    .padding(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "No intruder events recorded yet. Photos stay private inside app vault.",
                    color = palette.secondary,
                    fontSize = 12.sp
                )
            }
        } else {
            events.forEach { ev ->
                IntruderEventCard(
                    event = ev,
                    onView = { path ->
                        fullScreenEvent = ev
                        activeModalPath = path
                    },
                    onShare = { path -> shareIntruderPhoto(context, path) },
                    onDelete = { controller.deleteEvent(ev.id) }
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    fullScreenEvent?.let { ev ->
        val shots = listOfNotNull(ev.photoPath, ev.secondaryPhotoPath)
        val shownPath = activeModalPath?.takeIf { it in shots } ?: shots.firstOrNull()
        val bmp = remember(shownPath) { shownPath?.let { decodeSampledBitmap(it, 1280) } }
        Dialog(onDismissRequest = { fullScreenEvent = null; activeModalPath = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (shots.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        shots.forEach { shotPath ->
                            val selected = shotPath == shownPath
                            val lens = SilentIntruderCamera.lensLabelFromPath(shotPath)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) palette.accent else palette.background)
                                    .border(1.dp, if (selected) palette.accent else palette.divider, RoundedCornerShape(10.dp))
                                    .clickable { activeModalPath = shotPath }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    lens,
                                    color = if (selected) Color.White else palette.primary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Intruder capture",
                        modifier = Modifier.fillMaxWidth().height(340.dp).clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text("Image file missing.", color = palette.secondary, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { shownPath?.let { shareIntruderPhoto(context, it) } },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Share", color = palette.primary)
                    }
                    Button(
                        onClick = { fullScreenEvent = null; activeModalPath = null },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                    ) {
                        Text("Close", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun SentryToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.secondary, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = palette.accent)
        )
    }
}

@Composable
private fun IntruderEventCard(
    event: IntruderEventEntity,
    onView: (String) -> Unit,
    onShare: (String) -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val fmt = remember { SimpleDateFormat("dd MMM · hh:mm:ss a", Locale.US) }
    val thumb = remember(event.photoPath) {
        event.photoPath?.let { decodeSampledBitmap(it, 240) }
    }
    val badgeColor = when (event.reason) {
        "UNPLUGGED" -> palette.accent
        "TOUCH" -> palette.warning
        "MOTION" -> palette.cyan
        else -> palette.success
    }
    val lens1 = event.photoPath?.let { SilentIntruderCamera.lensLabelFromPath(it) }
    val lens2 = event.secondaryPhotoPath?.let { SilentIntruderCamera.lensLabelFromPath(it) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.background)
                .clickable(enabled = event.photoPath != null) {
                    event.photoPath?.let(onView)
                },
            contentAlignment = Alignment.Center
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = "Intruder thumbnail",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text("NO\nCAM", color = palette.secondary, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    event.reason,
                    color = badgeColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                val lensTag = listOfNotNull(lens1, lens2).joinToString("+")
                if (lensTag.isNotBlank()) {
                    Text(
                        lensTag,
                        color = palette.primary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.background)
                            .border(1.dp, palette.divider, RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Text(fmt.format(Date(event.timestamp)), color = palette.primary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                event.photoPath?.let { path ->
                    Text("View", color = palette.cyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onView(path) })
                    Text("Share", color = palette.success, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onShare(path) })
                }
                Text("Delete", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onDelete() })
            }
        }
    }
}

private fun decodeSampledBitmap(path: String, reqSize: Int): Bitmap? = runCatching {
    val file = File(path)
    if (!file.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > reqSize * 2) sample *= 2
    val raw = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null

    // Respect EXIF orientation so FRONT/BACK captures always render upright
    val exifOrientation = runCatching {
        ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val degrees = when (exifOrientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    if (degrees == 0f) return raw
    val matrix = Matrix().apply { postRotate(degrees) }
    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    if (rotated !== raw) raw.recycle()
    rotated
}.getOrNull()

private fun shareIntruderPhoto(context: Context, path: String) {
    runCatching {
        val file = File(path)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Intruder Photo").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
