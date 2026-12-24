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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
 * Modern Gemini API key entry view with paste, clear, live WebSocket test, save, and cancel.
 */
@Composable
fun ApiKeyEntryView(
    initialKey: String,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var draft by remember { mutableStateOf(initialKey) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf<Boolean?>(null) }
    var testing by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        SettingsTopBar(title = "API Key", backLabel = "cancel", onBack = onCancel)

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Stored locally with hardware-backed AES-256 encryption.",
            style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
            color = palette.secondary
        )

        Spacer(modifier = Modifier.height(18.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            if (draft.isEmpty()) {
                Text(
                    text = "Paste Gemini API key",
                    style = JarvisTypography.bodyLight,
                    color = palette.secondary
                )
            }
            BasicTextField(
                value = draft,
                onValueChange = {
                    draft = it.trim()
                    testStatus = null
                    testOk = null
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                cursorBrush = SolidColor(palette.accentBlue),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PillSecondaryButton("Paste") {
                val clipText = clipboard.getText()?.text?.trim()
                if (!clipText.isNullOrEmpty()) {
                    draft = clipText
                    testStatus = null
                    testOk = null
                }
            }

            PillSecondaryButton("Clear") {
                draft = ""
                testStatus = null
                testOk = null
                onClear()
            }

            PillSecondaryButton(if (testing) "Testing..." else "Test") {
                if (testing || draft.isBlank()) {
                    if (draft.isBlank()) {
                        testStatus = "Failed"
                        testOk = false
                    }
                    return@PillSecondaryButton
                }
                testing = true
                testStatus = null
                scope.launch {
                    val ok = GeminiLiveClient.testConnection(draft)
                    testStatus = if (ok) "Connected" else "Failed"
                    testOk = ok
                    testing = false
                }
            }

            testStatus?.let { status ->
                Text(
                    text = status,
                    style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (testOk == true) palette.success else palette.error
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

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
                    .background(palette.accentBlue)
                    .clickable { onSave(draft) }
                    .padding(vertical = 14.dp)
            ) {
                Text(
                    text = "Save",
                    style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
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
