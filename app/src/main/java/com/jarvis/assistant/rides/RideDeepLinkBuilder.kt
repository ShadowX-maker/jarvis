package com.jarvis.assistant.rides

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Builds pre-filled deep links and safe package-targeted launch intents for Uber, Ola,
 * and Rapido with Play Store / web fallbacks. Never confirms or triggers payment.
 */
object RideDeepLinkBuilder {

    fun buildDeepLinkUri(provider: RideProvider, drop: RideLocation, pickup: RideLocation? = null): String {
        val encodedLabel = Uri.encode(drop.label.ifBlank { drop.address })
        return when (provider) {
            RideProvider.UBER, RideProvider.AUTO_BEST -> {
                if (drop.latitude != null && drop.longitude != null) {
                    val pickupPart = if (pickup?.latitude != null && pickup.longitude != null) {
                        "pickup[latitude]=${pickup.latitude}&pickup[longitude]=${pickup.longitude}&pickup[nickname]=${Uri.encode(pickup.label)}"
                    } else {
                        "pickup=my_location"
                    }
                    "uber://?action=setPickup&$pickupPart&dropoff[latitude]=${drop.latitude}&dropoff[longitude]=${drop.longitude}&dropoff[nickname]=$encodedLabel"
                } else {
                    "uber://?action=setPickup&pickup=my_location&dropoff[formatted_address]=$encodedLabel"
                }
            }
            RideProvider.OLA -> {
                if (drop.latitude != null && drop.longitude != null) {
                    "olacabs://app/launch?lat=${pickup?.latitude ?: ""}&lng=${pickup?.longitude ?: ""}&drop_lat=${drop.latitude}&drop_lng=${drop.longitude}&drop_name=$encodedLabel"
                } else {
                    "olacabs://app/launch?drop_name=$encodedLabel"
                }
            }
            RideProvider.RAPIDO -> {
                if (drop.latitude != null && drop.longitude != null) {
                    "rapido://open?drop_lat=${drop.latitude}&drop_lng=${drop.longitude}&drop_name=$encodedLabel"
                } else {
                    "rapido://open?drop_name=$encodedLabel"
                }
            }
        }
    }

    fun isInstalled(context: Context, provider: RideProvider): Boolean {
        if (provider.packageName.isBlank()) return false
        return runCatching { context.packageManager.getPackageInfo(provider.packageName, 0) }.isSuccess
    }

    fun launchRideApp(context: Context, provider: RideProvider, drop: RideLocation, pickup: RideLocation? = null): Pair<Boolean, String> {
        val target = if (provider == RideProvider.AUTO_BEST) {
            listOf(RideProvider.RAPIDO, RideProvider.OLA, RideProvider.UBER)
                .firstOrNull { isInstalled(context, it) } ?: RideProvider.UBER
        } else provider

        val deepLink = buildDeepLinkUri(target, drop, pickup)
        if (isInstalled(context, target)) {
            val deepIntent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)).apply {
                setPackage(target.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val deepOk = runCatching {
                context.startActivity(deepIntent)
                true
            }.getOrDefault(false)
            if (deepOk) return true to deepLink

            val appLaunch = context.packageManager.getLaunchIntentForPackage(target.packageName)
            if (appLaunch != null) {
                appLaunch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val openOk = runCatching {
                    context.startActivity(appLaunch)
                    true
                }.getOrDefault(false)
                if (openOk) return true to deepLink
            }
        }

        // Safe fallback: open Play Store or web URL
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${target.packageName}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val marketOk = target.packageName.isNotBlank() && runCatching {
            context.startActivity(marketIntent)
            true
        }.getOrDefault(false)
        if (marketOk) return false to "play_store:${target.packageName}"

        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(target.webFallback)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(webIntent) }
        return false to target.webFallback
    }
}
