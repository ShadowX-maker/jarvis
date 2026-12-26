package com.jarvis.assistant.context.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.jarvis.assistant.context.data.local.ContextDatabase
import com.jarvis.assistant.context.data.local.GeoFenceZoneEntity
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Native Android Geo-Fence manager using LocationManager.addProximityAlert()
 * with FLAG_UPDATE_CURRENT | FLAG_MUTABLE PendingIntents (zero Google Play Services dep).
 */
object GeofenceManager {

    const val ACTION_PROXIMITY = "com.jarvis.assistant.context.PROXIMITY_EVENT"
    const val EXTRA_ZONE_ID = "extra_zone_id"

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackgroundLocationPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        } else true

    @SuppressLint("MissingPermission")
    fun registerZone(context: Context, zone: GeoFenceZoneEntity): Boolean {
        if (!zone.isEnabled || !hasLocationPermission(context)) return false
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        val pi = buildPendingIntent(context, zone.id)
        return runCatching {
            lm.addProximityAlert(
                zone.latitude,
                zone.longitude,
                zone.radiusMeters.coerceIn(100f, 500f),
                -1L, // persist until removed or reboot
                pi
            )
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun unregisterZone(context: Context, zoneId: String) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        val pi = buildPendingIntent(context, zoneId)
        runCatching { lm.removeProximityAlert(pi) }
    }

    fun reregisterAllActive(context: Context): Int {
        if (!hasLocationPermission(context)) return 0
        val zones = ContextDatabase.getInstance(context).dao.getActiveZones()
        var count = 0
        for (z in zones) {
            if (registerZone(context, z)) count++
        }
        return count
    }

    private fun buildPendingIntent(context: Context, zoneId: String): PendingIntent {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java).apply {
            action = ACTION_PROXIMITY
            putExtra(EXTRA_ZONE_ID, zoneId)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, zoneId.hashCode(), intent, flags)
    }

    /**
     * Pure-Kotlin Haversine distance in meters (directly JVM unit-testable).
     */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}
