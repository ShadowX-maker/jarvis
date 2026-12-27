package com.jarvis.assistant.rides

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvis.assistant.service.JarvisAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Optional Accessibility helper that reads visible fare ("₹...") and ETA strings from
 * Uber/Ola/Rapido screen node trees when Boss asks "Sabse sasti ride kaunsi hai?".
 * Hard Safety Rule: NEVER taps "Book Ride", "Confirm Ride", or any payment button.
 */
object RideFareComparisonHelper {

    private val fareRegex = Regex("""₹\s*([0-9]{2,4})""")
    private val etaRegex = Regex("""(\d{1,2})\s*(?:min|mins|minute)""", RegexOption.IGNORE_CASE)

    /** Pure parser suitable for JVM unit tests. */
    fun extractEstimatesFromTexts(
        provider: RideProvider,
        lines: List<String>,
        deepLinkUri: String
    ): List<RideEstimate> {
        val found = mutableListOf<RideEstimate>()
        var lastEta: Int? = null
        var lastVehicle = "Standard"
        for (raw in lines) {
            val line = raw.trim()
            if (line.isBlank()) continue
            val lower = line.lowercase()
            when {
                lower.contains("bike") || lower.contains("moto") -> lastVehicle = "Bike"
                lower.contains("auto") -> lastVehicle = "Auto"
                lower.contains("mini") || lower.contains("go") -> lastVehicle = "Mini/Go"
                lower.contains("sedan") || lower.contains("prime") || lower.contains("premier") -> lastVehicle = "Sedan"
                lower.contains("xl") || lower.contains("suv") -> lastVehicle = "SUV/XL"
            }
            etaRegex.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let { lastEta = it }
            val fareMatch = fareRegex.find(line)
            if (fareMatch != null) {
                val fare = fareMatch.groupValues[1].toIntOrNull()
                if (fare != null && fare in 15..9999) {
                    found += RideEstimate(
                        provider = provider,
                        vehicleType = lastVehicle,
                        estimatedFareInr = fare,
                        etaMinutes = lastEta,
                        deepLinkUri = deepLinkUri
                    )
                }
            }
        }
        return found.distinctBy { "${it.provider}:${it.vehicleType}:${it.estimatedFareInr}" }
            .sortedBy { it.estimatedFareInr ?: Int.MAX_VALUE }
    }

    suspend fun inspectCurrentScreenFares(
        provider: RideProvider,
        deepLinkUri: String,
        timeoutMs: Long = 3_500L
    ): List<RideEstimate> = withTimeoutOrNull(timeoutMs) {
        val service = JarvisAccessibilityService.instance ?: return@withTimeoutOrNull emptyList()
        delay(600L)
        val root = service.rootInActiveWindow ?: return@withTimeoutOrNull emptyList()
        val lines = mutableListOf<String>()
        collectVisibleText(root, lines, maxNodes = 250)
        extractEstimatesFromTexts(provider, lines, deepLinkUri)
    }.orEmpty()

    private fun collectVisibleText(node: AccessibilityNodeInfo?, out: MutableList<String>, maxNodes: Int) {
        if (node == null || out.size >= maxNodes) return
        val txt = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (txt.isNotBlank()) out.add(txt)
        else if (desc.isNotBlank()) out.add(desc)
        for (i in 0 until node.childCount) {
            if (out.size >= maxNodes) break
            collectVisibleText(node.getChild(i), out, maxNodes)
        }
    }

    fun installedProviders(context: Context): List<RideProvider> =
        listOf(RideProvider.RAPIDO, RideProvider.OLA, RideProvider.UBER)
            .filter { RideDeepLinkBuilder.isInstalled(context, it) }
}
