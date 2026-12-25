package com.jarvis.assistant.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisContactStore
import kotlinx.coroutines.runBlocking
import java.util.Locale

/**
 * Direct system/app tools that bypass UI tapping whenever possible.
 */
class DirectTools(
    private val context: Context,
    private val contactStore: JarvisContactStore = JarvisContactStore(context)
) {

    private val calledContacts = HashSet<String>()

    fun openApp(appName: String): JsonObject {
        val query = appName.trim()
        if (query.isEmpty()) return fail("invalid_arg", "app_name is required.")
        if (BlockedApps.isBlockedAppOrPackage(null, query)) {
            return fail("blocked_app", "Opening banking, payment, wallet, or password apps is blocked.")
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val candidates = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)

        val matched = candidates.firstOrNull { ri ->
            val label = ri.loadLabel(pm)?.toString().orEmpty()
            label.equals(query, ignoreCase = true)
        } ?: candidates.firstOrNull { ri ->
            val label = ri.loadLabel(pm)?.toString().orEmpty()
            label.contains(query, ignoreCase = true)
        } ?: return fail("app_not_found", "No launcher app matching '$query'.")

        val pkg = matched.activityInfo.packageName
        if (BlockedApps.isBlockedAppOrPackage(pkg, matched.loadLabel(pm)?.toString())) {
            return fail("blocked_app", "Sensitive financial or credential app is blocked.")
        }

        val launch = pm.getLaunchIntentForPackage(pkg)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return fail("launch_failed", "App '$query' has no launch intent.")

        return runCatching {
            context.startActivity(launch)
            ok("Opened ${matched.loadLabel(pm)}", mapOf("package" to pkg))
        }.getOrElse {
            fail("launch_failed", it.message ?: "Failed to launch app.")
        }
    }

    fun openUrl(url: String): JsonObject {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return fail("invalid_arg", "url is required.")
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            ok("Opened URL", mapOf("url" to normalized))
        }.getOrElse {
            fail("open_url_failed", it.message ?: "Could not open URL.")
        }
    }

    fun mediaControl(action: String): JsonObject {
        val keyCode = when (action.lowercase().trim()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "play_pause", "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> return fail("invalid_action", "Unknown media action: $action")
        }
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val eventTime = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
        return ok("Media $action sent")
    }

    fun setVolume(percent: Int?, direction: String?): JsonObject {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = AudioManager.STREAM_MUSIC
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)

        when {
            percent != null -> {
                val clamped = percent.coerceIn(0, 100)
                val target = ((clamped / 100f) * max).toInt().coerceIn(0, max)
                am.setStreamVolume(stream, target, 0)
            }
            direction.equals("up", ignoreCase = true) -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, 0)
            }
            direction.equals("down", ignoreCase = true) -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, 0)
            }
            direction.equals("mute", ignoreCase = true) -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
            }
            direction.equals("unmute", ignoreCase = true) -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
            }
            else -> return fail("invalid_arg", "Provide percent or direction (up/down/mute/unmute).")
        }
        val nowPct = ((am.getStreamVolume(stream).toFloat() / max) * 100).toInt()
        return ok("Media volume is $nowPct%", mapOf("percent" to nowPct.toString()))
    }

    fun setFlashlight(on: Boolean): JsonObject {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return runCatching {
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return fail("no_flash", "No flashlight hardware available.")
            cm.setTorchMode(cameraId, on)
            ok(if (on) "Flashlight on" else "Flashlight off")
        }.getOrElse {
            fail("flashlight_failed", it.message ?: "Could not toggle flashlight.")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String?): JsonObject {
        if (hour !in 0..23 || minute !in 0..59) {
            return fail("invalid_time", "Hour must be 0..23 and minute 0..59.")
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            }
        }
        return runCatching {
            context.startActivity(intent)
            ok("Alarm set for %02d:%02d".format(hour, minute))
        }.getOrElse {
            fail("alarm_failed", it.message ?: "Could not set alarm.")
        }
    }

    fun setTimer(seconds: Int, label: String?): JsonObject {
        if (seconds <= 0) return fail("invalid_duration", "Timer seconds must be positive.")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            }
        }
        return runCatching {
            context.startActivity(intent)
            ok("Timer started for $seconds seconds")
        }.getOrElse {
            fail("timer_failed", it.message ?: "Could not set timer.")
        }
    }

    @SuppressLint("MissingPermission")
    fun callContact(name: String, userConfirmed: Boolean, simSlot: Int? = null): JsonObject {
        val query = name.trim()
        if (query.isEmpty()) return fail("invalid_arg", "Contact name or number is required.")

        val granted = runBlocking {
            PermissionProxyActivity.ensurePermissions(
                context,
                arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            )
        }
        if (!granted) {
            return fail("permission_denied", "Contacts or call permission was denied.")
        }

        val effectiveQuery = contactStore.resolveAlias(query)
        val matched = when (val lookup = resolveContactLookup(effectiveQuery)) {
            is ContactLookupResult.Found -> lookup.match
            is ContactLookupResult.Ambiguous -> return ambiguousContactError(query, lookup.matches)
            ContactLookupResult.NotFound -> effectiveQuery.takeIf { looksLikePhoneNumber(it) }
                ?.let { ContactMatch(query, it) }
                ?: return fail("contact_not_found", "No contact found matching '$query'.")
        }

        val key = matched.number.filter { it.isDigit() || it == '+' }
        if (key !in calledContacts && !userConfirmed) {
            return fail(
                "needs_confirmation",
                "Ask the user to confirm calling ${matched.displayName} before passing user_confirmed=true."
            )
        }
        calledContacts.add(key)

        val hasCallPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val intent = Intent(
            if (hasCallPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL,
            Uri.parse("tel:${matched.number}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (simSlot != null && simSlot in 1..2 && hasCallPermission) {
                runCatching {
                    val tm = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                    val accounts = tm.callCapablePhoneAccounts
                    if (accounts.size >= simSlot) {
                        putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, accounts[simSlot - 1])
                    }
                }
            }
        }
        return runCatching {
            context.startActivity(intent)
            ok(
                message = "Calling ${matched.displayName}",
                extras = mapOf(
                    "resolved_name" to matched.displayName,
                    "resolved_number" to matched.number,
                    "vip" to contactStore.isVip(matched.displayName, matched.number).toString()
                )
            )
        }.getOrElse {
            fail("call_failed", it.message ?: "Could not place call.")
        }
    }

    fun getDeviceStatus(): JsonObject {
        val extras = mutableMapOf<String, String>()

        // Battery info (sticky broadcast — no permission needed)
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (batteryPct >= 0) {
            extras["battery_percent"] = batteryPct.toString()
        }
        extras["charging"] = isCharging.toString()
        extras["power_save_mode"] = pm.isPowerSaveMode.toString()
        if (tempTenths > 0) {
            extras["battery_temp_c"] = String.format(Locale.US, "%.1f", tempTenths / 10f)
        }

        // Storage info
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.totalBytes.coerceAtLeast(1L)
            val freeBytes = stat.availableBytes
            val gb = 1024.0 * 1024.0 * 1024.0
            extras["storage_free_gb"] = String.format(Locale.US, "%.1f", freeBytes / gb)
            extras["storage_total_gb"] = String.format(Locale.US, "%.1f", totalBytes / gb)
            extras["storage_used_percent"] = (((totalBytes - freeBytes) * 100.0) / totalBytes).toInt().toString()
        }

        // Volume & ringer
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val volPct = ((am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) * 100).toInt()
        extras["media_volume_percent"] = volPct.toString()
        extras["ringer_mode"] = when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else -> "normal"
        }

        // Network type
        val network = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "connected"
            }
        }.getOrDefault("unknown")
        extras["network"] = network

        val summary = buildString {
            if (batteryPct >= 0) {
                append("Battery $batteryPct%")
                if (isCharging) append(" (charging)")
            } else {
                append("Battery unavailable")
            }
            extras["storage_free_gb"]?.let { free ->
                append(", $free GB free")
            }
            append(", network $network")
            append(", volume $volPct%")
        }
        return ok(summary, extras)
    }

    fun openSettingsPanel(panel: String): JsonObject {
        val key = panel.trim().lowercase(Locale.US)
        val (primaryAction, fallbackAction) = when (key) {
            "wifi", "internet" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_INTERNET_CONNECTIVITY to Settings.ACTION_WIFI_SETTINGS
                } else {
                    Settings.ACTION_WIFI_SETTINGS to Settings.ACTION_SETTINGS
                }
            }
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS to Settings.ACTION_SETTINGS
            "sound", "volume" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_VOLUME to Settings.ACTION_SOUND_SETTINGS
                } else {
                    Settings.ACTION_SOUND_SETTINGS to Settings.ACTION_SETTINGS
                }
            }
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS to Settings.ACTION_SETTINGS
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY to Settings.ACTION_BATTERY_SAVER_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS to Settings.ACTION_SETTINGS
            "dnd" -> "android.settings.ZEN_MODE_SETTINGS" to Settings.ACTION_SOUND_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS to Settings.ACTION_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS to Settings.ACTION_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS to Settings.ACTION_SETTINGS
            "settings" -> Settings.ACTION_SETTINGS to Settings.ACTION_SETTINGS
            else -> return fail("invalid_panel", "Unknown settings panel: $panel")
        }

        val primary = Intent(primaryAction).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return runCatching {
            context.startActivity(primary)
            ok("Opened $key settings", mapOf("panel" to key))
        }.getOrElse {
            val fallback = Intent(fallbackAction).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching {
                context.startActivity(fallback)
                ok("Opened $key settings", mapOf("panel" to key))
            }.getOrElse { err ->
                fail("settings_failed", err.message ?: "Could not open $key settings.")
            }
        }
    }

    fun sendWhatsappMessage(recipient: String, message: String): JsonObject {
        val target = recipient.trim()
        val body = message.trim()
        if (target.isEmpty() || body.isEmpty()) {
            return fail("invalid_arg", "Both recipient and message are required.")
        }
        if (BlockedApps.isSensitiveTextInput(false, "", body)) {
            return fail("sensitive_content", "Refusing to draft payment card numbers in messages.")
        }

        val resolved = when (val lookup = resolveMessageContact(target)) {
            is ContactLookupResult.Found -> lookup.match.number
            is ContactLookupResult.Ambiguous -> return ambiguousContactError(target, lookup.matches)
            ContactLookupResult.NotFound ->
                return fail("contact_not_found", "Could not find a phone number for '$target'.")
        }

        val waDigits = normalizeWhatsappDigits(resolved)
        val encodedText = Uri.encode(body)
        val url = "https://wa.me/$waDigits?text=$encodedText"
        val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage("com.whatsapp")
        }
        return runCatching {
            context.startActivity(waIntent)
            ok(
                "Opened WhatsApp draft for $target. Ask the user to confirm before tapping Send.",
                mapOf("recipient" to target, "status" to "draft_opened")
            )
        }.getOrElse {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(fallback)
                ok(
                    "Opened WhatsApp draft for $target. Ask the user to confirm before tapping Send.",
                    mapOf("recipient" to target, "status" to "draft_opened")
                )
            }.getOrElse { err ->
                fail("whatsapp_failed", err.message ?: "Could not open WhatsApp draft.")
            }
        }
    }

    fun sendSms(recipient: String, message: String): JsonObject {
        val target = recipient.trim()
        val body = message.trim()
        if (target.isEmpty() || body.isEmpty()) {
            return fail("invalid_arg", "Both recipient and message are required.")
        }
        if (BlockedApps.isSensitiveTextInput(false, "", body)) {
            return fail("sensitive_content", "Refusing to draft payment card numbers in SMS.")
        }

        val resolved = when (val lookup = resolveMessageContact(target)) {
            is ContactLookupResult.Found -> lookup.match.number
            is ContactLookupResult.Ambiguous -> return ambiguousContactError(target, lookup.matches)
            ContactLookupResult.NotFound ->
                return fail("contact_not_found", "Could not find a phone number for '$target'.")
        }

        val cleanPhone = resolved.filter { it.isDigit() || it == '+' }
        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(cleanPhone)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("sms_body", body)
        }
        return runCatching {
            context.startActivity(smsIntent)
            ok(
                "Opened SMS draft for $target. Ask the user to confirm before tapping Send.",
                mapOf("recipient" to target, "status" to "draft_opened")
            )
        }.getOrElse { err ->
            fail("sms_failed", err.message ?: "Could not open SMS app.")
        }
    }

    fun playYoutube(query: String): JsonObject {
        val clean = query.trim()
        if (clean.isEmpty()) return fail("invalid_arg", "YouTube search query is required.")

        val url = "https://www.youtube.com/results?search_query=${Uri.encode(clean)}"
        val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage("com.google.android.youtube")
        }
        return runCatching {
            context.startActivity(ytIntent)
            ok("Opened YouTube search for '$clean'", mapOf("query" to clean))
        }.getOrElse {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(browserIntent)
                ok("Opened YouTube search for '$clean' in browser", mapOf("query" to clean))
            }.getOrElse { err ->
                fail("youtube_failed", err.message ?: "Could not open YouTube.")
            }
        }
    }

    fun lookupContactDetails(rawQuery: String): JsonObject {
        val query = rawQuery.trim()
        if (query.isEmpty()) return fail("invalid_arg", "Contact name, alias, or number is required.")

        val hasReadContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasReadContacts) {
            val granted = runBlocking {
                PermissionProxyActivity.ensurePermissions(
                    context,
                    arrayOf(Manifest.permission.READ_CONTACTS)
                )
            }
            if (!granted) return fail("permission_denied", "Contacts permission was denied.")
        }

        val resolvedQuery = contactStore.resolveAlias(query)
        val matched = when (val res = resolveContactLookup(resolvedQuery)) {
            is ContactLookupResult.Found -> listOf(res.match)
            is ContactLookupResult.Ambiguous -> res.matches
            ContactLookupResult.NotFound -> return fail("contact_not_found", "No contact matched '$query'.")
        }

        val arr = JsonArray()
        for (m in matched) {
            val obj = JsonObject().apply {
                addProperty("name", m.displayName)
                addProperty("number", m.number)
                addProperty("vip", contactStore.isVip(m.displayName, m.number))
            }
            lookupEmailForName(m.displayName)?.let { obj.addProperty("email", it) }
            arr.add(obj)
        }
        return JsonObject().apply {
            addProperty("ok", true)
            if (resolvedQuery != query) addProperty("resolved_alias", resolvedQuery)
            addProperty("count", matched.size)
            add("contacts", arr)
        }
    }

    fun whatsappCall(recipient: String, video: Boolean, userConfirmed: Boolean): JsonObject {
        val target = recipient.trim()
        if (target.isEmpty()) return fail("invalid_arg", "Recipient name or number is required.")
        if (!userConfirmed) {
            return fail(
                "needs_confirmation",
                "Ask the user to confirm starting a WhatsApp ${if (video) "video" else "voice"} call to $target before passing user_confirmed=true."
            )
        }
        val effective = contactStore.resolveAlias(target)
        val number = when (val lookup = resolveMessageContact(effective)) {
            is ContactLookupResult.Found -> lookup.match.number
            is ContactLookupResult.Ambiguous -> return ambiguousContactError(target, lookup.matches)
            ContactLookupResult.NotFound -> effective.takeIf { looksLikePhoneNumber(it) }
                ?: return fail("contact_not_found", "No contact matched '$target'.")
        }
        val digits = normalizeWhatsappDigits(number)
        val url = "https://api.whatsapp.com/send?phone=$digits"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.whatsapp")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val started = runCatching { context.startActivity(intent) }.isSuccess
        if (!started) {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(fallback)
                ok("Opened WhatsApp chat for $target to start the ${if (video) "video" else "voice"} call.")
            }.getOrElse {
                fail("whatsapp_failed", "WhatsApp is not installed or could not open.")
            }
        }
        return ok("Opened WhatsApp for $target. Tap the ${if (video) "video" else "voice"} call icon to dial.")
    }

    private data class ContactMatch(val displayName: String, val number: String)

    private sealed class ContactLookupResult {
        data class Found(val match: ContactMatch) : ContactLookupResult()
        data class Ambiguous(val matches: List<ContactMatch>) : ContactLookupResult()
        data object NotFound : ContactLookupResult()
    }

    private fun looksLikePhoneNumber(input: String): Boolean {
        return input.all { it.isDigit() || it in " +-()" } && input.count(Char::isDigit) >= 7
    }

    private fun resolveMessageContact(query: String): ContactLookupResult {
        val effective = contactStore.resolveAlias(query)
        if (looksLikePhoneNumber(effective)) {
            return ContactLookupResult.Found(ContactMatch(query, effective))
        }
        val hasReadContacts = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasReadContacts) {
            val granted = runBlocking {
                PermissionProxyActivity.ensurePermissions(
                    context,
                    arrayOf(Manifest.permission.READ_CONTACTS)
                )
            }
            if (!granted) return ContactLookupResult.NotFound
        }
        return resolveContactLookup(effective)
    }

    private fun normalizeWhatsappDigits(phone: String): String {
        val trimmed = phone.trim()
        val digits = trimmed.filter(Char::isDigit)
        return when {
            trimmed.startsWith("+") -> digits
            digits.length == 10 -> "91$digits"
            else -> digits
        }
    }

    private fun resolveContactLookup(query: String): ContactLookupResult {
        val matches = LinkedHashMap<String, ContactMatch>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$query%"),
            null
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0)?.trim().orEmpty()
                val number = c.getString(1)?.trim().orEmpty()
                if (name.isEmpty() || number.isEmpty()) continue
                val keyDigits = number.filter(Char::isDigit).takeLast(10).ifEmpty { number }
                if (keyDigits !in matches) {
                    matches[keyDigits] = ContactMatch(displayName = name, number = number)
                }
            }
        }

        // Fuzzy/phonetic fallback for Indian names (e.g. Aarav/Arav, Shubham/Subham, Priya/Pria).
        if (matches.isEmpty()) {
            runCatching {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                    ),
                    null,
                    null,
                    null
                )?.use { c ->
                    while (c.moveToNext() && matches.size < 10) {
                        val name = c.getString(0)?.trim().orEmpty()
                        val number = c.getString(1)?.trim().orEmpty()
                        if (name.isEmpty() || number.isEmpty()) continue
                        if (JarvisContactStore.isFuzzyMatch(query, name)) {
                            val keyDigits = number.filter(Char::isDigit).takeLast(10).ifEmpty { number }
                            if (keyDigits !in matches) {
                                matches[keyDigits] = ContactMatch(displayName = name, number = number)
                            }
                        }
                    }
                }
            }
        }

        if (matches.isEmpty()) return ContactLookupResult.NotFound
        val all = matches.values.toList()
        val exact = all.filter { it.displayName.equals(query, ignoreCase = true) }
        return when {
            exact.size == 1 -> ContactLookupResult.Found(exact.first())
            exact.size > 1 -> ContactLookupResult.Ambiguous(exact.take(5))
            all.size == 1 -> ContactLookupResult.Found(all.first())
            else -> ContactLookupResult.Ambiguous(all.take(5))
        }
    }

    private fun lookupEmailForName(displayName: String): String? {
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
                "${ContactsContract.CommonDataKinds.Email.DISPLAY_NAME} = ?",
                arrayOf(displayName),
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.trim()?.ifBlank { null } else null
            }
        }.getOrNull()
    }

    private fun ambiguousContactError(query: String, matches: List<ContactMatch>): JsonObject {
        val arr = JsonArray()
        for (m in matches) {
            val tail = m.number.filter(Char::isDigit).takeLast(4)
            arr.add(if (tail.isNotEmpty()) "${m.displayName} (ending $tail)" else m.displayName)
        }
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", "ambiguous_contact")
            add("candidates", arr)
            addProperty("hint", "Multiple contacts matched '$query'. Ask the user which one they mean.")
        }
    }

    private fun ok(message: String, extras: Map<String, String> = emptyMap()): JsonObject {
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("message", message)
            for ((k, v) in extras) addProperty(k, v)
        }
    }

    private fun fail(error: String, hint: String): JsonObject {
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", error)
            addProperty("hint", hint)
        }
    }
}
