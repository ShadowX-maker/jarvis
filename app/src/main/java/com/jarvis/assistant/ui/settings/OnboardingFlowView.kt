package com.jarvis.assistant.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.jarvis.assistant.R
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.live.GeminiLiveClient
import com.jarvis.assistant.service.JarvisAccessibilityService
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.launch

/**
 * Screens 01–10: Honest 10-step Onboarding Wizard for F.R.I.D.A.Y. v5.2.
 * Always skippable, zero fake biometrics, zero fake voiceprint locks.
 */
@Composable
fun OnboardingFlowView(
    selectedVoice: String,
    wakeWordEnabled: Boolean,
    initialGeminiKey: String,
    selectedModelId: String,
    onSelectVoice: (String) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onSaveGeminiKey: (String) -> Unit,
    onRequestPermissions: (Array<String>) -> Unit,
    onComplete: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(0) } // 0..9 => Screens 01..10
    var keyDraft by remember(initialGeminiKey) { mutableStateOf(initialGeminiKey) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf<Boolean?>(null) }
    var testing by remember { mutableStateOf(false) }

    val totalSteps = 10
    val stepTitles = listOf(
        "01 SPLASH",
        "02 INTRO",
        "03 CALIBRATION",
        "04 PERSONA",
        "05 PERMISSIONS",
        "06 WAKE PHRASE",
        "07 PREVIEW",
        "08 ENCRYPTION",
        "09 VERIFICATION",
        "10 READY"
    )

    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else true
    val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val hasCal = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    val hasAcc = JarvisAccessibilityService.isEnabled(context)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        // Top progress header + Skip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stepTitles[step],
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                color = palette.cyan
            )
            Text(
                text = "Skip",
                style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = palette.secondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onComplete)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (i in 0 until totalSteps) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(if (i <= step) palette.accent else palette.divider)
                )
            }
        }

        // Step Body
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when (step) {
                0 -> { // 01 Splash
                    ArcReactorEmblem(sizeDp = 124)
                    Spacer(modifier = Modifier.height(22.dp))
                    Text(
                        text = "F.R.I.D.A.Y.",
                        style = JarvisTypography.displayTitle.copy(fontSize = 32.sp, fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Initializing local & live systems...",
                        style = JarvisTypography.bodyLight,
                        color = palette.secondary
                    )
                }

                1 -> { // 02 Intro / Meet Friday
                    Image(
                        painter = painterResource(R.drawable.friday_portrait),
                        contentDescription = "F.R.I.D.A.Y.",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(144.dp)
                            .clip(CircleShape)
                            .border(2.2.dp, palette.accent, CircleShape)
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "Meet F.R.I.D.A.Y.",
                        style = JarvisTypography.titleLarge.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Your real-time female AI voice companion built for fast hands-free control, persistent memory, Lens Vision, and calm focus.",
                        style = JarvisTypography.bodyLight,
                        color = palette.secondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Ready when you are, Boss.",
                        style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.cyan
                    )
                }

                2 -> { // 03 Voice Calibration (honest — no fake voiceprint auth)
                    Text(
                        text = "Voice Calibration",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Say \"Hey Friday\" clearly once the mic permission is active. Audio stays local for wake-word detection — no cloud voiceprint is stored.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accentContainer)
                            .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "“Hey Friday, analyze”",
                            style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.cyan
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    JarvisInlineEqualizer(active = true, color = palette.accent)
                }

                3 -> { // 04 Persona Select (2x2 with real portrait images!)
                    Text(
                        text = "Choose Voice Persona",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "You can change voices anytime in Settings.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    val personas = listOf(
                        Triple("Aoede", "Warm · Female", R.drawable.persona_aoede),
                        Triple("Kore", "Crisp · Female", R.drawable.persona_kore),
                        Triple("Fenrir", "Bold · Male", R.drawable.persona_fenrir),
                        Triple("Charon", "Calm · Male", R.drawable.persona_charon)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        personas.take(2).forEach { (name, desc, imgRes) ->
                            PersonaTile(name, desc, imgRes, selectedVoice == name, { onSelectVoice(name) }, Modifier.weight(1f))
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        personas.drop(2).forEach { (name, desc, imgRes) ->
                            PersonaTile(name, desc, imgRes, selectedVoice == name, { onSelectVoice(name) }, Modifier.weight(1f))
                        }
                    }
                }

                4 -> { // 05 Permissions Matrix (real checks!)
                    Text(
                        text = "Permissions Matrix",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Grant only what you need. Everything works gracefully when optional items are off.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PermCard("Microphone", "Voice & wake", hasMic, Modifier.weight(1f)) {
                            onRequestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO))
                        }
                        PermCard("Notifications", "Alerts & timers", hasNotif, Modifier.weight(1f)) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                onRequestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PermCard("Location", "Maps & area", hasLoc, Modifier.weight(1f)) {
                            onRequestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
                        }
                        PermCard("Calendar", "Up Next row", hasCal, Modifier.weight(1f)) {
                            onRequestPermissions(arrayOf(Manifest.permission.READ_CALENDAR))
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    PermCard("Accessibility (Phone Control)", "Optional hands-free app control", hasAcc, Modifier.fillMaxWidth()) {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        }
                    }
                }

                5 -> { // 06 Wake Phrase
                    Text(
                        text = "Wake Phrase Setup",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Built-in offline phrases recognized on-device:",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        JarvisConstants.WAKE_PHRASES.forEach { p ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.accentContainer)
                                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "\"$p\"",
                                    style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.cyan
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    JarvisCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable Background Wake Word", style = JarvisTypography.labelLarge, color = palette.primary)
                                Text("Listens offline via Vosk engine", style = JarvisTypography.bodySmall, color = palette.secondary)
                            }
                            MonochromeSwitch(checked = wakeWordEnabled, onCheckedChange = onToggleWakeWord)
                        }
                    }
                }

                6 -> { // 07 Voice Preview
                    Text(
                        text = "This is $selectedVoice",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Active live model chain: Live 1 → 4 Live → 3.8 Live → 3.1 Live → 2.5 Audio.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(26.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(palette.surfaceVariant)
                            .border(1.dp, palette.accent.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                    ) {
                        JarvisInlineEqualizer(active = true, color = palette.cyan)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Open Settings → Voice anytime to audition all 8 voices live.",
                        style = JarvisTypography.bodySmall,
                        color = palette.textMuted,
                        textAlign = TextAlign.Center
                    )
                }

                7 -> { // 08 Local Encryption Shield (honest!)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Fingerprint scanner glyph
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(86.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(palette.accentContainer)
                                .border(1.5.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                        ) {
                            Canvas(modifier = Modifier.size(44.dp)) {
                                val sw = 2.dp.toPx()
                                val c = palette.cyan
                                for (k in 0..3) {
                                    val inset = (k * 5.2f).dp.toPx()
                                    val s = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
                                    drawArc(
                                        color = if (k % 2 == 0) palette.accent else c,
                                        startAngle = -140f + k * 14f,
                                        sweepAngle = 210f - k * 18f,
                                        useCenter = false,
                                        topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                                        size = s,
                                        style = Stroke(width = sw, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                                    )
                                }
                            }
                        }
                        // Face ID scanner glyph
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(86.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(palette.accentContainer)
                                .border(1.5.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                        ) {
                            Canvas(modifier = Modifier.size(42.dp)) {
                                val sw = 2.2.dp.toPx()
                                val w = size.width
                                val h = size.height
                                val len = w * 0.25f
                                val col = palette.accent
                                // 4 corner brackets
                                drawLine(col, androidx.compose.ui.geometry.Offset(0f, len), androidx.compose.ui.geometry.Offset(0f, 0f), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(col, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(len, 0f), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(col, androidx.compose.ui.geometry.Offset(w - len, 0f), androidx.compose.ui.geometry.Offset(w, 0f), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(col, androidx.compose.ui.geometry.Offset(w, 0f), androidx.compose.ui.geometry.Offset(w, len), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(col, androidx.compose.ui.geometry.Offset(0f, h - len), androidx.compose.ui.geometry.Offset(0f, h), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(col, androidx.compose.ui.geometry.Offset(0f, h), androidx.compose.ui.geometry.Offset(len, h), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(col, androidx.compose.ui.geometry.Offset(w - len, h), androidx.compose.ui.geometry.Offset(w, h), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(col, androidx.compose.ui.geometry.Offset(w, h - len), androidx.compose.ui.geometry.Offset(w, h), sw, androidx.compose.ui.graphics.StrokeCap.Round)
                                // Minimal eyes + smile
                                drawCircle(palette.cyan, 2.2.dp.toPx(), androidx.compose.ui.geometry.Offset(w * 0.34f, h * 0.38f))
                                drawCircle(palette.cyan, 2.2.dp.toPx(), androidx.compose.ui.geometry.Offset(w * 0.66f, h * 0.38f))
                                drawArc(palette.cyan, 25f, 130f, false, androidx.compose.ui.geometry.Offset(w * 0.30f, h * 0.44f), androidx.compose.ui.geometry.Size(w * 0.40f, h * 0.28f), style = Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "Encryption Setup",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "API keys are sealed locally with Android Keystore AES-256 encryption. Notes, tasks, and memory stay on-device unless you export an encrypted backup. Device unlock relies on your phone's OS lock screen.",
                        style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                        color = palette.secondary,
                        textAlign = TextAlign.Center
                    )
                }

                8 -> { // 09 Key Validation
                    Text(
                        text = "Encrypted Key Validation",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Paste your Gemini API key to test live voice right now, or continue and add it later in Settings.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceVariant)
                            .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        if (keyDraft.isEmpty()) {
                            Text("Paste Gemini API key (AIza...)", style = JarvisTypography.bodyLight, color = palette.secondary)
                        }
                        BasicTextField(
                            value = keyDraft,
                            onValueChange = {
                                keyDraft = it.trim()
                                testStatus = null
                                testOk = null
                            },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.surfaceElevated)
                            .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .clickable {
                                if (testing) return@clickable
                                if (keyDraft.isBlank()) {
                                    testStatus = "Key is empty — you can add it later in Settings."
                                    testOk = false
                                    return@clickable
                                }
                                onSaveGeminiKey(keyDraft)
                                testing = true
                                testStatus = null
                                val targetModel = JarvisConstants.resolveInitialLiveModel(selectedModelId)
                                scope.launch {
                                    val res = GeminiLiveClient.testConnectionDetailed(keyDraft, targetModel)
                                    val label = JarvisConstants.shortLabelForModel(targetModel)
                                    testStatus = if (res.ok) "Connected ($label)" else "$label: ${res.detail}"
                                    testOk = res.ok
                                    testing = false
                                }
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = if (testing) "Testing..." else "Save & Test Key",
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.cyan
                        )
                    }
                    if (testStatus != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = testStatus.orEmpty(),
                            style = JarvisTypography.labelMedium,
                            color = if (testOk == true) palette.success else palette.warning,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                9 -> { // 10 Setup Complete
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(86.dp)
                            .clip(CircleShape)
                            .background(palette.success.copy(alpha = 0.16f))
                            .border(2.dp, palette.success, CircleShape)
                    ) {
                        Text(
                            text = "✓",
                            style = JarvisTypography.displayTitle.copy(fontSize = 40.sp),
                            color = palette.success
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "All systems operational.",
                        style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Text(
                        text = "Welcome back, Boss.",
                        style = JarvisTypography.titleLight.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.cyan
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    JarvisCard {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ReadinessRow("Voice persona: $selectedVoice", true)
                            ReadinessRow("Wake word: ${if (wakeWordEnabled) "Enabled" else "Paused"}", wakeWordEnabled)
                            ReadinessRow("Gemini API key: ${if (keyDraft.isNotBlank()) "Saved" else "Add in Settings"}", keyDraft.isNotBlank())
                            ReadinessRow("Local AES-256 vault ready", true)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Bottom Navigation Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (step > 0) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(0.45f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(24.dp))
                        .clickable { step -= 1 }
                        .padding(vertical = 14.dp)
                ) {
                    Text("Back", style = JarvisTypography.labelLarge, color = palette.secondary)
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.accent)
                    .clickable {
                        if (step == 8 && keyDraft.isNotBlank()) {
                            onSaveGeminiKey(keyDraft)
                        }
                        if (step < totalSteps - 1) step += 1 else onComplete()
                    }
                    .padding(vertical = 14.dp)
            ) {
                Text(
                    text = if (step == totalSteps - 1) "Go to Dashboard" else "Next",
                    style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ArcReactorEmblem(sizeDp: Int) {
    val palette = LocalJarvisPalette.current
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(sizeDp.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.accent.copy(alpha = 0.28f), Color.Transparent)
                )
            )
            drawCircle(color = palette.accent, radius = r * 0.78f, style = Stroke(width = 3.dp.toPx()))
            drawCircle(color = palette.cyan.copy(alpha = 0.75f), radius = r * 0.52f, style = Stroke(width = 2.dp.toPx()))
            drawCircle(color = palette.accent, radius = r * 0.22f)
        }
    }
}

@Composable
private fun PersonaTile(
    name: String,
    desc: String,
    imgRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) palette.accentContainer else palette.surfaceVariant)
            .border(1.8.dp, if (selected) palette.accent else palette.divider, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Image(
            painter = painterResource(imgRes),
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(12.dp))
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = name,
            style = JarvisTypography.titleLight.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
            color = palette.primary
        )
        Text(
            text = desc,
            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
            color = if (selected) palette.cyan else palette.secondary
        )
    }
}

@Composable
private fun PermCard(
    title: String,
    subtitle: String,
    granted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, if (granted) palette.success.copy(alpha = 0.5f) else palette.divider, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(13.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                color = palette.primary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (granted) "ON" else "OFF",
                style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                color = if (granted) palette.success else palette.warning
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = subtitle,
            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
            color = palette.secondary
        )
    }
}

@Composable
private fun ReadinessRow(text: String, ok: Boolean) {
    val palette = LocalJarvisPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (ok) palette.success else palette.warning)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
            color = palette.primary
        )
    }
}
