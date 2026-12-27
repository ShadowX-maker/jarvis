package com.jarvis.assistant.ui.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.live.GeminiLiveClient
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.launch

/**
 * Hardware-backed encrypted API Keys entry view for Gemini (live voice + model selector),
 * Groq (optional), and Tavily (live search & verified image/market data).
 */
@Composable
fun ApiKeyEntryView(
    initialGeminiKey: String,
    initialGroqKey: String,
    initialTavilyKey: String,
    initialSelectedModel: String = JarvisConstants.GEMINI_LIVE_MODEL_AUTO,
    initialAutoFallback: Boolean = true,
    onSaveAll: (gemini: String, groq: String, tavily: String, selectedModel: String, autoFallback: Boolean) -> Unit,
    onClearGemini: () -> Unit,
    onClearGroq: () -> Unit,
    onClearTavily: () -> Unit,
    onCancel: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var geminiDraft by remember { mutableStateOf(initialGeminiKey) }
    var groqDraft by remember { mutableStateOf(initialGroqKey) }
    var tavilyDraft by remember { mutableStateOf(initialTavilyKey) }
    var selectedModelDraft by remember { mutableStateOf(initialSelectedModel) }
    var autoFallbackDraft by remember { mutableStateOf(initialAutoFallback) }

    var geminiStatus by remember { mutableStateOf<String?>(null) }
    var geminiOk by remember { mutableStateOf<Boolean?>(null) }
    var testingGemini by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        SettingsTopBar(title = "API Keys", backLabel = "cancel", onBack = onCancel)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "All keys are stored locally with hardware-backed AES-256 encryption.",
                style = JarvisTypography.bodyLight.copy(fontSize = 13.sp),
                color = palette.secondary
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 2x2 API Key Status Badge Grid (Screen 28)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ApiKeyBadgeCard(
                    title = "Gemini",
                    status = if (geminiDraft.isNotBlank()) "Configured" else "Required",
                    active = geminiDraft.isNotBlank(),
                    modifier = Modifier.weight(1f)
                )
                ApiKeyBadgeCard(
                    title = "Groq",
                    status = if (groqDraft.isNotBlank()) "Configured" else "Optional",
                    active = groqDraft.isNotBlank(),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ApiKeyBadgeCard(
                    title = "Tavily",
                    status = if (tavilyDraft.isNotBlank()) "Live Search" else "Optional",
                    active = tavilyDraft.isNotBlank(),
                    modifier = Modifier.weight(1f)
                )
                ApiKeyBadgeCard(
                    title = "Local Vault",
                    status = "AES-256",
                    active = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 1. Gemini API Key (Live Voice)
            ApiKeySection(
                title = "Gemini API Key (Required)",
                placeholder = "Paste Gemini API key (AIza...)",
                value = geminiDraft,
                onValueChange = {
                    geminiDraft = it.trim()
                    geminiStatus = null
                    geminiOk = null
                },
                onPaste = {
                    val clipText = clipboard.getText()?.text?.trim()
                    if (!clipText.isNullOrEmpty()) {
                        geminiDraft = clipText
                        geminiStatus = null
                        geminiOk = null
                    }
                },
                onClear = {
                    geminiDraft = ""
                    geminiStatus = null
                    geminiOk = null
                    onClearGemini()
                },
                extraActionLabel = if (testingGemini) "Testing..." else "Test",
                onExtraAction = {
                    if (testingGemini || geminiDraft.isBlank()) {
                        if (geminiDraft.isBlank()) {
                            geminiStatus = "Empty key"
                            geminiOk = false
                        }
                        return@ApiKeySection
                    }
                    testingGemini = true
                    geminiStatus = null
                    val testModel = JarvisConstants.resolveInitialLiveModel(selectedModelDraft)
                    scope.launch {
                        val res = GeminiLiveClient.testConnectionDetailed(geminiDraft, testModel)
                        val label = JarvisConstants.shortLabelForModel(testModel)
                        geminiStatus = if (res.ok) "Connected ($label)" else "$label: ${res.detail}"
                        geminiOk = res.ok
                        testingGemini = false
                    }
                },
                statusText = geminiStatus,
                statusOk = geminiOk
            )

            Spacer(modifier = Modifier.height(18.dp))

            // 1b. Google Live Voice Model Selector + Auto-Fallback Toggle
            Text(
                text = "Google Voice Model",
                style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = palette.cyan
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                JarvisConstants.GEMINI_LIVE_MODELS.forEach { option ->
                    val selected = selectedModelDraft == option.id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) palette.accent else palette.surfaceVariant)
                            .border(
                                1.dp,
                                if (selected) palette.accent else palette.divider,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                selectedModelDraft = option.id
                                geminiStatus = null
                                geminiOk = null
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = option.shortLabel,
                            style = JarvisTypography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (selected) Color.White else palette.primary
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            val activeModelDesc = JarvisConstants.GEMINI_LIVE_MODELS
                .firstOrNull { it.id == selectedModelDraft }?.label ?: selectedModelDraft
            Text(
                text = if (selectedModelDraft == JarvisConstants.GEMINI_LIVE_MODEL_AUTO) {
                    "Active: $activeModelDesc — automatically switches when Live 1 hits quota."
                } else {
                    "Selected: $activeModelDesc ($selectedModelDraft)"
                },
                style = JarvisTypography.bodySmall,
                color = palette.secondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .clickable { autoFallbackDraft = !autoFallbackDraft }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-switch on quota limit",
                        style = JarvisTypography.labelLarge.copy(fontSize = 13.sp),
                        color = palette.primary
                    )
                    Text(
                        text = "Fallback order: Live 1 → 4 Live → 3.8 Live → 3.1 Live → 2.5 Audio",
                        style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                        color = palette.secondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (autoFallbackDraft) palette.accent else palette.background)
                        .border(
                            1.dp,
                            if (autoFallbackDraft) palette.accent else palette.divider,
                            RoundedCornerShape(999.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (autoFallbackDraft) "ON" else "OFF",
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (autoFallbackDraft) Color.White else palette.secondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 2. Groq API Key (Optional)
            ApiKeySection(
                title = "Groq API Key (Optional)",
                placeholder = "Paste Groq API key (gsk_...)",
                value = groqDraft,
                onValueChange = { groqDraft = it.trim() },
                onPaste = {
                    val clipText = clipboard.getText()?.text?.trim()
                    if (!clipText.isNullOrEmpty()) groqDraft = clipText
                },
                onClear = {
                    groqDraft = ""
                    onClearGroq()
                }
            )

            Spacer(modifier = Modifier.height(20.dp))

            // 3. Tavily API Key (Live Search & Market News)
            ApiKeySection(
                title = "Tavily API Key (Optional · Live Search)",
                placeholder = "Paste Tavily API key (tvly-...)",
                value = tavilyDraft,
                onValueChange = { tavilyDraft = it.trim() },
                onPaste = {
                    val clipText = clipboard.getText()?.text?.trim()
                    if (!clipText.isNullOrEmpty()) tavilyDraft = clipText
                },
                onClear = {
                    tavilyDraft = ""
                    onClearTavily()
                }
            )

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "When Tavily key is added, Friday's tavily_search tool goes live for stock prices, news, specs, and verified sources.",
                style = JarvisTypography.bodySmall,
                color = palette.secondary
            )
            Spacer(modifier = Modifier.height(18.dp))
            com.jarvis.assistant.core.governor.ui.ApiProviderManagerCard()
            Spacer(modifier = Modifier.height(16.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                    .clickable(onClick = onCancel)
                    .padding(vertical = 14.dp)
            ) {
                Text(
                    text = "Cancel",
                    style = JarvisTypography.labelLarge,
                    color = palette.secondary
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accent)
                    .clickable { onSaveAll(geminiDraft, groqDraft, tavilyDraft, selectedModelDraft, autoFallbackDraft) }
                    .padding(vertical = 14.dp)
            ) {
                Text(
                    text = "Save All",
                    style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ApiKeySection(
    title: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    onPaste: () -> Unit,
    onClear: () -> Unit,
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null,
    statusText: String? = null,
    statusOk: Boolean? = null
) {
    val palette = LocalJarvisPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
            color = palette.cyan
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = JarvisTypography.bodyLight,
                    color = palette.secondary
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                cursorBrush = SolidColor(palette.accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PillSecondaryButton("Paste", onPaste)
            PillSecondaryButton("Clear", onClear)
            if (extraActionLabel != null && onExtraAction != null) {
                PillSecondaryButton(extraActionLabel, onExtraAction)
            }
            if (statusText != null) {
                Text(
                    text = statusText,
                    style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (statusOk == true) palette.success else palette.error
                )
            }
        }
    }
}

@Composable
private fun PillSecondaryButton(
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelMedium,
            color = palette.primary
        )
    }
}

@Composable
private fun ApiKeyBadgeCard(
    title: String,
    status: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) palette.accentContainer else palette.surfaceVariant)
            .border(
                1.dp,
                if (active) palette.accent.copy(alpha = 0.45f) else palette.divider,
                RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = title,
            style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            color = palette.primary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = status,
            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
            color = if (active) palette.success else palette.textMuted
        )
    }
}
