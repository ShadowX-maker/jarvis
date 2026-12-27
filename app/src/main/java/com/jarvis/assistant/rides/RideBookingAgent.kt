package com.jarvis.assistant.rides

import android.content.Context
import android.location.Geocoder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.agents.SubAgent
import com.jarvis.assistant.context.data.local.ContextDatabase
import com.jarvis.assistant.core.AgentResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Smart Ride Booking Agent for Uber, Ola, and Rapido.
 * Resolves saved zones ("Home", "College / SVGU") or Geocoder coordinates, prepares
 * pre-filled deep links, optionally reads visible fares, and strictly STOPS before
 * final booking/payment confirmation.
 */
class RideBookingAgent(context: Context) : SubAgent<RideBookingAgent.RideRequest, RideBookingAgent.RideOutcome> {

    private val appContext = context.applicationContext

    override val name: String = "RideBookingAgent"

    data class RideRequest(
        val provider: String = "auto_best",
        val pickup: String = "my_location",
        val destination: String,
        val comparePrices: Boolean = false
    )

    data class RideOutcome(
        val providerUsed: RideProvider,
        val launched: Boolean,
        val deepLink: String,
        val destinationLabel: String,
        val estimates: List<RideEstimate>,
        val message: String
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("ok", true)
            addProperty("provider", providerUsed.displayName)
            addProperty("launched", launched)
            addProperty("destination", destinationLabel)
            addProperty("deep_link", deepLink)
            addProperty("safety_note", "Stopped before final booking/payment. Confirm inside the app.")
            addProperty("message", message)
            val arr = JsonArray()
            estimates.forEach { est ->
                arr.add(JsonObject().apply {
                    addProperty("provider", est.provider.displayName)
                    addProperty("vehicle", est.vehicleType)
                    if (est.estimatedFareInr != null) addProperty("fare_inr", est.estimatedFareInr)
                    if (est.etaMinutes != null) addProperty("eta_min", est.etaMinutes)
                    addProperty("deep_link", est.deepLinkUri)
                })
            }
            add("estimates", arr)
        }
    }

    override suspend fun execute(request: RideRequest): AgentResult<RideOutcome> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        if (request.destination.isBlank()) {
            return@withContext AgentResult.Failure("missing_destination", "Please tell me where you want to go, Boss.", false)
        }

        val reqProvider = RideProvider.fromRaw(request.provider)
        val dropLoc = resolveLocation(request.destination)
        val pickupLoc = if (request.pickup.isBlank() || request.pickup.equals("my_location", true) || request.pickup.equals("current", true)) {
            null
        } else {
            resolveLocation(request.pickup)
        }

        val installed = RideFareComparisonHelper.installedProviders(appContext)
        val chosen = when {
            reqProvider != RideProvider.AUTO_BEST -> reqProvider
            installed.isNotEmpty() -> installed.first()
            else -> RideProvider.UBER
        }

        val (launched, deepLink) = RideDeepLinkBuilder.launchRideApp(appContext, chosen, dropLoc, pickupLoc)
        val estimates = if (request.comparePrices) {
            val onScreen = if (launched) RideFareComparisonHelper.inspectCurrentScreenFares(chosen, deepLink) else emptyList()
            if (onScreen.isNotEmpty()) onScreen
            else installed.map { p ->
                RideEstimate(
                    provider = p,
                    vehicleType = "Check in app",
                    estimatedFareInr = null,
                    etaMinutes = null,
                    deepLinkUri = RideDeepLinkBuilder.buildDeepLinkUri(p, dropLoc, pickupLoc),
                    notes = "Deep link prepared"
                )
            }
        } else {
            listOf(
                RideEstimate(
                    provider = chosen,
                    vehicleType = "Ready",
                    estimatedFareInr = null,
                    etaMinutes = null,
                    deepLinkUri = deepLink
                )
            )
        }

        val summary = if (launched) {
            "${chosen.displayName} opened with destination \"${dropLoc.label}\". Stopped before booking/payment — review & confirm, Boss."
        } else {
            "${chosen.displayName} isn't installed locally; opened fallback link for \"${dropLoc.label}\"."
        }

        AgentResult.Success(
            RideOutcome(
                providerUsed = chosen,
                launched = launched,
                deepLink = deepLink,
                destinationLabel = dropLoc.label,
                estimates = estimates,
                message = summary
            ),
            latencyMs = System.currentTimeMillis() - t0,
            source = chosen.displayName
        )
    }

    private fun resolveLocation(query: String): RideLocation {
        val clean = query.trim()
        // 1. Check saved Geofence zones (Home, College / SVGU, Gym)
        val zone = runCatching {
            ContextDatabase.getInstance(appContext).dao.getActiveZones()
                .firstOrNull { z -> z.name.contains(clean, ignoreCase = true) || clean.contains(z.name, ignoreCase = true) }
        }.getOrNull()
        if (zone != null) {
            return RideLocation(zone.name, zone.latitude, zone.longitude, zone.name)
        }

        // 2. Geocode via Android Geocoder (no API key needed)
        val geo = runCatching {
            @Suppress("DEPRECATION")
            Geocoder(appContext, Locale.getDefault()).getFromLocationName(clean, 1)?.firstOrNull()
        }.getOrNull()
        return if (geo != null) {
            RideLocation(
                label = clean,
                latitude = geo.latitude,
                longitude = geo.longitude,
                address = geo.getAddressLine(0).orEmpty()
            )
        } else {
            RideLocation(label = clean)
        }
    }
}
