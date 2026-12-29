package com.jarvis.assistant.commerce

import java.util.Locale

/**
 * Autonomous payment method selector (100% offline, 0 tokens).
 * Evaluates:
 * - Visible checkout instant discounts / cashbacks
 * - Order amount tier (`<= ₹500` -> UPI Lite/Wallet/UPI; `> ₹2,000` -> Card offer / UPI)
 * - Network stability & `AdaptiveTrustEngine` score (auto-recommends COD when trust/network is low)
 *
 * Strictly NEVER reads/types UPI PINs, CVVs, or OTPs.
 */
object PaymentRouterEngine {

    fun recommend(
        merchant: String,
        amountInr: Double,
        availableOffers: List<PaymentOption> = emptyList(),
        trustScore: Int = 80,
        networkStable: Boolean = true
    ): PaymentRecommendation {
        // Safety-first rule: recommend COD if trust posture is low or network is unstable.
        if (trustScore < 45 || !networkStable) {
            val why = if (!networkStable) {
                "Network unstable hai — failed double-debit se bachne ke liye COD safest hai."
            } else {
                "Trust score low ($trustScore/100) hai — safety ke liye COD ya manual verification recommended."
            }
            return PaymentRecommendation(
                merchant = merchant,
                amountInr = amountInr,
                recommendedMethod = "Cash on Delivery (COD)",
                estimatedSavingsInr = 0.0,
                reason = why,
                manualHandoffRequired = true
            )
        }

        // Best explicit checkout offer wins if meaningful (> 0 benefit).
        val bestOffer = availableOffers.maxByOrNull { it.totalBenefitInr }
        if (bestOffer != null && bestOffer.totalBenefitInr > 0.0) {
            val saved = bestOffer.totalBenefitInr
            return PaymentRecommendation(
                merchant = merchant,
                amountInr = amountInr,
                recommendedMethod = bestOffer.method,
                estimatedSavingsInr = saved,
                reason = "Best visible checkout offer on $merchant: save ₹${String.format(Locale.US, "%.0f", saved)} (${bestOffer.description.ifBlank { bestOffer.method }}).",
                manualHandoffRequired = true
            )
        }

        // Amount-tier heuristic fallback when no explicit offer is provided.
        return when {
            amountInr <= 500.0 -> PaymentRecommendation(
                merchant = merchant,
                amountInr = amountInr,
                recommendedMethod = "UPI Lite / Wallet / GPay",
                estimatedSavingsInr = 0.0,
                reason = "Chhota amount (₹${amountInr.toInt()}) — fast UPI Lite / Wallet best hai. Manual PIN handoff required.",
                manualHandoffRequired = true
            )
            amountInr > 2_000.0 -> PaymentRecommendation(
                merchant = merchant,
                amountInr = amountInr,
                recommendedMethod = "Card (Bank Offer) / UPI",
                estimatedSavingsInr = 0.0,
                reason = "₹${amountInr.toInt()} order — card rewards/protection ya verified UPI use karein. Manual OTP/PIN required.",
                manualHandoffRequired = true
            )
            else -> PaymentRecommendation(
                merchant = merchant,
                amountInr = amountInr,
                recommendedMethod = "UPI / GPay",
                estimatedSavingsInr = 0.0,
                reason = "Standard order (₹${amountInr.toInt()}) — instant UPI recommended. Manual PIN required.",
                manualHandoffRequired = true
            )
        }
    }

    /**
     * Parse simple comma-separated offer strings from voice/tool args
     * (e.g. `"GPay:50, HDFC Card:200, Swiggy Money:30"`).
     */
    fun parseOfferStrings(rawOffers: String?): List<PaymentOption> {
        if (rawOffers.isNullOrBlank()) return emptyList()
        return rawOffers.split(",", ";")
            .mapNotNull { token ->
                val parts = token.split(":", "-")
                if (parts.size < 2) return@mapNotNull null
                val method = parts[0].trim()
                val amount = Regex("([0-9]+(?:\\.[0-9]+)?)").find(parts[1])?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?: return@mapNotNull null
                PaymentOption(method = method, instantDiscountInr = amount, description = "₹${amount.toInt()} off")
            }
    }
}
