package com.jarvis.assistant.documents

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Native Android PdfDocument generator producing multi-page styled reports with
 * crimson header banner, typography hierarchy, wrapped bullets, tables, page numbers, and footer.
 */
object PdfReportGenerator {

    private const val PAGE_W = 595 // A4 width in pt
    private const val PAGE_H = 842 // A4 height in pt
    private const val MARGIN = 44f
    private const val CONTENT_W = PAGE_W - MARGIN * 2f

    fun generate(report: StructuredReport, outFile: File): File {
        val doc = PdfDocument()
        val dateStr = SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.US).format(Date(report.createdAtMs))

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFD2CE")
            textSize = 10.5f
        }
        val hPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF3B30")
            textSize = 13.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D2026")
            textSize = 10.5f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5C6470")
            textSize = 9f
        }
        val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A0B0E") }
        val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF3B30") }
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F5F2F2") }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E0D9D9")
            strokeWidth = 0.8f
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
        var canvas = page.canvas
        var y = 0f

        fun drawFooter() {
            canvas.drawLine(MARGIN, PAGE_H - 38f, PAGE_W - MARGIN, PAGE_H - 38f, linePaint)
            canvas.drawText("F.R.I.D.A.Y. AGI Research Report", MARGIN, PAGE_H - 22f, mutedPaint)
            val pn = "Page $pageNum"
            canvas.drawText(pn, PAGE_W - MARGIN - mutedPaint.measureText(pn), PAGE_H - 22f, mutedPaint)
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > PAGE_H - 54f) {
                drawFooter()
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                canvas = page.canvas
                y = MARGIN
            }
        }

        fun drawWrapped(text: String, paint: Paint, x: Float, maxW: Float, lineH: Float) {
            val lines = wrapText(text, paint, maxW)
            for (line in lines) {
                ensureSpace(lineH)
                canvas.drawText(line, x, y, paint)
                y += lineH
            }
        }

        // Cover header banner on page 1
        canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 112f, bannerPaint)
        canvas.drawRect(0f, 108f, PAGE_W.toFloat(), 112f, accentBarPaint)
        var hy = 46f
        for (line in wrapText(report.title, titlePaint, CONTENT_W).take(2)) {
            canvas.drawText(line, MARGIN, hy, titlePaint)
            hy += 24f
        }
        canvas.drawText("${report.subtitle}  ·  $dateStr", MARGIN, 94f, subtitlePaint)
        y = 138f

        // Executive Summary callout box
        if (report.executiveSummary.isNotBlank()) {
            val sumLines = wrapText(report.executiveSummary, bodyPaint, CONTENT_W - 24f)
            val boxH = 34f + sumLines.size * 14.5f
            ensureSpace(boxH + 14f)
            canvas.drawRect(MARGIN, y, PAGE_W - MARGIN, y + boxH, boxPaint)
            canvas.drawRect(MARGIN, y, MARGIN + 4f, y + boxH, accentBarPaint)
            canvas.drawText("EXECUTIVE SUMMARY", MARGIN + 12f, y + 16f, hPaint.apply { textSize = 10f })
            hPaint.textSize = 13.5f
            var sy = y + 32f
            for (ln in sumLines) {
                canvas.drawText(ln, MARGIN + 12f, sy, bodyPaint)
                sy += 14.5f
            }
            y += boxH + 18f
        }

        // Sections
        for (section in report.sections) {
            ensureSpace(32f)
            canvas.drawText(section.heading, MARGIN, y, hPaint)
            y += 6f
            canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, linePaint)
            y += 14f
            if (section.body.isNotBlank()) {
                drawWrapped(section.body, bodyPaint, MARGIN, CONTENT_W, 14.5f)
                y += 6f
            }
            for (b in section.bullets) {
                drawWrapped("• $b", bodyPaint, MARGIN + 8f, CONTENT_W - 8f, 14.5f)
            }
            y += 12f
        }

        // Tables
        for (table in report.tables) {
            if (table.headers.isEmpty()) continue
            ensureSpace(48f)
            canvas.drawText(table.title, MARGIN, y, hPaint)
            y += 16f
            val colW = CONTENT_W / table.headers.size.coerceAtLeast(1)
            canvas.drawRect(MARGIN, y - 12f, PAGE_W - MARGIN, y + 8f, bannerPaint)
            val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 9.2f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            table.headers.forEachIndexed { i, h ->
                canvas.drawText(h.take(22), MARGIN + i * colW + 4f, y + 1f, thPaint)
            }
            y += 20f
            table.rows.forEachIndexed { rIdx, row ->
                ensureSpace(20f)
                if (rIdx % 2 == 1) canvas.drawRect(MARGIN, y - 11f, PAGE_W - MARGIN, y + 6f, boxPaint)
                row.forEachIndexed { cIdx, cell ->
                    if (cIdx < table.headers.size) {
                        canvas.drawText(cell.take(26), MARGIN + cIdx * colW + 4f, y, bodyPaint.apply { textSize = 9f })
                    }
                }
                bodyPaint.textSize = 10.5f
                y += 17f
            }
            y += 12f
        }

        // Sources
        if (report.sources.isNotEmpty()) {
            ensureSpace(32f)
            canvas.drawText("Sources & References", MARGIN, y, hPaint)
            y += 15f
            for ((idx, src) in report.sources.withIndex()) {
                drawWrapped("${idx + 1}. $src", mutedPaint, MARGIN + 6f, CONTENT_W - 6f, 12.5f)
            }
        }

        drawFooter()
        doc.finishPage(page)

        outFile.parentFile?.mkdirs()
        outFile.outputStream().use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    private fun wrapText(text: String, paint: Paint, maxW: Float): List<String> {
        val out = mutableListOf<String>()
        for (paragraph in text.split('\n')) {
            val words = paragraph.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
            if (words.isEmpty()) {
                out.add("")
                continue
            }
            var cur = StringBuilder(words[0])
            for (i in 1 until words.size) {
                val next = words[i]
                if (paint.measureText("$cur $next") <= maxW) {
                    cur.append(' ').append(next)
                } else {
                    out.add(cur.toString())
                    cur = StringBuilder(next)
                }
            }
            out.add(cur.toString())
        }
        return out
    }
}
