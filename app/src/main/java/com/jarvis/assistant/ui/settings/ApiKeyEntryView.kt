package com.jarvis.assistant.ui.settings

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
import com.jarvis.assistant.live.GeminiLiveClient
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.launch

/**
 * Hardware-backed encrypted API Keys entry view for Gemini (live voice),
 * Groq (optional), and Tavily (live search & verified image/market data).
 */
@Composable
fun ApiKeyEntryView(
    initialGeminiKey: String,
    initialGroqKey: String,
    initialTavilyKey: String,
    onSaveAll: (gemini: String, groq: String, tavily: String) -> Unit,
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
                            geminiStatus = "Failed"
                            geminiOk = false
                        }
                        return@ApiKeySection
                    }
                    testingGemini = true
                    geminiStatus = null
                    scope.launch {
                        val ok = GeminiLiveClient.testConnection(geminiDraft)
                        geminiStatus = if (ok) "Connected" else "Failed"
                        geminiOk = ok
                        testingGemini = false
                    }
                },
                statusText = geminiStatus,
                statusOk = geminiOk
            )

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
                    .clickable { onSaveAll(geminiDraft, groqDraft, tavilyDraft) }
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
