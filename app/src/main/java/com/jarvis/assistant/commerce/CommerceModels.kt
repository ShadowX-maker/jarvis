package com.jarvis.assistant.commerce

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.Locale

/**
 * Shared models for F.R.I.D.A.Y. v10.2 Autonomous Commerce & Smart Payment Router.
 * Strictly zero-root, offline-first, and hard-gated before any payment or final checkout tap.
 */
data class CommerceItem(
    val title: String,
    val platform: String,
    val basePriceInr: Double,
    val deliveryFeeInr: Double = 0.0,
    val taxInr: Double = 0.0,
    val couponCode: String? = null,
    val couponDiscountInr: Double = 0.0,
    val etaMinutes: Int = 30,
    val rating: Float = 0f,
    val addressLabel: String = "Home",
    val isFakeDiscountFlagged: Boolean = false
) {
    val netTotalInr: Double
        get() = (basePriceInr + deliveryFeeInr + taxInr - couponDiscountInr).coerceAtLeast(0.0)

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("title", title)
        addProperty("platform", platform)
        addProperty("base_price_inr", basePriceInr)
        addProperty("delivery_fee_inr", deliveryFeeInr)
        addProperty("tax_inr", taxInr)
        couponCode?.let { addProperty("coupon_code", it) }
        addProperty("coupon_discount_inr", couponDiscountInr)
        addProperty("net_total_inr", netTotalInr)
        addProperty("eta_minutes", etaMinutes)
        addProperty("rating", rating)
        addProperty("address", addressLabel)
        addProperty("fake_discount_flagged", isFakeDiscountFlagged)
    }
}

data class CartComparison(
    val query: String,
    val winner: CommerceItem,
    val alternatives: List<CommerceItem>,
    val savingsInr: Double,
    val summary: String,
    val requiresApproval: Boolean = true
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("query", query)
        addProperty("requires_approval", requiresApproval)
        addProperty("savings_inr", savingsInr)
        addProperty("summary", summary)
        add("winner", winner.toJson())
        add("alternatives", JsonArray().apply { alternatives.forEach { add(it.toJson()) } })
    }
}

data class PaymentOption(
    val method: String,
    val instantDiscountInr: Double = 0.0,
    val cashbackInr: Double = 0.0,
    val requiresNetworkStability: Boolean = true,
    val description: String = ""
) {
    val totalBenefitInr: Double
        get() = (instantDiscountInr + cashbackInr).coerceAtLeast(0.0)
}

data class PaymentRecommendation(
    val merchant: String,
    val amountInr: Double,
    val recommendedMethod: String,
    val estimatedSavingsInr: Double,
    val reason: String,
    val manualHandoffRequired: Boolean = true
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("merchant", merchant)
        addProperty("amount_inr", amountInr)
        addProperty("recommended_method", recommendedMethod)
        addProperty("estimated_savings_inr", estimatedSavingsInr)
        addProperty("reason", reason)
        addProperty("manual_handoff_required", manualHandoffRequired)
        addProperty("summary", "$recommendedMethod recommended (save ₹${String.format(Locale.US, "%.0f", estimatedSavingsInr)}). $reason")
    }
}

data class OrderTrackerState(
    val active: Boolean = false,
    val merchant: String = "",
    val stage: String = "IDLE", // PREPARING | PICKED_UP | OUT_FOR_DELIVERY | ARRIVING | DELIVERED
    val detail: String = "",
    val updatedAtMs: Long = 0L
)
