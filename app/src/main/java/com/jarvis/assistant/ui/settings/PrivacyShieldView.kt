package com.jarvis.assistant.ui.settings

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.service.JarvisAccessibilityService
import com.jarvis.assistant.service.JarvisNotificationListener
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Monochrome Privacy Shield view summarizing active code-enforced guards and Android permissions.
 */
@Composable
fun PrivacyShieldView(
    hasApiKey: Boolean,
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var refreshTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.RECORD_AUDIO) }
    val contactsGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.READ_CONTACTS) }
    val callGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.CALL_PHONE) }
    val locationGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.ACCESS_COARSE_LOCATION) }
    val accessibilityOn = remember(refreshTick) { JarvisAccessibilityService.isEnabled(context) }
    val notificationsOn = remember(refreshTick) { JarvisNotificationListener.isEnabled(context) }
    val exactAlarmsOn = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        SettingsTopBar(title = "privacy", backLabel = "back", onBack = onBack)

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "active protections enforced inside the app code.",
            style = JarvisTypography.bodyLight,
            color = palette.secondary
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "protections",
            style = JarvisTypography.statusMono,
            color = palette.secondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        HairlineDivider()

        ShieldRow("api key encryption", if (hasApiKey) "aes-256" else "not set")
        HairlineDivider()
        ShieldRow("banking / upi block", "active")
        HairlineDivider()
        ShieldRow("card number (luhn) filter", "active")
        HairlineDivider()
        ShieldRow("otp notification scrub", "active")
        HairlineDivider()
        ShieldRow("transcript & notif storage", "memory only")
        HairlineDivider()

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = "permissions",
            style = JarvisTypography.statusMono,
            color = palette.secondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        HairlineDivider()

        ShieldRow("microphone", if (micGranted) "granted" else "denied")
        HairlineDivider()
        ShieldRow("phone control", if (accessibilityOn) "on" else "off")
        HairlineDivider()
        ShieldRow("notification reader", if (notificationsOn) "on" else "off")
        HairlineDivider()
        ShieldRow("location (weather)", if (locationGranted) "granted" else "ask on use")
        HairlineDivider()
        ShieldRow("contacts", if (contactsGranted) "granted" else "ask on use")
        HairlineDivider()
        ShieldRow("phone calls", if (callGranted) "granted" else "ask on use")
        HairlineDivider()
        ShieldRow("exact reminders", if (exactAlarmsOn) "exact" else "fallback")
        HairlineDivider()

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "open app settings",
            style = JarvisTypography.statusMono,
            color = palette.primary,
            modifier = Modifier
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                }
                .padding(vertical = 8.dp)
        )
    }
}

@Composable
private fun ShieldRow(label: String, value: String) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = JarvisTypography.bodyLight,
            color = palette.primary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = JarvisTypography.statusMono,
            color = palette.secondary
        )
    }
}

private fun hasPerm(context: Context, permission: String): Boolean {
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
