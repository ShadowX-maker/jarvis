package com.jarvis.assistant.commerce

import java.util.Locale

/**
 * Cross-app food cart comparison & coupon optimizer across Zomato & Swiggy.
 * Always stops before payment and returns `requiresApproval = true`.
 */
object FoodCompareEngine {

    private val CHECKOUT_BLOCK_WORDS = setOf("pay", "place order", "checkout", "₹")

    fun isPaymentActionBlocked(label: String): Boolean {
        val lower = label.trim().lowercase(Locale.ROOT)
        return CHECKOUT_BLOCK_WORDS.any { lower.contains(it) }
    }

    /**
     * Pick the lowest net-payable coupon among visible promo codes.
     */
    fun pickBestCoupon(
        baseSubtotalInr: Double,
        coupons: Map<String, Double>
    ): Pair<String?, Double> {
        if (coupons.isEmpty() || baseSubtotalInr <= 0.0) return null to 0.0
        val best = coupons.entries
            .filter { it.value > 0.0 && it.value < baseSubtotalInr }
            .maxByOrNull { it.value }
            ?: return null to 0.0
        return best.key to best.value
    }

    /**
     * Compare candidate food carts from Zomato / Swiggy and pick lowest net payable total
     * (ties broken by faster ETA).
     */
    fun compareCarts(query: String, carts: List<CommerceItem>): CartComparison? {
        if (carts.isEmpty()) return null
        val sorted = carts.sortedWith(compareBy<CommerceItem> { it.netTotalInr }.thenBy { it.etaMinutes })
        val winner = sorted.first()
        val others = sorted.drop(1)
        val savings = if (others.isNotEmpty()) {
            (others.first().netTotalInr - winner.netTotalInr).coerceAtLeast(0.0)
        } else 0.0

        val saveNote = if (savings > 0.0) " (₹${savings.toInt()} cheaper)" else ""
        val summary = "${winner.platform} wins for '$query' at ₹${winner.netTotalInr.toInt()}$saveNote · ETA ${winner.etaMinutes} min. Ready for Checkout Approval."

        return CartComparison(
            query = query,
            winner = winner,
            alternatives = others,
            savingsInr = savings,
            summary = summary,
            requiresApproval = true
        )
    }

    /**
     * Apply local diet/disliked-item hints from episodic memory text.
     */
    fun filterByPreferences(items: List<CommerceItem>, dislikedKeywords: List<String>): List<CommerceItem> {
        if (dislikedKeywords.isEmpty()) return items
        val lowerBad = dislikedKeywords.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
        return items.filter { item ->
            val t = item.title.lowercase(Locale.ROOT)
            lowerBad.none { t.contains(it) }
        }
    }
}
