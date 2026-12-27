package com.jarvis.assistant.rides

/**
 * Models for Uber, Ola, and Rapido ride preparation & optional fare comparison.
 */
enum class RideProvider(val displayName: String, val packageName: String, val webFallback: String) {
    UBER("Uber", "com.ubercab", "https://m.uber.com/looking"),
    OLA("Ola", "com.olacabs.customer", "https://book.olacabs.com"),
    RAPIDO("Rapido", "com.rapido.passenger", "https://www.rapido.bike"),
    AUTO_BEST("Auto Best", "", "https://m.uber.com/looking");

    companion object {
        fun fromRaw(raw: String): RideProvider = when (raw.trim().lowercase()) {
            "uber" -> UBER
            "ola" -> OLA
            "rapido", "repido" -> RAPIDO
            else -> AUTO_BEST
        }
    }
}

data class RideLocation(
    val label: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String = ""
)

data class RideEstimate(
    val provider: RideProvider,
    val vehicleType: String,
    val estimatedFareInr: Int?,
    val etaMinutes: Int?,
    val deepLinkUri: String,
    val notes: String = ""
)
