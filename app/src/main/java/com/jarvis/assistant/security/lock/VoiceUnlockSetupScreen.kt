package com.jarvis.assistant.security.lock

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * Obsidian HUD calibration screen for Voice Lock & Pattern/PIN Unlock.
 * Stores credentials strictly inside EncryptedSharedPreferences via LockCalibrationPrefs.
 */
@Composable
fun VoiceUnlockSetupScreen(onBack: () -> Unit) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { LockCalibrationPrefs(context) }

    var enabled by remember { mutableStateOf(prefs.isEnabled) }
    var trustedWifiOnly by remember { mutableStateOf(prefs.trustedWifiOnly) }
    var method by remember { mutableStateOf(prefs.method) }
    var verticalOffset by remember { mutableFloatStateOf(prefs.verticalOffsetFraction) }
    var gridSize by remember { mutableFloatStateOf(prefs.gridSizeFraction) }
    var speedMs by remember { mutableLongStateOf(prefs.strokeSpeedMsPerSegment) }
    var pinInput by remember { mutableStateOf("") }
    val patternNodes = remember { mutableStateListOf<Int>() }
    var hasSaved by remember { mutableStateOf(prefs.hasCredential()) }
    var statusText by remember { mutableStateOf("") }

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
                Text(
                    "Voice Lock & Unlock",
                    color = palette.primary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "AES-256 Encrypted · Gesture Calibration",
                    color = palette.secondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Master Enable & Wi-Fi Gate Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Enable Voice Unlock", color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Opt-in only · triggered on \"Friday, unlock phone\"", color = palette.secondary, fontSize = 11.sp)
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        prefs.isEnabled = it
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = palette.accent)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Trusted Home Wi-Fi Only", color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Block unlock outside saved Trusted Wi-Fi SSIDs", color = palette.secondary, fontSize = 11.sp)
                }
                Switch(
                    checked = trustedWifiOnly,
                    onCheckedChange = {
                        trustedWifiOnly = it
                        prefs.trustedWifiOnly = it
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = palette.success)
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Method Selector + Pattern/PIN Input Pad
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LockCalibrationPrefs.UnlockMethod.entries.forEach { m ->
                    val active = method == m
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) palette.accent else palette.surfaceElevated)
                            .border(1.dp, if (active) palette.accent else palette.divider, RoundedCornerShape(12.dp))
                            .clickable {
                                method = m
                                prefs.method = m
                                hasSaved = prefs.hasCredential()
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (m == LockCalibrationPrefs.UnlockMethod.PATTERN) "Pattern (3x3)" else "PIN (4-8 Digits)",
                            color = if (active) Color.White else palette.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (method == LockCalibrationPrefs.UnlockMethod.PATTERN) {
                Text(
                    if (patternNodes.isEmpty()) "Draw your lock pattern below (min 4 dots)"
                    else "Pattern captured: ${patternNodes.size} dots",
                    color = palette.secondary,
                    fontSize = 12.sp
                )
                PatternInputPad(
                    selected = patternNodes,
                    accent = palette.accent,
                    muted = palette.secondary,
                    onUpdate = { idx ->
                        if (!patternNodes.contains(idx)) patternNodes.add(idx)
                    },
                    onStartNew = { patternNodes.clear() }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { patternNodes.clear() },
                        modifier = Modifier.weight(1f)
                    ) { Text("Clear", color = palette.primary) }
                    Button(
                        onClick = {
                            if (prefs.savePattern(patternNodes.toList())) {
                                hasSaved = true
                                statusText = "Pattern encrypted & saved (${patternNodes.size} dots)."
                                patternNodes.clear()
                            } else {
                                statusText = "Connect at least 4 dots first."
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                    ) { Text("Save Pattern", color = Color.White) }
                }
            } else {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pinInput = it },
                    label = { Text("Device PIN (4–8 digits)", color = palette.secondary) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (prefs.savePin(pinInput)) {
                            hasSaved = true
                            pinInput = ""
                            statusText = "PIN encrypted & saved."
                        } else {
                            statusText = "Enter 4 to 8 digits."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) { Text("Save PIN", color = Color.White) }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (hasSaved) "Credential: Encrypted in Vault" else "Credential: Not set",
                    color = if (hasSaved) palette.success else palette.warning,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                if (hasSaved) {
                    Text(
                        "Wipe",
                        color = palette.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            prefs.clearCredentials()
                            hasSaved = false
                            enabled = false
                            statusText = "Saved lock credential wiped."
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Calibration Sliders
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Gesture Calibration", color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)

            CalibrationSlider(
                label = "Vertical Position",
                valueLabel = "${(verticalOffset * 100).toInt()}%",
                value = verticalOffset,
                range = 0.35f..0.82f,
                accent = palette.accent
            ) {
                verticalOffset = it
                prefs.verticalOffsetFraction = it
            }

            CalibrationSlider(
                label = "Grid Size",
                valueLabel = "${(gridSize * 100).toInt()}%",
                value = gridSize,
                range = 0.45f..0.88f,
                accent = palette.accent
            ) {
                gridSize = it
                prefs.gridSizeFraction = it
            }

            CalibrationSlider(
                label = "Drawing Speed",
                valueLabel = "${speedMs}ms / seg",
                value = speedMs.toFloat(),
                range = 100f..350f,
                accent = palette.accent
            ) {
                speedMs = it.toLong()
                prefs.strokeSpeedMsPerSegment = speedMs
            }

            // Live Mini Preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        scope.launch {
                            statusText = "Locking screen in 1s..."
                            delay(1000L)
                            val lock = LockController.lockScreen()
                            if (!lock.ok) {
                                statusText = lock.message
                                return@launch
                            }
                            delay(1800L)
                            val unlock = PatternUnlockEngine.unlock(context, bypassEnabledCheck = true)
                            statusText = unlock.message
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) {
                    Text("Test Lock & Unlock", color = Color.White, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Accessibility", color = palette.primary, fontSize = 12.sp)
                }
            }
        }

        if (statusText.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                statusText,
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

        // Xiaomi / MIUI / HyperOS Setup Hints
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "Xiaomi / MIUI / HyperOS Checklist",
                color = palette.warning,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text("• App Info → Allow restricted settings (for Accessibility)", color = palette.secondary, fontSize = 11.sp)
            Text("• Enable Autostart so background listener survives reboot", color = palette.secondary, fontSize = 11.sp)
            Text("• Battery saver → No restrictions", color = palette.secondary, fontSize = 11.sp)
            Text("• Other permissions → Show on Lock screen + Background pop-ups", color = palette.secondary, fontSize = 11.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CalibrationSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = LocalJarvisPalette.current.secondary, fontSize = 12.sp)
            Text(valueLabel, color = LocalJarvisPalette.current.primary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )
    }
}

@Composable
private fun PatternInputPad(
    selected: List<Int>,
    accent: Color,
    muted: Color,
    onUpdate: (Int) -> Unit,
    onStartNew: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.background)
            .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        onStartNew()
                        hitTestDot(offset, size.width.toFloat(), size.height.toFloat())?.let(onUpdate)
                    },
                    onDrag = { change, _ ->
                        hitTestDot(change.position, size.width.toFloat(), size.height.toFloat())?.let(onUpdate)
                    }
                )
            }
    ) {
        val pts = (0..8).map { i ->
            val r = i / 3
            val c = i % 3
            Offset(size.width * (c + 0.5f) / 3f, size.height * (r + 0.5f) / 3f)
        }
        for (i in 0 until selected.size - 1) {
            drawLine(
                color = accent,
                start = pts[selected[i]],
                end = pts[selected[i + 1]],
                strokeWidth = 10f,
                cap = StrokeCap.Round
            )
        }
        pts.forEachIndexed { idx, center ->
            val isOn = selected.contains(idx)
            drawCircle(
                color = if (isOn) accent.copy(alpha = 0.25f) else Color.Transparent,
                radius = 40f,
                center = center
            )
            drawCircle(
                color = if (isOn) accent else muted.copy(alpha = 0.65f),
                radius = if (isOn) 16f else 11f,
                center = center
            )
        }
    }
}

private fun hitTestDot(pos: Offset, width: Float, height: Float): Int? {
    val threshold = minOf(width, height) / 7f
    for (i in 0..8) {
        val r = i / 3
        val c = i % 3
        val cx = width * (c + 0.5f) / 3f
        val cy = height * (r + 0.5f) / 3f
        if (hypot(pos.x - cx, pos.y - cy) <= threshold) return i
    }
    return null
}
