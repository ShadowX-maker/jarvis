package com.jarvis.assistant.documents

import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin multi-sheet OOXML (.xlsx) workbook generator + CSV & Markdown exporters.
 * Zero Apache POI bloat — includes styled header rows, numeric cell detection, and auto-sized columns.
 */
object XlsxReportGenerator {

    fun generateXlsx(report: StructuredReport, outFile: File): File {
        outFile.parentFile?.mkdirs()
        outFile.outputStream().use { writeXlsxToStream(report, it) }
        return outFile
    }

    fun writeXlsxToStream(report: StructuredReport, output: OutputStream) {
        val sheets = buildList {
            // Sheet 1: Summary & Key Sections
            val sumRows = mutableListOf<List<String>>()
            sumRows.add(listOf("Title", report.title))
            sumRows.add(listOf("Subtitle", report.subtitle))
            if (report.executiveSummary.isNotBlank()) sumRows.add(listOf("Executive Summary", report.executiveSummary))
            for (sec in report.sections) {
                sumRows.add(listOf(sec.heading, (listOf(sec.body) + sec.bullets).filter { it.isNotBlank() }.joinToString(" | ")))
            }
            if (report.sources.isNotEmpty()) {
                sumRows.add(listOf("Sources", report.sources.joinToString(" | ")))
            }
            add("Summary" to (listOf("Section", "Details") to sumRows))

            // Additional sheets for each structured table
            report.tables.forEachIndexed { idx, t ->
                val safeName = t.title.replace(Regex("""[\\/*?:\[\]]"""), " ").trim().take(28).ifBlank { "Table ${idx + 1}" }
                add(safeName to (t.headers to t.rows))
            }
        }

        ZipOutputStream(output).use { zip ->
            addEntry(zip, "[Content_Types].xml", contentTypesXml(sheets.size))
            addEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            addEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml(sheets.size))
            addEntry(zip, "xl/workbook.xml", workbookXml(sheets.map { it.first }))
            addEntry(zip, "xl/styles.xml", STYLES_XML)
            sheets.forEachIndexed { idx, (_, pair) ->
                addEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", sheetXml(pair.first, pair.second))
            }
        }
    }

    fun generateCsv(report: StructuredReport, outFile: File): File {
        outFile.parentFile?.mkdirs()
        outFile.writeText(buildCsv(report), Charsets.UTF_8)
        return outFile
    }

    fun buildCsv(report: StructuredReport): String = buildString {
        if (report.tables.isNotEmpty()) {
            val tbl = report.tables.first()
            appendLine(tbl.headers.joinToString(",") { csvEsc(it) })
            tbl.rows.forEach { row -> appendLine(row.joinToString(",") { csvEsc(it) }) }
        } else {
            appendLine("Section,Content")
            appendLine("${csvEsc("Title")},${csvEsc(report.title)}")
            if (report.executiveSummary.isNotBlank()) {
                appendLine("${csvEsc("Executive Summary")},${csvEsc(report.executiveSummary)}")
            }
            report.sections.forEach { sec ->
                val text = (listOf(sec.body) + sec.bullets).filter { it.isNotBlank() }.joinToString(" | ")
                appendLine("${csvEsc(sec.heading)},${csvEsc(text)}")
            }
        }
    }

    fun generateMarkdown(report: StructuredReport, outFile: File): File {
        outFile.parentFile?.mkdirs()
        outFile.writeText(buildMarkdown(report), Charsets.UTF_8)
        return outFile
    }

    fun buildMarkdown(report: StructuredReport): String = buildString {
        appendLine("# ${report.title}")
        appendLine("*${report.subtitle}*")
        appendLine()
        if (report.executiveSummary.isNotBlank()) {
            appendLine("## Executive Summary")
            appendLine(report.executiveSummary)
            appendLine()
        }
        report.sections.forEach { sec ->
            appendLine("## ${sec.heading}")
            if (sec.body.isNotBlank()) appendLine(sec.body)
            sec.bullets.forEach { appendLine("- $it") }
            appendLine()
        }
        report.tables.forEach { tbl ->
            if (tbl.headers.isNotEmpty()) {
                appendLine("### ${tbl.title}")
                appendLine("| " + tbl.headers.joinToString(" | ") + " |")
                appendLine("| " + tbl.headers.joinToString(" | ") { "---" } + " |")
                tbl.rows.forEach { row -> appendLine("| " + row.joinToString(" | ") + " |") }
                appendLine()
            }
        }
        if (report.sources.isNotEmpty()) {
            appendLine("## Sources")
            report.sources.forEachIndexed { idx, s -> appendLine("${idx + 1}. $s") }
        }
    }

    private fun sheetXml(headers: List<String>, rows: List<List<String>>): String = buildString {
        val allRows = listOf(headers) + rows
        val colCount = allRows.maxOfOrNull { it.size } ?: 1
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><cols>""")
        for (c in 0 until colCount) {
            val maxLen = allRows.maxOfOrNull { it.getOrNull(c)?.length ?: 8 } ?: 12
            val width = (maxLen + 4).coerceIn(12, 60)
            append("""<col min="${c + 1}" max="${c + 1}" width="$width" customWidth="1"/>""")
        }
        append("</cols><sheetData>")
        allRows.forEachIndexed { rIdx, row ->
            val rNum = rIdx + 1
            append("""<row r="$rNum">""")
            row.forEachIndexed { cIdx, cellVal ->
                val ref = colLetter(cIdx) + rNum
                val num = cellVal.toDoubleOrNull()
                if (rIdx > 0 && num != null && cellVal.matches(Regex("""^-?\d+(\.\d+)?$"""))) {
                    append("""<c r="$ref" s="0"><v>$cellVal</v></c>""")
                } else {
                    val styleIdx = if (rIdx == 0) 1 else 0
                    append("""<c r="$ref" t="inlineStr" s="$styleIdx"><is><t>${xmlEsc(cellVal)}</t></is></c>""")
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun colLetter(idx: Int): String {
        var n = idx
        var s = ""
        while (n >= 0) {
            s = (('A'.code + (n % 26)).toChar()) + s
            n = (n / 26) - 1
        }
        return s
    }

    private fun contentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun workbookXml(names: List<String>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""")
        names.forEachIndexed { i, nm ->
            append("""<sheet name="${xmlEsc(nm)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun workbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun addEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun xmlEsc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun csvEsc(s: String): String {
        val clean = s.replace("\"", "\"\"")
        return if (clean.contains(",") || clean.contains("\"") || clean.contains("\n")) "\"$clean\"" else clean
    }

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><color rgb="FF111111"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0A0B0E"/></patternFill></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
}
