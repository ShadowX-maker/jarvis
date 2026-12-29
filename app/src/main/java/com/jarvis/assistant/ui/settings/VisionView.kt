package com.jarvis.assistant.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.jarvis.assistant.tools.LensVisionHelper
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard

/**
 * F.R.I.D.A.Y. v4.7 — Screen 03: Real Multimodal Lens & Vision.
 * Features live Camera2 TextureView preview, rear/front flip, torch toggle,
 * gallery photo picker, Gemini 2.5 Flash Vision analysis (Inspect / Schematic / Read Text),
 * optional follow-up question box, laser scan animation, Save Note, and Ask Voice handoff.
 */
@Composable
fun VisionView(
    accessibilityEnabled: Boolean,
    geminiApiKey: String = "",
    onStartVoiceVision: (String) -> Unit,
    onAskVoiceWithContext: (String) -> Unit = { onStartVoiceVision(it) },
    onSaveNote: (String) -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var useFrontCamera by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var selectedMode by remember { mutableStateOf("Inspect") }
    var questionText by remember { mutableStateOf("") }
    var isAnalyzing by remember { mutableStateOf(false) }
    var analysisResult by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var savedBanner by remember { mutableStateOf(false) }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

    val cameraController = remember { Camera2PreviewController(context) }

    DisposableEffect(Unit) {
        onDispose {
            cameraController.release()
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
        if (!granted) {
            errorText = "Camera permission needed for live lens preview. You can still pick a photo from Gallery."
        }
    }

    val runAnalysisOnJpeg: (ByteArray) -> Unit = { jpeg ->
        isAnalyzing = true
        errorText = null
        savedBanner = false
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                LensVisionHelper.analyzeImageJpeg(
                    apiKey = geminiApiKey,
                    jpegBytes = jpeg,
                    mode = selectedMode,
                    question = questionText.ifBlank { null }
                )
            }
            res.onSuccess { text ->
                analysisResult = text
            }.onFailure { err ->
                errorText = err.message ?: "Vision analysis failed."
            }
            isAnalyzing = false
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        capturedBitmap = null
        isAnalyzing = true
        errorText = null
        savedBanner = false
        scope.launch {
            val jpegRes = withContext(Dispatchers.IO) {
                LensVisionHelper.compressUriToJpeg(context, uri)
            }
            jpegRes.onSuccess { bytes ->
                runAnalysisOnJpeg(bytes)
            }.onFailure { err ->
                isAnalyzing = false
                errorText = err.message ?: "Could not load selected image."
            }
        }
    }

    val laserAnim = rememberInfiniteTransition(label = "lens_laser")
    val laserProgress by laserAnim.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_y"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .statusBarsPadding()
    ) {
        // Header: back | title | torch + flip controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack)
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
                Icon(
                    imageVector = JarvisIcons.Back,
                    contentDescription = "Back",
                    tint = palette.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Multimodal Lens & Vision",
                    style = JarvisTypography.titleLight.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = palette.primary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LensSmallPill(
                    label = if (torchOn) "Flash ON" else "Flash",
                    active = torchOn
                ) {
                    if (!useFrontCamera && hasCameraPerm && capturedBitmap == null) {
                        torchOn = !torchOn
                        cameraController.setTorch(torchOn)
                    }
                }
                LensSmallPill(
                    label = if (useFrontCamera) "Front" else "Rear",
                    active = false
                ) {
                    if (hasCameraPerm) {
                        torchOn = false
                        useFrontCamera = !useFrontCamera
                        capturedBitmap = null
                        textureViewRef?.let { tv ->
                            if (tv.isAvailable) {
                                cameraController.open(tv, useFrontCamera, false)
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            // Live Viewfinder Card with Camera2 Preview + Glowing Crimson Brackets
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(310.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF0D0F15))
                    .border(1.dp, palette.divider, RoundedCornerShape(22.dp))
            ) {
                when {
                    capturedBitmap != null -> {
                        Image(
                            bitmap = capturedBitmap!!.asImageBitmap(),
                            contentDescription = "Captured frame",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    hasCameraPerm -> {
                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).apply {
                                    textureViewRef = this
                                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                            cameraController.open(this@apply, useFrontCamera, torchOn)
                                        }
                                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                            cameraController.closeCamera()
                                            return true
                                        }
                                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 28.dp)
                        ) {
                            Text(
                                text = "Live Camera Preview",
                                style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.primary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Grant camera access for real-time scanning, or pick any photo/screenshot from Gallery.",
                                style = JarvisTypography.bodySmall,
                                color = palette.secondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.accent)
                                    .clickable { permLauncher.launch(Manifest.permission.CAMERA) }
                                    .padding(horizontal = 18.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = "Enable Camera",
                                    style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                // Reticle grid + crimson corner brackets + laser scan line when analyzing
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val pad = 18.dp.toPx()
                    val len = 28.dp.toPx()
                    val sw = 2.6.dp.toPx()
                    val c = palette.accent

                    drawLine(c, Offset(pad, pad), Offset(pad + len, pad), sw, StrokeCap.Round)
                    drawLine(c, Offset(pad, pad), Offset(pad, pad + len), sw, StrokeCap.Round)
                    drawLine(c, Offset(w - pad, pad), Offset(w - pad - len, pad), sw, StrokeCap.Round)
                    drawLine(c, Offset(w - pad, pad), Offset(w - pad, pad + len), sw, StrokeCap.Round)
                    drawLine(c, Offset(pad, h - pad), Offset(pad + len, h - pad), sw, StrokeCap.Round)
                    drawLine(c, Offset(pad, h - pad), Offset(pad, h - pad - len), sw, StrokeCap.Round)
                    drawLine(c, Offset(w - pad, h - pad), Offset(w - pad - len, h - pad), sw, StrokeCap.Round)
                    drawLine(c, Offset(w - pad, h - pad), Offset(w - pad, h - pad - len), sw, StrokeCap.Round)

                    if (isAnalyzing) {
                        val ly = h * laserProgress
                        drawLine(
                            brush = Brush.horizontalGradient(
                                listOf(Color.Transparent, palette.accent, palette.cyan, palette.accent, Color.Transparent)
                            ),
                            start = Offset(pad, ly),
                            end = Offset(w - pad, ly),
                            strokeWidth = 3.dp.toPx()
                        )
                    }
                }

                // Top-right status pill
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 28.dp, end = 28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xCC12141A))
                        .border(1.dp, palette.accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when {
                            isAnalyzing -> "SCANNING..."
                            capturedBitmap != null -> "FRAME LOCKED"
                            hasCameraPerm -> "LIVE LENS"
                            accessibilityEnabled -> "SCREEN READY"
                            else -> "GALLERY MODE"
                        },
                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = if (isAnalyzing) palette.warning else if (hasCameraPerm) palette.success else palette.cyan
                    )
                }

                // Shutter / Resume button inside bottom-center of viewfinder
                if (hasCameraPerm || capturedBitmap != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 20.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xCC12141A))
                            .border(1.4.dp, palette.accent, RoundedCornerShape(999.dp))
                            .clickable(enabled = !isAnalyzing) {
                                if (capturedBitmap != null) {
                                    capturedBitmap = null
                                    analysisResult = null
                                    errorText = null
                                } else {
                                    val bmp = textureViewRef?.bitmap
                                    if (bmp != null) {
                                        capturedBitmap = bmp
                                        scope.launch {
                                            val jpeg = withContext(Dispatchers.IO) {
                                                LensVisionHelper.compressBitmapToJpeg(bmp)
                                            }
                                            runAnalysisOnJpeg(jpeg)
                                        }
                                    } else {
                                        errorText = "Camera frame not ready yet. Wait a second and try again."
                                    }
                                }
                            }
                            .padding(horizontal = 20.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = when {
                                isAnalyzing -> "Analyzing..."
                                capturedBitmap != null -> "Live Again"
                                else -> "Scan Frame"
                            },
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Mode Chips + Question Box + Analysis Output Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .premiumGlassCard(cornerRadius = 18.dp)
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Inspect", "Schematic", "Read Text").forEach { mode ->
                        val active = selectedMode == mode
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) palette.accent else palette.background)
                                .border(
                                    1.dp,
                                    if (active) palette.accent else palette.divider,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    selectedMode = mode
                                    savedBanner = false
                                }
                                .padding(vertical = 7.dp)
                        ) {
                            Text(
                                text = mode,
                                style = JarvisTypography.labelMedium.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (active) Color.White else palette.primary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Optional custom question input
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (questionText.isEmpty()) {
                        Text(
                            text = "Optional question (e.g., which pin is GND? translate?)",
                            style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
                            color = palette.secondary
                        )
                    }
                    BasicTextField(
                        value = questionText,
                        onValueChange = { questionText = it },
                        singleLine = true,
                        textStyle = JarvisTypography.bodySmall.copy(fontSize = 12.sp, color = palette.primary),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                val displayText = when {
                    isAnalyzing -> "Running Gemini 2.5 Flash Vision ($selectedMode)..."
                    errorText != null -> errorText!!
                    savedBanner -> "Saved vision result to Notes."
                    analysisResult != null -> analysisResult!!
                    else -> "Point camera and tap Scan Frame, or pick an image from Gallery."
                }
                Text(
                    text = displayText,
                    style = JarvisTypography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 18.sp),
                    color = when {
                        errorText != null -> palette.error
                        savedBanner -> palette.success
                        analysisResult != null -> palette.primary
                        else -> palette.secondary
                    }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 4 Bottom Action Tiles: Gallery | Live Screen | Ask Voice | Save Note
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VisionActionTile("Gallery", false, Modifier.weight(1f)) {
                    galleryLauncher.launch("image/*")
                }
                VisionActionTile("Live Screen", false, Modifier.weight(1f)) {
                    onStartVoiceVision("Screen dekh kar batao kya dikh raha hai")
                }
                VisionActionTile("Ask Voice", analysisResult != null, Modifier.weight(1f)) {
                    val ctx = analysisResult
                    if (!ctx.isNullOrBlank()) {
                        onAskVoiceWithContext("Lens Vision ($selectedMode): $ctx")
                    } else {
                        onStartVoiceVision("Camera dekho aur explain karo")
                    }
                }
                VisionActionTile("Save Note", false, Modifier.weight(1f)) {
                    val textToSave = analysisResult
                    if (!textToSave.isNullOrBlank()) {
                        onSaveNote("Lens Vision ($selectedMode): $textToSave")
                        savedBanner = true
                    } else {
                        errorText = "Scan a frame or pick a gallery photo first."
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val liveState by com.jarvis.assistant.live.GeminiLiveMultimodalSession.state.collectAsState()
            if (liveState.active) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .premiumGlassCard(cornerRadius = 999.dp, activeGlow = true, accentColor = palette.success)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LensSmallPill("Flip", liveState.feedMode == com.jarvis.assistant.live.GeminiLiveMultimodalSession.FeedMode.CAMERA_LIVE) {
                        useFrontCamera = !useFrontCamera
                        com.jarvis.assistant.live.GeminiLiveMultimodalSession.switchFeed(
                            com.jarvis.assistant.live.GeminiLiveMultimodalSession.FeedMode.CAMERA_LIVE
                        )
                    }
                    LensSmallPill("Screen", liveState.feedMode == com.jarvis.assistant.live.GeminiLiveMultimodalSession.FeedMode.SCREEN_SHARE_LIVE) {
                        com.jarvis.assistant.live.GeminiLiveMultimodalSession.switchFeed(
                            com.jarvis.assistant.live.GeminiLiveMultimodalSession.FeedMode.SCREEN_SHARE_LIVE
                        )
                        onStartVoiceVision("Share screen with Live")
                    }
                    LensSmallPill(if (liveState.micMuted) "Muted" else "Mic", !liveState.micMuted) {
                        com.jarvis.assistant.live.GeminiLiveMultimodalSession.toggleMute()
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.error)
                            .clickable { com.jarvis.assistant.live.GeminiLiveMultimodalSession.stop() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("End", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .premiumGlassCard(cornerRadius = 999.dp, activeGlow = true, accentColor = palette.accent)
                        .clickable {
                            com.jarvis.assistant.live.GeminiLiveMultimodalSession.start(
                                com.jarvis.assistant.live.GeminiLiveMultimodalSession.FeedMode.CAMERA_LIVE
                            )
                            onStartVoiceVision("Live Lens session")
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("≋ Start Gemini Live Mode", color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.HOME,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun LensSmallPill(label: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) palette.accent else palette.surfaceVariant)
            .border(1.dp, if (active) palette.accent else palette.divider, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = if (active) Color.White else palette.primary
        )
    }
}

@Composable
private fun VisionActionTile(
    title: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) palette.accentContainer else palette.surfaceVariant)
            .border(
                1.dp,
                if (active) palette.accent.copy(alpha = 0.7f) else palette.divider,
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (active) palette.accent.copy(alpha = 0.25f) else palette.background)
        ) {
            Icon(
                imageVector = when (title) {
                    "Gallery" -> JarvisIcons.Memory
                    "Live Screen" -> JarvisIcons.PhoneControl
                    "Ask Voice" -> JarvisIcons.Mic
                    else -> JarvisIcons.Book
                },
                contentDescription = title,
                tint = if (active) palette.accent else palette.secondary,
                modifier = Modifier.size(14.dp)
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = title,
            style = JarvisTypography.labelMedium.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
            color = if (active) palette.cyan else palette.primary,
            maxLines = 1
        )
    }
}

/**
 * Lightweight Camera2 TextureView controller with safe thread & resource cleanup.
 */
private class Camera2PreviewController(context: Context) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var bgThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewBuilder: CaptureRequest.Builder? = null
    private var torchEnabled: Boolean = false
    private val camLeaseHeld = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun ensureHandler(): Handler {
        if (bgThread == null) {
            bgThread = HandlerThread("friday_lens_cam").apply { start() }
            bgHandler = Handler(bgThread!!.looper)
        }
        return bgHandler!!
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun open(textureView: TextureView, front: Boolean, torch: Boolean) {
        closeCamera()
        torchEnabled = torch
        val targetFacing = if (front) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val cameraId = runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == targetFacing
            } ?: cameraManager.cameraIdList.firstOrNull()
        }.getOrNull() ?: return

        val handler = ensureHandler()
        if (camLeaseHeld.compareAndSet(false, true)) {
            com.jarvis.assistant.security.telemetry.FridayMediaLease.acquireCamera()
        }
        runCatching {
            cameraManager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        cameraDevice = device
                        runCatching {
                            val st = textureView.surfaceTexture ?: return@runCatching
                            st.setDefaultBufferSize(1280, 720)
                            val surface = Surface(st)
                            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(surface)
                                set(
                                    CaptureRequest.FLASH_MODE,
                                    if (torchEnabled && !front) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                                )
                            }
                            previewBuilder = builder
                            device.createCaptureSession(
                                listOf(surface),
                                object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(session: CameraCaptureSession) {
                                        if (cameraDevice !== device) {
                                            runCatching { session.close() }
                                            return
                                        }
                                        captureSession = session
                                        runCatching {
                                            session.setRepeatingRequest(builder.build(), null, handler)
                                        }
                                    }
                                    override fun onConfigureFailed(session: CameraCaptureSession) {}
                                },
                                handler
                            )
                        }
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        device.close()
                        if (cameraDevice === device) cameraDevice = null
                        if (camLeaseHeld.compareAndSet(true, false)) {
                            com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseCamera()
                        }
                    }

                    override fun onError(device: CameraDevice, error: Int) {
                        device.close()
                        if (cameraDevice === device) cameraDevice = null
                        if (camLeaseHeld.compareAndSet(true, false)) {
                            com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseCamera()
                        }
                    }
                },
                handler
            )
        }.onFailure {
            if (camLeaseHeld.compareAndSet(true, false)) {
                com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseCamera()
            }
        }
    }

    fun setTorch(on: Boolean) {
        torchEnabled = on
        val session = captureSession ?: return
        val builder = previewBuilder ?: return
        val handler = bgHandler ?: return
        runCatching {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (on) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            session.setRepeatingRequest(builder.build(), null, handler)
        }
    }

    fun closeCamera() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        previewBuilder = null
        if (camLeaseHeld.compareAndSet(true, false)) {
            com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseCamera()
        }
    }

    fun release() {
        closeCamera()
        runCatching {
            bgThread?.quitSafely()
        }
        bgThread = null
        bgHandler = null
    }
}
