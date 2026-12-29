package com.jarvis.assistant.media.gallery.agi

import android.content.Context
import com.google.gson.JsonObject
import com.jarvis.assistant.agi.ExpenseLedgerEngine
import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity

/**
 * Extracts payment receipts / bills from gallery OCR text using offline regex (`₹`, `INR`, `Total`,
 * `Paid to`, `UPI`) and stores them inside the existing `ExpenseLedgerEngine` SQLite ledger.
 */
object ReceiptExpenseExtractor {

    data class ExtractedReceipt(
        val mediaId: Long,
        val displayName: String,
        val vendor: String,
        val amountInr: Double,
        val dateTakenMs: Long
    )

    private val AMOUNT_REGEX = Regex(
        "(?:₹|rs\\.?|inr|total|paid|amount)\\s*[:\\-]?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val VENDOR_REGEX = Regex(
        "(?:paid\\s+to|merchant|vendor|to)\\s*[:\\-]?\\s*([A-Za-z0-9 &.'_-]{3,36})",
        RegexOption.IGNORE_CASE
    )
    private val RECEIPT_HINT_WORDS = listOf(
        "₹", "inr", "upi", "paid to", "total", "receipt", "invoice", "transaction", "gpay", "phonepe", "paytm"
    )

    /**
     * Pure-Kotlin parser directly unit-testable on the JVM.
     */
    fun parseReceipt(item: GalleryIndexEntity): ExtractedReceipt? {
        val text = "${item.displayName}\n${item.ocrText}"
        val lower = text.lowercase()
        val hasHint = RECEIPT_HINT_WORDS.any { lower.contains(it) } || item.labels.contains("receipt")
        if (!hasHint) return null

        val amount = AMOUNT_REGEX.findAll(text)
            .mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }
            .filter { it in 1.0..10_000_000.0 }
            .maxOrNull()
            ?: return null

        val vendor = VENDOR_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: item.displayName.substringBeforeLast('.').take(28)

        return ExtractedReceipt(
            mediaId = item.mediaId,
            displayName = item.displayName,
            vendor = vendor,
            amountInr = amount,
            dateTakenMs = item.dateTakenMs
        )
    }

    /**
     * Scan gallery items, persist newly parsed receipts into `ExpenseLedgerEngine`, and return count.
     */
    fun syncReceiptsToLedger(context: Context, items: List<GalleryIndexEntity>): List<ExtractedReceipt> {
        val ledger = ExpenseLedgerEngine.getInstance(context)
        val existingNotes = ledger.getCurrentMonthEntries().map { it.note }.toSet()
        val extracted = mutableListOf<ExtractedReceipt>()

        for (item in items) {
            val receipt = parseReceipt(item) ?: continue
            extracted.add(receipt)
            val noteKey = "gallery_media:${item.mediaId}"
            if (noteKey !in existingNotes) {
                ledger.addExpense(
                    amountInr = receipt.amountInr,
                    merchant = receipt.vendor,
                    category = ExpenseLedgerEngine.inferCategory(receipt.vendor),
                    note = noteKey
                )
            }
        }
        return extracted
    }

    fun getMonthlySummaryJson(context: Context, monthLabel: String? = null): JsonObject {
        val summary = ExpenseLedgerEngine.getInstance(context).monthlySummaryJson()
        if (!monthLabel.isNullOrBlank()) {
            summary.addProperty("requested_month", monthLabel)
        }
        return summary
    }
}
