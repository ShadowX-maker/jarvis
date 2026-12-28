package com.jarvis.assistant.agi

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.Calendar
import java.util.Locale

/**
 * #7 Local Opt-In Expense & Spending Ledger (0 API tokens, zero banking app access).
 * Logs user-confirmed expenses or parses receipt/SMS text locally into native SQLite.
 */
class ExpenseLedgerEngine private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    data class ExpenseEntry(
        val id: Long = 0L,
        val amountInr: Double,
        val merchant: String,
        val category: String,
        val note: String = "",
        val timestampMs: Long = System.currentTimeMillis()
    )

    data class ParsedExpense(
        val amountInr: Double,
        val merchant: String,
        val category: String
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS expenses (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                amount_inr REAL NOT NULL,
                merchant TEXT NOT NULL,
                category TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                ts INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_expenses_ts ON expenses(ts)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS expenses")
        onCreate(db)
    }

    fun addExpense(amountInr: Double, merchant: String, category: String = "", note: String = ""): Long {
        if (amountInr <= 0.0) return -1L
        val safeMerchant = merchant.trim().ifBlank { "General" }.take(60)
        val resolvedCat = category.trim().ifBlank { inferCategory(safeMerchant) }.take(24)
        return writableDatabase.insert("expenses", null, ContentValues().apply {
            put("amount_inr", amountInr)
            put("merchant", safeMerchant)
            put("category", resolvedCat)
            put("note", note.trim().take(120))
            put("ts", System.currentTimeMillis())
        })
    }

    fun deleteExpense(id: Long): Boolean =
        writableDatabase.delete("expenses", "id=?", arrayOf(id.toString())) > 0

    fun getCurrentMonthEntries(): List<ExpenseEntry> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val monthStart = cal.timeInMillis
        val list = mutableListOf<ExpenseEntry>()
        readableDatabase.rawQuery(
            "SELECT id, amount_inr, merchant, category, note, ts FROM expenses WHERE ts >= ? ORDER BY ts DESC LIMIT 200",
            arrayOf(monthStart.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(ExpenseEntry(c.getLong(0), c.getDouble(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5)))
            }
        }
        return list
    }

    fun monthlySummaryJson(): JsonObject {
        val entries = getCurrentMonthEntries()
        val total = entries.sumOf { it.amountInr }
        val byCat = entries.groupBy { it.category }
            .mapValues { (_, items) -> items.sumOf { it.amountInr } }
            .entries.sortedByDescending { it.value }
        val topCat = byCat.firstOrNull()
        val catArr = JsonArray()
        byCat.forEach { (cat, amt) ->
            catArr.add(JsonObject().apply {
                addProperty("category", cat)
                addProperty("amount_inr", "%.0f".format(amt))
            })
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", entries.size)
            addProperty("total_inr", "%.0f".format(total))
            addProperty("top_category", topCat?.key ?: "None")
            addProperty("top_category_amount", "%.0f".format(topCat?.value ?: 0.0))
            add("by_category", catArr)
            addProperty(
                "message",
                if (entries.isEmpty()) "Is mahine abhi koi expense log nahi hua."
                else "Is mahine total ₹${"%.0f".format(total)} spend hua (${entries.size} entries). Sabse zyada ${topCat?.key}: ₹${"%.0f".format(topCat?.value ?: 0.0)}."
            )
        }
    }

    companion object {
        private const val DB_NAME = "friday_expenses.db"
        private const val DB_VERSION = 1

        @Volatile
        private var cachedInstance: ExpenseLedgerEngine? = null

        fun getInstance(context: Context): ExpenseLedgerEngine =
            cachedInstance ?: synchronized(this) {
                cachedInstance ?: ExpenseLedgerEngine(context.applicationContext).also { cachedInstance = it }
            }

        private val amountPattern = Regex("""(?:₹|rs\.?|inr)\s?(\d{1,3}(?:,\d{3})*(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
        private val merchantPattern = Regex("""(?:at|to|on|paid\s+to)\s+([A-Za-z0-9 &._'-]{2,28})""", RegexOption.IGNORE_CASE)

        /** Pure-Kotlin debit/receipt parser (0 API tokens, safe for JVM unit tests). */
        fun parseFromText(text: String): ParsedExpense? {
            val lower = text.lowercase(Locale.US)
            val isSpend = listOf("debited", "spent", "paid", "purchase", "bill", "total", "order").any { lower.contains(it) }
            if (!isSpend) return null
            val rawAmt = amountPattern.find(text)?.groupValues?.get(1)?.replace(",", "") ?: return null
            val amt = rawAmt.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
            val merchant = merchantPattern.find(text)?.groupValues?.get(1)?.trim()
                ?.replace(Regex("""\s+(on|via|using|ref|upi).*$""", RegexOption.IGNORE_CASE), "")
                ?.trim()
                .orEmpty()
                .ifBlank { "General" }
            return ParsedExpense(amt, merchant, inferCategory(merchant))
        }

        fun inferCategory(merchant: String): String {
            val m = merchant.lowercase(Locale.US)
            return when {
                listOf("zomato", "swiggy", "cafe", "coffee", "tea", "chai", "pizza", "food", "restaurant", "blinkit", "zepto").any { m.contains(it) } -> "Food"
                listOf("uber", "ola", "rapido", "petrol", "fuel", "metro", "irctc", "flight", "bus").any { m.contains(it) } -> "Travel"
                listOf("amazon", "flipkart", "myntra", "meesho", "mall", "store", "shop").any { m.contains(it) } -> "Shopping"
                listOf("recharge", "jio", "airtel", "electricity", "wifi", "bill", "broadband", "netflix", "spotify").any { m.contains(it) } -> "Bills"
                listOf("book", "course", "college", "tuition", "udemy", "exam", "fee").any { m.contains(it) } -> "Study"
                else -> "Other"
            }
        }
    }
}
