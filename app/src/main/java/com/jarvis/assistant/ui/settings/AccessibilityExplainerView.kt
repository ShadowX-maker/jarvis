package com.jarvis.assistant.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import com.jarvis.assistant.ui.components.ambientScreenBackground

/**
 * Modern card-based explainer for enabling JarvisAccessibilityService, including Android 13+ steps.
 */
@Composable
fun AccessibilityExplainerView(
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        SettingsTopBar(title = "Phone Control", backLabel = "back", onBack = onBack)

        Spacer(modifier = Modifier.height(10.dp))

        JarvisCard {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Friday needs Android Accessibility permission to read screen labels and tap, type, or scroll when you ask for help inside other apps. Banking, payment, wallet, and password apps are always blocked.",
                    style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                    color = palette.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        JarvisSectionHeader("Android 13+ Sideloaded APK Steps")

        JarvisCard {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "1. Open App info below, tap the three dots in the top-right corner, and choose Allow restricted settings.\n2. Open Accessibility below, select Friday, and turn it on.",
                    style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                    color = palette.secondary
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        JarvisSectionHeader("Quick Shortcuts")

        JarvisCard {
            JarvisListRow(
                icon = JarvisIcons.Shield,
                label = "App Info",
                value = "Open",
                valueColor = palette.accentBlue,
                onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                }
            )
            HairlineDivider(Modifier.padding(start = 50.dp))
            JarvisListRow(
                icon = JarvisIcons.PhoneControl,
                label = "Open Accessibility",
                value = "Open",
                valueColor = palette.accentBlue,
                onClick = {
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                }
            )
        }
    }
}
