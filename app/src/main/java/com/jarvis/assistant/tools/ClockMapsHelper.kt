package com.jarvis.assistant.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.provider.AlarmClock
import androidx.core.content.ContextCompat
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.runBlocking
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Native Clock & Google Maps Control Module for F.R.I.D.A.Y. v3.9.
 * Uses Android AlarmClock intents, live device TimeZone-aware clock lookup,
 * Google Maps navigation/search URIs, and LocationManager + Geocoder with zero new Gradle dependencies.
 * Never fabricates street names, coordinates, distances, or live ETAs.
 */
object ClockMapsHelper {

    private const val MAPS_PACKAGE = "com.google.android.apps.maps"

    fun getCurrentTime(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): JsonObject {
        val date = Date(nowMs)
        val time12h = SimpleDateFormat("h:mm a", Locale.US).apply { this.timeZone = timeZone }.format(date)
        val time24h = SimpleDateFormat("HH:mm", Locale.US).apply { this.timeZone = timeZone }.format(date)
        val dateText = SimpleDateFormat("MMM d, yyyy", Locale.US).apply { this.timeZone = timeZone }.format(date)
        val dayOfWeek = SimpleDateFormat("EEEE", Locale.US).apply { this.timeZone = timeZone }.format(date)
        val tzShort = resolveShortTimezoneName(timeZone, date)
        val utcOffset = formatUtcOffset(timeZone.getOffset(nowMs))

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("action", "GET_CURRENT_TIME")
            addProperty("time_12h", time12h)
            addProperty("time_24h", time24h)
            addProperty("date", dateText)
            addProperty("day_of_week", dayOfWeek)
            addProperty("timezone_id", timeZone.id)
            addProperty("timezone_name", tzShort)
            addProperty("utc_offset", utcOffset)
            addProperty("unix_ms", nowMs)
            addProperty(
                "message",
                "Live time is $time12h $tzShort ($time24h, $dayOfWeek, $dateText, ${timeZone.id}, $utcOffset)."
            )
        }
    }

    fun formatSessionStartTimestamp(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val date = Date(nowMs)
        val base = SimpleDateFormat("EEEE, MMM d, yyyy, h:mm a", Locale.US).apply {
            this.timeZone = timeZone
        }.format(date)
        val tzShort = resolveShortTimezoneName(timeZone, date)
        val utcOffset = formatUtcOffset(timeZone.getOffset(nowMs))
        return "$base $tzShort (${timeZone.id}, $utcOffset)"
    }

    fun formatTimezoneSummary(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val date = Date(nowMs)
        val tzShort = resolveShortTimezoneName(timeZone, date)
        val utcOffset = formatUtcOffset(timeZone.getOffset(nowMs))
        return "$tzShort (${timeZone.id}, $utcOffset)"
    }

    private fun resolveShortTimezoneName(timeZone: TimeZone, date: Date): String {
        return when (timeZone.id) {
            "Asia/Kolkata", "Asia/Calcutta" -> "IST"
            else -> timeZone.getDisplayName(timeZone.inDaylightTime(date), TimeZone.SHORT, Locale.US)
        }
    }

    internal fun formatUtcOffset(offsetMs: Int): String {
        val sign = if (offsetMs >= 0) "+" else "-"
        val totalMinutes = kotlin.math.abs(offsetMs) / 60_000
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return String.format(Locale.US, "UTC%s%02d:%02d", sign, hours, minutes)
    }

    fun setAlarm(
        context: Context,
        hour: Int,
        minute: Int,
        label: String? = null,
        rawDays: List<String> = emptyList(),
        vibrate: Boolean = true,
        skipUi: Boolean = true
    ): JsonObject {
        if (hour !in 0..23 || minute !in 0..59) {
            return fail("invalid_time", "Hour must be 0..23 and minute 0..59.")
        }
        val dayCodes = parseAlarmDays(rawDays)
        val normalizedDayLabels = normalizeDayLabels(rawDays)
        val cleanLabel = label?.trim()?.takeIf { it.isNotEmpty() }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_VIBRATE, vibrate)
            putExtra(AlarmClock.EXTRA_SKIP_UI, skipUi)
            if (cleanLabel != null) {
                putExtra(AlarmClock.EXTRA_MESSAGE, cleanLabel)
            }
            if (dayCodes.isNotEmpty()) {
                putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, dayCodes)
            }
        }

        val time24h = String.format(Locale.US, "%02d:%02d", hour, minute)
        return runCatching {
            context.startActivity(intent)
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("action", "SET_ALARM")
                addProperty("time_24h", time24h)
                if (cleanLabel != null) addProperty("label", cleanLabel)
                addProperty("vibrate", vibrate)
                addProperty("skip_ui", skipUi)
                if (normalizedDayLabels.isNotEmpty()) {
                    val daysArr = JsonArray()
                    normalizedDayLabels.forEach { daysArr.add(it) }
                    add("days", daysArr)
                }
                val repeatText = if (normalizedDayLabels.isNotEmpty()) {
                    " (${normalizedDayLabels.joinToString(", ")})"
                } else {
                    ""
                }
                val labelText = if (cleanLabel != null) " for '$cleanLabel'" else ""
                addProperty("message", "Alarm set for $time24h$repeatText$labelText.")
            }
        }.getOrElse { err ->
            fail("alarm_failed", err.message ?: "Could not set alarm in Clock app.")
        }
    }

    fun deleteAlarm(
        context: Context,
        hour: Int? = null,
        minute: Int? = null,
        label: String? = null,
        deleteAll: Boolean = false,
        userConfirmed: Boolean = false
    ): JsonObject {
        if (deleteAll && !userConfirmed) {
            return fail(
                "needs_confirmation",
                "Ask Boss for quick verbal confirmation before deleting or clearing all alarms, then retry with user_confirmed=true."
            )
        }

        if (deleteAll) {
            val showIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(showIntent)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("action", "DELETE_ALARM")
                    addProperty("delete_all", true)
                    addProperty(
                        "message",
                        "Opened the Clock app alarms list. Android prevents apps from silently deleting all alarms in the background—please toggle or delete them there."
                    )
                }
            }.getOrElse { err ->
                fail("alarm_open_failed", err.message ?: "Could not open Clock alarms list.")
            }
        }

        return dismissAlarm(context, hour, minute, label, actionName = "DELETE_ALARM")
    }

    fun snoozeAlarm(context: Context): JsonObject {
        val intent = Intent(AlarmClock.ACTION_SNOOZE_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        return runCatching {
            context.startActivity(intent)
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("action", "SNOOZE_ALARM")
                addProperty("message", "Snooze request sent to Clock app.")
            }
        }.getOrElse { err ->
            fail("snooze_failed", err.message ?: "Could not snooze active alarm.")
        }
    }

    fun dismissAlarm(
        context: Context,
        hour: Int? = null,
        minute: Int? = null,
        label: String? = null,
        actionName: String = "DISMISS_ALARM"
    ): JsonObject {
        val cleanLabel = label?.trim()?.takeIf { it.isNotEmpty() }
        if (hour != null && hour !in 0..23) {
            return fail("invalid_time", "Hour must be 0..23.")
        }
        if (minute != null && minute !in 0..59) {
            return fail("invalid_time", "Minute must be 0..59.")
        }

        val intent = Intent(AlarmClock.ACTION_DISMISS_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            when {
                hour != null -> {
                    putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_TIME)
                    putExtra(AlarmClock.EXTRA_HOUR, hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, minute ?: 0)
                }
                cleanLabel != null -> {
                    putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_LABEL)
                    putExtra(AlarmClock.EXTRA_MESSAGE, cleanLabel)
                }
                else -> {
                    putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_NEXT)
                }
            }
        }

        return runCatching {
            context.startActivity(intent)
            val target = when {
                hour != null -> String.format(Locale.US, "%02d:%02d alarm", hour, minute ?: 0)
                cleanLabel != null -> "'$cleanLabel' alarm"
                else -> "next/active alarm"
            }
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("action", actionName)
                addProperty("message", "Sent dismiss/cancel request for $target to Clock app.")
            }
        }.getOrElse {
            // Fallback to opening Clock alarms list cleanly when device Clock ignores ACTION_DISMISS_ALARM.
            val showIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(showIntent)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("action", actionName)
                    addProperty("opened_clock_list", true)
                    addProperty("message", "Opened Clock alarms so you can toggle or delete it directly.")
                }
            }.getOrElse { err ->
                fail("dismiss_failed", err.message ?: "Could not dismiss or open Clock alarms.")
            }
        }
    }

    fun openMapsDirections(
        context: Context,
        origin: String?,
        destination: String,
        travelMode: String? = "driving",
        avoidTolls: Boolean = false,
        avoidHighways: Boolean = false,
        startNavigation: Boolean = true
    ): JsonObject {
        val cleanDest = destination.trim()
        if (cleanDest.isEmpty()) {
            return fail("invalid_arg", "destination is required to open Google Maps directions.")
        }
        val cleanOrigin = origin?.trim()?.takeIf { it.isNotEmpty() } ?: "current_location"
        val normalizedMode = normalizeTravelMode(travelMode)
        val isCurrentOrigin = isCurrentLocationToken(cleanOrigin)

        val webUrl = buildDirectionsUrl(
            origin = cleanOrigin,
            destination = cleanDest,
            travelMode = normalizedMode,
            avoidTolls = avoidTolls,
            avoidHighways = avoidHighways,
            startNavigation = startNavigation
        )

        val primaryUriString = if (startNavigation && isCurrentOrigin && normalizedMode != "transit") {
            buildNavigationUri(
                destination = cleanDest,
                travelMode = normalizedMode,
                avoidTolls = avoidTolls,
                avoidHighways = avoidHighways
            )
        } else {
            webUrl
        }

        val launchedViaMaps = runCatching {
            val mapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse(primaryUriString)).apply {
                setPackage(MAPS_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(mapsIntent)
        }.isSuccess

        if (!launchedViaMaps) {
            val fallbackStarted = runCatching {
                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browserIntent)
            }.isSuccess
            if (!fallbackStarted) {
                return fail("maps_failed", "Could not open Google Maps or a browser for directions.")
            }
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("action", "OPEN_MAPS_DIRECTIONS")
            addProperty("origin", cleanOrigin)
            addProperty("destination", cleanDest)
            addProperty("travel_mode", normalizedMode)
            addProperty("avoid_tolls", avoidTolls)
            addProperty("avoid_highways", avoidHighways)
            addProperty("start_navigation", startNavigation)
            addProperty("launched_maps_app", launchedViaMaps)
            addProperty(
                "message",
                "Opened directions to $cleanDest ($normalizedMode). Live traffic and ETA are visible inside Google Maps."
            )
        }
    }

    fun searchMapsPlace(context: Context, query: String): JsonObject {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return fail("invalid_arg", "search_query is required to search Google Maps.")
        }

        val geoUri = buildGeoSearchUri(cleanQuery)
        val webUrl = buildSearchPlaceUrl(cleanQuery)

        val launchedViaMaps = runCatching {
            val mapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse(geoUri)).apply {
                setPackage(MAPS_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(mapsIntent)
        }.isSuccess

        if (!launchedViaMaps) {
            val fallbackStarted = runCatching {
                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browserIntent)
            }.isSuccess
            if (!fallbackStarted) {
                return fail("maps_search_failed", "Could not open Google Maps for place search.")
            }
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("action", "SEARCH_MAPS_PLACE")
            addProperty("search_query", cleanQuery)
            addProperty("launched_maps_app", launchedViaMaps)
            addProperty(
                "message",
                "Opened Google Maps search for '$cleanQuery'. Check live distance, ratings, and open hours inside Maps."
            )
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun getCurrentLocation(context: Context): JsonObject {
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasCoarse && !hasFine) {
            runBlocking {
                PermissionProxyActivity.ensurePermissions(
                    context,
                    arrayOf(
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    )
                )
            }
            val grantedAfter = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            if (!grantedAfter) {
                return fail(
                    "permission_denied",
                    "Location permission was denied. Tell Boss honestly you cannot see their live location without permission."
                )
            }
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        val chosen = best ?: return fail(
            "location_unavailable",
            "No recent GPS/network location fix is cached. Ask Boss to turn on Location or open Google Maps—do NOT guess the street or city."
        )

        var areaSummary: String? = null
        var city: String? = null
        var state: String? = null
        var landmark: String? = null
        if (Geocoder.isPresent()) {
            runCatching {
                val geocoder = Geocoder(context, Locale.getDefault())
                val addresses = geocoder.getFromLocation(chosen.latitude, chosen.longitude, 1)
                val addr = addresses?.firstOrNull()
                if (addr != null) {
                    landmark = addr.subLocality?.takeIf { it.isNotBlank() }
                        ?: addr.thoroughfare?.takeIf { it.isNotBlank() }
                        ?: addr.featureName?.takeIf { it.isNotBlank() }
                    city = addr.locality?.takeIf { it.isNotBlank() }
                        ?: addr.subAdminArea?.takeIf { it.isNotBlank() }
                    state = addr.adminArea?.takeIf { it.isNotBlank() }
                    areaSummary = formatAreaSummary(landmark, city, state, addr.countryName)
                }
            }
        }

        val latRounded = String.format(Locale.US, "%.5f", chosen.latitude)
        val lonRounded = String.format(Locale.US, "%.5f", chosen.longitude)
        val message = if (!areaSummary.isNullOrBlank()) {
            "Current approximate location: $areaSummary (via ${chosen.provider}, accuracy ~${chosen.accuracy.toInt()}m)."
        } else {
            "Location fix available ($latRounded, $lonRounded via ${chosen.provider}), but reverse-geocoded street/area name is unavailable right now."
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("action", "GET_CURRENT_LOCATION")
            addProperty("latitude", chosen.latitude)
            addProperty("longitude", chosen.longitude)
            addProperty("provider", chosen.provider ?: "unknown")
            addProperty("accuracy_meters", chosen.accuracy.toInt())
            if (!areaSummary.isNullOrBlank()) addProperty("area_summary", areaSummary)
            if (!landmark.isNullOrBlank()) addProperty("landmark", landmark)
            if (!city.isNullOrBlank()) addProperty("city", city)
            if (!state.isNullOrBlank()) addProperty("state", state)
            addProperty("message", message)
        }
    }

    // ---- Pure Kotlin helpers (directly JUnit-testable without Android runtime) ----

    internal fun parseAlarmDays(rawDays: List<String>): ArrayList<Int> {
        val result = ArrayList<Int>()
        for (raw in rawDays) {
            val code = when (raw.trim().uppercase(Locale.US).take(3)) {
                "MON" -> Calendar.MONDAY
                "TUE" -> Calendar.TUESDAY
                "WED" -> Calendar.WEDNESDAY
                "THU" -> Calendar.THURSDAY
                "FRI" -> Calendar.FRIDAY
                "SAT" -> Calendar.SATURDAY
                "SUN" -> Calendar.SUNDAY
                else -> null
            }
            if (code != null && code !in result) {
                result.add(code)
            }
        }
        return result
    }

    internal fun normalizeDayLabels(rawDays: List<String>): List<String> {
        val result = ArrayList<String>()
        for (raw in rawDays) {
            val token = raw.trim().uppercase(Locale.US).take(3)
            val valid = when (token) {
                "MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN" -> token
                else -> null
            }
            if (valid != null && valid !in result) {
                result.add(valid)
            }
        }
        return result
    }

    internal fun normalizeTravelMode(rawMode: String?): String {
        return when (rawMode?.trim()?.lowercase(Locale.US)?.replace('-', '_')) {
            "two_wheeler", "bike", "scooter", "motorcycle" -> "two_wheeler"
            "walking", "walk", "foot" -> "walking"
            "transit", "bus", "train", "metro", "public_transport" -> "transit"
            else -> "driving"
        }
    }

    internal fun isCurrentLocationToken(origin: String?): Boolean {
        val clean = origin?.trim()?.lowercase(Locale.US).orEmpty()
        return clean.isEmpty() ||
            clean == "current_location" ||
            clean == "my location" ||
            clean == "current location" ||
            clean == "here"
    }

    internal fun buildNavigationUri(
        destination: String,
        travelMode: String?,
        avoidTolls: Boolean = false,
        avoidHighways: Boolean = false
    ): String {
        val modeCode = when (normalizeTravelMode(travelMode)) {
            "two_wheeler" -> "l"
            "walking" -> "w"
            "transit" -> "r"
            else -> "d"
        }
        val avoid = buildString {
            if (avoidTolls) append('t')
            if (avoidHighways) append('h')
        }
        val encodedDest = urlEncode(destination.trim())
        return buildString {
            append("google.navigation:q=").append(encodedDest)
            append("&mode=").append(modeCode)
            if (avoid.isNotEmpty()) {
                append("&avoid=").append(avoid)
            }
        }
    }

    internal fun buildDirectionsUrl(
        origin: String?,
        destination: String,
        travelMode: String?,
        avoidTolls: Boolean = false,
        avoidHighways: Boolean = false,
        startNavigation: Boolean = true
    ): String {
        val normalized = normalizeTravelMode(travelMode)
        val urlMode = if (normalized == "two_wheeler") "two-wheeler" else normalized
        return buildString {
            append("https://www.google.com/maps/dir/?api=1")
            if (!isCurrentLocationToken(origin)) {
                append("&origin=").append(urlEncode(origin!!.trim()))
            }
            append("&destination=").append(urlEncode(destination.trim()))
            append("&travelmode=").append(urlMode)
            val avoidParams = mutableListOf<String>()
            if (avoidTolls) avoidParams.add("tolls")
            if (avoidHighways) avoidParams.add("highways")
            if (avoidParams.isNotEmpty()) {
                append("&avoid=").append(avoidParams.joinToString(","))
            }
            if (startNavigation) {
                append("&dir_action=navigate")
            }
        }
    }

    internal fun buildGeoSearchUri(query: String): String {
        return "geo:0,0?q=${urlEncode(query.trim())}"
    }

    internal fun buildSearchPlaceUrl(query: String): String {
        return "https://www.google.com/maps/search/?api=1&query=${urlEncode(query.trim())}"
    }

    internal fun formatAreaSummary(
        landmark: String?,
        city: String?,
        state: String?,
        country: String?
    ): String {
        val parts = LinkedHashSet<String>()
        listOf(landmark, city, state, country).forEach { raw ->
            val clean = raw?.trim().orEmpty()
            if (clean.isNotEmpty()) {
                parts.add(clean)
            }
        }
        return parts.joinToString(", ")
    }

    private fun urlEncode(value: String): String {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }

    private fun fail(error: String, hint: String): JsonObject {
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", error)
            addProperty("hint", hint)
        }
    }
}
