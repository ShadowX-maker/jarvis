package com.jarvis.assistant.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Fetches live local or city weather via Open-Meteo (free, no API key required),
 * and provides a lightweight cached WeatherSnapshot + AQI lookup for HomeScreen.
 */
object WeatherHelper {

    data class WeatherSnapshot(
        val cityLabel: String,
        val tempC: Int?,
        val aqi: Int?,
        val ok: Boolean
    )

    private const val PREFS_NAME = "jarvis_weather_cache"
    private const val KEY_CITY = "city"
    private const val KEY_TEMP = "temp"
    private const val KEY_AQI = "aqi"
    private const val KEY_TIME = "updated_ms"
    private const val CACHE_TTL_MS = 30 * 60_000L

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    fun getCached(context: Context): WeatherSnapshot? {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val city = sp.getString(KEY_CITY, "").orEmpty()
        val hasTemp = sp.contains(KEY_TEMP)
        if (city.isBlank() && !hasTemp) return null
        return WeatherSnapshot(
            cityLabel = city,
            tempC = if (hasTemp) sp.getInt(KEY_TEMP, 0) else null,
            aqi = if (sp.contains(KEY_AQI)) sp.getInt(KEY_AQI, 0) else null,
            ok = hasTemp
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchLiveIfStale(context: Context, force: Boolean = false): WeatherSnapshot? = withContext(Dispatchers.IO) {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updatedMs = sp.getLong(KEY_TIME, 0L)
        if (!force && System.currentTimeMillis() - updatedMs < CACHE_TTL_MS) {
            return@withContext getCached(context)
        }

        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return@withContext getCached(context)

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc = runCatching {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
                .maxByOrNull { it.time }
        }.getOrNull() ?: return@withContext getCached(context)

        val lat = loc.latitude
        val lon = loc.longitude

        val city = runCatching {
            @Suppress("DEPRECATION")
            val list = Geocoder(context, Locale.US).getFromLocation(lat, lon, 1)
            val addr = list?.firstOrNull()
            listOfNotNull(addr?.locality ?: addr?.subAdminArea, addr?.countryName).joinToString(", ")
        }.getOrDefault("").ifBlank { "Current Location" }

        val tempC = runCatching {
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m"
            val req = Request.Builder().url(url).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val obj = JsonParser.parseString(body).asJsonObject
                obj.getAsJsonObject("current")?.get("temperature_2m")?.asDouble?.toInt()
            }
        }.getOrNull()

        val aqi = runCatching {
            val url = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=us_aqi"
            val req = Request.Builder().url(url).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val obj = JsonParser.parseString(body).asJsonObject
                obj.getAsJsonObject("current")?.get("us_aqi")?.asInt
            }
        }.getOrNull()

        val editor = sp.edit()
            .putString(KEY_CITY, city)
            .putLong(KEY_TIME, System.currentTimeMillis())
        if (tempC != null) editor.putInt(KEY_TEMP, tempC)
        if (aqi != null) editor.putInt(KEY_AQI, aqi)
        editor.apply()

        WeatherSnapshot(cityLabel = city, tempC = tempC, aqi = aqi, ok = tempC != null)
    }

    fun getWeather(context: Context, city: String?): JsonObject {
        val requestedCity = city?.trim().orEmpty()
        val coords = if (requestedCity.isNotEmpty()) {
            geocodeCity(requestedCity)
                ?: return fail("city_not_found", "Could not find coordinates for '$requestedCity'.")
        } else {
            resolveDeviceLocation(context)
                ?: return fail(
                    "location_unavailable",
                    "Location permission was denied or unavailable. Ask the user which city to check."
                )
        }

        val (lat, lon, label) = coords
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m"

        return runCatching {
            val req = Request.Builder().url(url).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return fail("weather_http_${resp.code}", "Weather service returned HTTP ${resp.code}.")
                }
                val body = resp.body?.string().orEmpty()
                val current = JsonParser.parseString(body).asJsonObject
                    .getAsJsonObject("current")
                    ?: return fail("weather_parse_error", "Weather response missing current conditions.")

                val temp = current.get("temperature_2m")?.asDouble ?: Double.NaN
                val feels = current.get("apparent_temperature")?.asDouble ?: temp
                val humidity = current.get("relative_humidity_2m")?.asInt ?: -1
                val wind = current.get("wind_speed_10m")?.asDouble ?: 0.0
                val code = current.get("weather_code")?.asInt ?: -1
                val condition = describeWmoCode(code)

                val msg = buildString {
                    append("$label: $condition")
                    if (!temp.isNaN()) append(", ${String.format(Locale.US, "%.1f", temp)}°C")
                    if (!feels.isNaN()) append(" (feels like ${String.format(Locale.US, "%.1f", feels)}°C)")
                    if (humidity >= 0) append(", humidity $humidity%")
                    append(", wind ${String.format(Locale.US, "%.0f", wind)} km/h")
                }

                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("location", label)
                    addProperty("condition", condition)
                    if (!temp.isNaN()) addProperty("temp_c", temp)
                    if (!feels.isNaN()) addProperty("feels_like_c", feels)
                    if (humidity >= 0) addProperty("humidity_percent", humidity)
                    addProperty("wind_kmh", wind)
                    addProperty("message", msg)
                }
            }
        }.getOrElse { err ->
            fail("weather_error", err.message ?: "Could not reach weather service.")
        }
    }

    private fun geocodeCity(city: String): Triple<Double, Double, String>? {
        val url = "https://geocoding-api.open-meteo.com/v1/search" +
            "?name=${Uri.encode(city)}&count=1&language=en&format=json"
        return runCatching {
            val req = Request.Builder().url(url).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                val results = JsonParser.parseString(body).asJsonObject
                    .getAsJsonArray("results") ?: return null
                if (results.size() == 0) return null
                val item = results[0].asJsonObject
                val lat = item.get("latitude").asDouble
                val lon = item.get("longitude").asDouble
                val name = item.get("name")?.asString ?: city
                val country = item.get("country")?.asString.orEmpty()
                val label = if (country.isNotBlank()) "$name, $country" else name
                Triple(lat, lon, label)
            }
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun resolveDeviceLocation(context: Context): Triple<Double, Double, String>? {
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCoarse) {
            val granted = runBlocking {
                PermissionProxyActivity.ensurePermissions(
                    context,
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
                )
            }
            if (!granted) return null
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (best == null || loc.time > best.time) {
                best = loc
            }
        }
        val chosen = best ?: return null
        return Triple(chosen.latitude, chosen.longitude, "Current location")
    }

    internal fun describeWmoCode(code: Int): String = when (code) {
        0 -> "Clear sky"
        1 -> "Mainly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Drizzle"
        56, 57 -> "Freezing drizzle"
        61, 63, 65 -> "Rain"
        66, 67 -> "Freezing rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "Unknown"
    }

    private fun fail(error: String, hint: String): JsonObject {
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", error)
            addProperty("hint", hint)
        }
    }
}
