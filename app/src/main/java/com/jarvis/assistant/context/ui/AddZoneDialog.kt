package com.jarvis.assistant.context.ui

import android.location.Geocoder
import android.location.Location
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.context.data.local.ContextModes
import com.jarvis.assistant.context.data.local.GeoFenceZoneEntity
import com.jarvis.assistant.ui.settings.MonochromeSwitch
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Dialog to create a Geo-Fenced Zone using current GPS coordinates, Geocoder address search,
 * or manual lat/lng, radius slider (100m..500m), ENTER/EXIT transition flags, mode chip, and actions.
 */
@Composable
fun AddZoneDialog(
    onReadCurrentLocation: () -> Location?,
    onSave: (GeoFenceZoneEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var addressQuery by remember { mutableStateOf("") }
    var searchingAddr by remember { mutableStateOf(false) }
    var latText by remember { mutableStateOf("") }
    var lngText by remember { mutableStateOf("") }
    var radius by remember { mutableFloatStateOf(150f) }
    var targetMode by remember { mutableStateOf(ContextModes.STUDY) }
    var onEnter by remember { mutableStateOf(true) }
    var onExit by remember { mutableStateOf(false) }
    var enableDnd by remember { mutableStateOf(false) }
    var speakGreeting by remember { mutableStateOf(true) }
    var readUnread by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Add Geo-Fence Zone", style = JarvisTypography.titleLarge, color = palette.primary)

            ZoneInputBox(name, "Zone Name (e.g. College / Gym)") { name = it; errorMsg = null }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ZoneInputBox(addressQuery, "Search address (e.g. SVGU Vadodara)", Modifier.weight(1f)) { addressQuery = it; errorMsg = null }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.cyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .clickable {
                            val q = addressQuery.trim()
                            if (searchingAddr || q.isEmpty()) return@clickable
                            searchingAddr = true
                            scope.launch {
                                val hit = withContext(Dispatchers.IO) {
                                    runCatching {
                                        @Suppress("DEPRECATION")
                                        Geocoder(context, Locale.getDefault()).getFromLocationName(q, 1)?.firstOrNull()
                                    }.getOrNull()
                                }
                                searchingAddr = false
                                if (hit != null) {
                                    latText = "%.6f".format(hit.latitude)
                                    lngText = "%.6f".format(hit.longitude)
                                    if (name.isBlank()) name = q.take(36)
                                    errorMsg = null
                                } else {
                                    errorMsg = "Address not found. Try a broader query or use GPS."
                                }
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(if (searchingAddr) "..." else "Find", style = JarvisTypography.labelMedium, color = palette.cyan)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ZoneInputBox(latText, "Latitude", Modifier.weight(1f)) { latText = it; errorMsg = null }
                ZoneInputBox(lngText, "Longitude", Modifier.weight(1f)) { lngText = it; errorMsg = null }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accentContainer)
                    .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable {
                        val loc = onReadCurrentLocation()
                        if (loc != null) {
                            latText = "%.6f".format(loc.latitude)
                            lngText = "%.6f".format(loc.longitude)
                            errorMsg = null
                        } else {
                            errorMsg = "No cached GPS fix. Grant Location permission or enter lat/lng."
                        }
                    }
                    .padding(vertical = 9.dp)
            ) {
                Text("Use Current Location", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.cyan)
            }

            Text("RADIUS: ${radius.toInt()}m", style = JarvisTypography.statusMono, color = palette.cyan)
            Slider(
                value = radius,
                onValueChange = { radius = it },
                valueRange = 100f..500f,
                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
            )

            Text("TARGET MODE", style = JarvisTypography.statusMono, color = palette.cyan)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ContextModes.GEO_MODES.forEach { m ->
                    val sel = targetMode == m
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (sel) palette.accent else palette.background)
                            .border(1.dp, if (sel) palette.accent else palette.divider, RoundedCornerShape(14.dp))
                            .clickable { targetMode = m }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(m, style = JarvisTypography.statusMono.copy(fontSize = 10.sp), color = if (sel) Color.White else palette.secondary)
                    }
                }
            }

            DialogSwitchRow("Trigger on Enter", onEnter) { onEnter = it }
            DialogSwitchRow("Trigger on Exit (Reset Normal)", onExit) { onExit = it }
            DialogSwitchRow("Enable DND", enableDnd) { enableDnd = it }
            DialogSwitchRow("Speak / Post Greeting", speakGreeting) { speakGreeting = it }
            DialogSwitchRow("Read Unread WhatsApp Summary", readUnread) { readUnread = it }

            if (errorMsg != null) {
                Text(errorMsg.orEmpty(), style = JarvisTypography.bodySmall, color = palette.error)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 10.dp)
                ) {
                    Text("Cancel", style = JarvisTypography.labelMedium, color = palette.secondary)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accent)
                        .clickable {
                            val lat = latText.trim().toDoubleOrNull()
                            val lng = lngText.trim().toDoubleOrNull()
                            when {
                                name.isBlank() -> errorMsg = "Enter a zone name."
                                lat == null || lng == null -> errorMsg = "Enter valid latitude & longitude."
                                !onEnter && !onExit -> errorMsg = "Enable at least Enter or Exit."
                                else -> {
                                    onSave(
                                        GeoFenceZoneEntity(
                                            name = name.trim(),
                                            latitude = lat,
                                            longitude = lng,
                                            radiusMeters = radius,
                                            triggerOnEnter = onEnter,
                                            triggerOnExit = onExit,
                                            targetMode = targetMode,
                                            enableDnd = enableDnd,
                                            speakGreeting = speakGreeting,
                                            readUnreadSummary = readUnread
                                        )
                                    )
                                    onDismiss()
                                }
                            }
                        }
                        .padding(vertical = 10.dp)
                ) {
                    Text("Save Zone", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ZoneInputBox(
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.background)
            .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) Text(placeholder, style = JarvisTypography.bodySmall, color = palette.textMuted)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = JarvisTypography.bodySmall.copy(color = palette.primary),
            cursorBrush = SolidColor(palette.accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun DialogSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = JarvisTypography.bodySmall, color = palette.primary, modifier = Modifier.weight(1f))
        MonochromeSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
