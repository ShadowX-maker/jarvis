package com.jarvis.assistant.rides

import android.content.Context
import java.util.Locale

/**
 * Caches past Uber/Ola/Rapido fares per route locally to flag surge pricing
 * (e.g., "Abhi fare normal se ~1.4x zyada hai"). 100% offline, 0 API tokens.
 */
object RideFareBaselineStore {

    private const val PREFS_NAME = "friday_ride_fare_baselines"

    data class SurgeCheck(
        val routeKey: String,
        val currentFareInr: Double,
        val baselineFareInr: Double,
        val ratio: Double,
        val isSurge: Boolean,
        val message: String
    )

    fun normalizeRouteKey(pickup: String, drop: String): String =
        "${pickup.trim().lowercase(Locale.ROOT)}__${drop.trim().lowercase(Locale.ROOT)}"
            .replace(Regex("\\s+"), "_")

    fun recordFare(context: Context, pickup: String, drop: String, fareInr: Double) {
        if (fareInr <= 0.0) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = normalizeRouteKey(pickup, drop)
        val prev = prefs.getFloat(key, -1f)
        val updated = if (prev <= 0f) fareInr.toFloat() else (prev * 0.7f + fareInr.toFloat() * 0.3f)
        prefs.edit().putFloat(key, updated).apply()
    }

    fun evaluateSurge(context: Context, pickup: String, drop: String, currentFareInr: Double): SurgeCheck {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = normalizeRouteKey(pickup, drop)
        val baseline = prefs.getFloat(key, -1f).toDouble()
        return evaluateSurgeMath(key, currentFareInr, baseline)
    }

    fun evaluateSurgeMath(routeKey: String, currentFareInr: Double, baselineFareInr: Double): SurgeCheck {
        if (baselineFareInr <= 0.0 || currentFareInr <= 0.0) {
            return SurgeCheck(routeKey, currentFareInr, 0.0, 1.0, false, "First ride baseline recorded for this route.")
        }
        val ratio = currentFareInr / baselineFareInr
        val isSurge = ratio >= 1.25
        val msg = if (isSurge) {
            "Surge alert: abhi fare normal se ~${String.format(Locale.US, "%.1f", ratio)}x zyada hai (normal ~₹${baselineFareInr.toInt()})."
        } else {
            "Normal fare range (~₹${baselineFareInr.toInt()} baseline)."
        }
        return SurgeCheck(routeKey, currentFareInr, baselineFareInr, ratio, isSurge, msg)
    }
}
