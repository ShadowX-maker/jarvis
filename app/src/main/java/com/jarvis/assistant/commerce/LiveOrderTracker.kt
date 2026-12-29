package com.jarvis.assistant.commerce

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Event-driven delivery notification parser (zero polling, 0 tokens).
 * Tracks Zomato / Swiggy / Amazon / Flipkart / Blinkit status into a compact live state flow.
 */
object LiveOrderTracker {

    private val COMMERCE_PACKAGES = mapOf(
        "com.application.zomato" to "Zomato",
        "in.swiggy.android" to "Swiggy",
        "in.amazon.mShop.android.shopping" to "Amazon",
        "com.flipkart.android" to "Flipkart",
        "com.grofers.customerapp" to "Blinkit"
    )

    private val _state = MutableStateFlow(OrderTrackerState())
    val state: StateFlow<OrderTrackerState> = _state.asStateFlow()

    fun onNotification(packageName: String, title: String, text: String): OrderTrackerState? {
        val merchant = COMMERCE_PACKAGES[packageName] ?: return null
        val combined = "$title $text".lowercase(Locale.ROOT)
        val stage = parseStage(combined) ?: return null

        val next = OrderTrackerState(
            active = stage != "DELIVERED",
            merchant = merchant,
            stage = stage,
            detail = text.ifBlank { title }.take(90),
            updatedAtMs = System.currentTimeMillis()
        )
        _state.value = next
        return next
    }

    fun parseStage(lowerText: String): String? = when {
        lowerText.contains("delivered") -> "DELIVERED"
        lowerText.contains("arriving") || lowerText.contains("at your doorstep") || lowerText.contains("nearby") -> "ARRIVING"
        lowerText.contains("out for delivery") || lowerText.contains("on the way") -> "OUT_FOR_DELIVERY"
        lowerText.contains("picked up") || lowerText.contains("dispatched") -> "PICKED_UP"
        lowerText.contains("preparing") || lowerText.contains("order confirmed") -> "PREPARING"
        else -> null
    }

    fun clear() {
        _state.value = OrderTrackerState()
    }
}
