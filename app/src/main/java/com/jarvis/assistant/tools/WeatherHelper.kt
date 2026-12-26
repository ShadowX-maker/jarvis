package com.jarvis.assistant.tools

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Lightweight cached live weather & city lookup (Open-Meteo, zero API key required)
 * for Home Dashboard (Screen 11). Never invents fake city or temperature values.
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

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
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
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val obj = JsonParser.parseString(body).asJsonObject
                obj.getAsJsonObject("current")?.get("temperature_2m")?.asDouble?.toInt()
            }
        }.getOrNull()

        val aqi = runCatching {
            val url = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=us_aqi"
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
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
}
