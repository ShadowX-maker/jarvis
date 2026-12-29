package com.jarvis.assistant

import com.jarvis.assistant.commerce.CommerceItem
import com.jarvis.assistant.commerce.FoodCompareEngine
import com.jarvis.assistant.commerce.LiveOrderTracker
import com.jarvis.assistant.commerce.PaymentOption
import com.jarvis.assistant.commerce.PaymentRouterEngine
import com.jarvis.assistant.commerce.ShoppingDealScout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V102CommerceAndPaymentRouterTest {

    @Test
    fun foodComparePicksCheapestNetCartAndBestCoupon() {
        val (bestCode, bestDiscount) = FoodCompareEngine.pickBestCoupon(
            baseSubtotalInr = 400.0,
            coupons = mapOf("SAVE50" to 50.0, "FLAT120" to 120.0, "BAD" to 999.0)
        )
        assertEquals("FLAT120", bestCode)
        assertEquals(120.0, bestDiscount, 0.01)

        val zomato = CommerceItem("Paneer Bowl", "Zomato", basePriceInr = 300.0, deliveryFeeInr = 30.0, taxInr = 15.0, couponCode = "ZOM50", couponDiscountInr = 50.0, etaMinutes = 28)
        val swiggy = CommerceItem("Paneer Bowl", "Swiggy", basePriceInr = 300.0, deliveryFeeInr = 25.0, taxInr = 15.0, couponCode = "SWG80", couponDiscountInr = 80.0, etaMinutes = 32)
        val comparison = FoodCompareEngine.compareCarts("Paneer Bowl", listOf(zomato, swiggy))
        assertNotNull(comparison)
        assertEquals("Swiggy", comparison!!.winner.platform)
        assertEquals(35.0, comparison.savingsInr, 0.01)
        assertTrue(comparison.requiresApproval)

        assertTrue(FoodCompareEngine.isPaymentActionBlocked("Pay ₹260"))
        assertTrue(FoodCompareEngine.isPaymentActionBlocked("Place Order"))
        assertFalse(FoodCompareEngine.isPaymentActionBlocked("View Cart"))
    }

    @Test
    fun shoppingDealScoutFlagsFakeDiscountsAndRanksTopTwo() {
        assertTrue(ShoppingDealScout.isInflatedVsHistory(currentPriceInr = 1250.0, historicalLowInr = 1000.0))
        assertFalse(ShoppingDealScout.isInflatedVsHistory(currentPriceInr = 1050.0, historicalLowInr = 1000.0))

        val ranked = ShoppingDealScout.filterAndRank(
            candidates = listOf(
                CommerceItem("Headphones", "Amazon", 1999.0, rating = 4.4f),
                CommerceItem("Headphones", "Flipkart", 1799.0, rating = 3.5f), // below 4.0★
                CommerceItem("Headphones", "Blinkit", 2100.0, rating = 4.2f, isFakeDiscountFlagged = true),
                CommerceItem("Headphones", "Flipkart", 1899.0, rating = 4.1f)
            ),
            minRating = 4.0f
        )
        assertEquals(2, ranked.size)
        assertEquals(1899.0, ranked.first().netTotalInr, 0.01)
    }

    @Test
    fun paymentRouterSelectsBestOfferOrCodWhenRisky() {
        val offerWin = PaymentRouterEngine.recommend(
            merchant = "Amazon",
            amountInr = 2500.0,
            availableOffers = listOf(
                PaymentOption("GPay", instantDiscountInr = 50.0),
                PaymentOption("HDFC Card", instantDiscountInr = 250.0)
            ),
            trustScore = 88,
            networkStable = true
        )
        assertEquals("HDFC Card", offerWin.recommendedMethod)
        assertEquals(250.0, offerWin.estimatedSavingsInr, 0.01)
        assertTrue(offerWin.manualHandoffRequired)

        val lowTrust = PaymentRouterEngine.recommend("UnknownSite", 1200.0, trustScore = 30)
        assertTrue(lowTrust.recommendedMethod.contains("COD"))

        val unstableNet = PaymentRouterEngine.recommend("Zomato", 400.0, trustScore = 90, networkStable = false)
        assertTrue(unstableNet.recommendedMethod.contains("COD"))

        val smallTier = PaymentRouterEngine.recommend("Blinkit", 299.0, trustScore = 90, networkStable = true)
        assertTrue(smallTier.recommendedMethod.contains("UPI Lite"))
    }

    @Test
    fun liveOrderTrackerParsesStagesWithoutPolling() {
        LiveOrderTracker.clear()
        val s1 = LiveOrderTracker.onNotification("in.swiggy.android", "Order update", "Restaurant is preparing your food")
        assertNotNull(s1)
        assertEquals("PREPARING", s1!!.stage)
        assertTrue(s1.active)

        val s2 = LiveOrderTracker.onNotification("in.swiggy.android", "Order delivered", "Enjoy your meal!")
        assertNotNull(s2)
        assertEquals("DELIVERED", s2!!.stage)
        assertFalse(s2.active)
    }
}
