package com.jarvis.assistant.commerce

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

/**
 * Spec-aware product scout across Amazon / Flipkart / Blinkit with:
 * - Rating (`>= 4.0★`) & optional max-price filtering
 * - Local SQLite price-history tracker flagging inflated fake discounts
 * - Top-2 comparison summary, strictly gated at `CheckoutApprovalSheet`.
 */
class ShoppingDealScout private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS price_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                product_key TEXT NOT NULL,
                platform TEXT NOT NULL,
                price_inr REAL NOT NULL,
                recorded_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_price_key ON price_history(product_key)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS price_history")
        onCreate(db)
    }

    fun recordPrice(productTitle: String, platform: String, priceInr: Double) {
        if (priceInr <= 0.0) return
        runCatching {
            val cv = ContentValues().apply {
                put("product_key", normalizeKey(productTitle))
                put("platform", platform)
                put("price_inr", priceInr)
                put("recorded_at_ms", System.currentTimeMillis())
            }
            writableDatabase.insert("price_history", null, cv)
        }
    }

    fun getHistoricalMinPrice(productTitle: String): Double? = runCatching {
        readableDatabase.rawQuery(
            "SELECT MIN(price_inr) FROM price_history WHERE product_key = ?",
            arrayOf(normalizeKey(productTitle))
        ).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getDouble(0) else null
        }
    }.getOrNull()

    fun isFakeDiscount(productTitle: String, currentPriceInr: Double): Boolean {
        val minPrice = getHistoricalMinPrice(productTitle) ?: return false
        return isInflatedVsHistory(currentPriceInr, minPrice)
    }

    companion object {
        private const val DB_NAME = "friday_price_history.db"
        private const val DB_VERSION = 1

        @Volatile
        private var instance: ShoppingDealScout? = null

        fun getInstance(context: Context): ShoppingDealScout =
            instance ?: synchronized(this) {
                instance ?: ShoppingDealScout(context.applicationContext).also { instance = it }
            }

        fun normalizeKey(title: String): String =
            title.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").take(64)

        /**
         * Flags a "deal" as inflated when current price is >= 18% above historical low.
         */
        fun isInflatedVsHistory(currentPriceInr: Double, historicalLowInr: Double): Boolean {
            if (historicalLowInr <= 0.0 || currentPriceInr <= 0.0) return false
            return currentPriceInr >= (historicalLowInr * 1.18)
        }

        /**
         * Filter candidates by minRating (`4.0★+`) and optional maxPrice, returning top 2.
         */
        fun filterAndRank(
            candidates: List<CommerceItem>,
            minRating: Float = 4.0f,
            maxPriceInr: Double? = null
        ): List<CommerceItem> {
            return candidates
                .filter { it.rating == 0f || it.rating >= minRating }
                .filter { maxPriceInr == null || it.netTotalInr <= maxPriceInr }
                .sortedWith(
                    compareBy<CommerceItem> { it.isFakeDiscountFlagged }
                        .thenBy { it.netTotalInr }
                        .thenByDescending { it.rating }
                )
                .take(2)
        }
    }
}
