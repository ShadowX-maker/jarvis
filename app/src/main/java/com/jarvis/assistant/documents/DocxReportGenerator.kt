package com.jarvis.assistant.documents

import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Lightweight pure-Kotlin OOXML (.docx) writer using ZipOutputStream.
 * Zero heavy Apache POI dependency — produces valid Word documents with
 * styled headings, bold labels, bullet points, tables, and sources.
 */
object DocxReportGenerator {

    fun generate(report: StructuredReport, outFile: File): File {
        outFile.parentFile?.mkdirs()
        outFile.outputStream().use { writeToStream(report, it) }
        return outFile
    }

    fun writeToStream(report: StructuredReport, output: OutputStream) {
        val dateStr = SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(report.createdAtMs))
        ZipOutputStream(output).use { zip ->
            addEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            addEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            addEntry(zip, "word/_rels/document.xml.rels", DOC_RELS_XML)
            addEntry(zip, "word/styles.xml", STYLES_XML)
            addEntry(zip, "word/document.xml", buildDocumentXml(report, dateStr))
        }
    }

    private fun buildDocumentXml(report: StructuredReport, dateStr: String): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")

        append(paragraph(report.title, style = "Title", bold = true, color = "FF3B30", sizeHalfPt = 40))
        append(paragraph("${report.subtitle} · $dateStr", color = "666666", sizeHalfPt = 20))

        if (report.executiveSummary.isNotBlank()) {
            append(paragraph("Executive Summary", style = "Heading1", bold = true, color = "FF3B30", sizeHalfPt = 26))
            append(paragraph(report.executiveSummary, sizeHalfPt = 21))
        }

        for (sec in report.sections) {
            append(paragraph(sec.heading, style = "Heading1", bold = true, color = "1D2026", sizeHalfPt = 26))
            if (sec.body.isNotBlank()) append(paragraph(sec.body, sizeHalfPt = 21))
            for (b in sec.bullets) append(paragraph("• $b", sizeHalfPt = 21))
        }

        for (tbl in report.tables) {
            if (tbl.headers.isEmpty()) continue
            append(paragraph(tbl.title, style = "Heading2", bold = true, color = "FF3B30", sizeHalfPt = 24))
            append("""<w:tbl><w:tblPr><w:tblBorders>""")
            for (edge in listOf("top", "left", "bottom", "right", "insideH", "insideV")) {
                append("""<w:$edge w:val="single" w:sz="4" w:space="0" w:color="CCCCCC"/>""")
            }
            append("""</w:tblBorders></w:tblPr>""")
            append(tableRow(tbl.headers, isHeader = true))
            for (row in tbl.rows) append(tableRow(row, isHeader = false))
            append("""</w:tbl>""")
        }

        if (report.sources.isNotEmpty()) {
            append(paragraph("Sources", style = "Heading1", bold = true, color = "FF3B30", sizeHalfPt = 24))
            report.sources.forEachIndexed { idx, s ->
                append(paragraph("${idx + 1}. $s", color = "555555", sizeHalfPt = 19))
            }
        }

        append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1000" w:right="1000" w:bottom="1000" w:left="1000"/></w:sectPr>""")
        append("""</w:body></w:document>""")
    }

    private fun paragraph(
        text: String,
        style: String? = null,
        bold: Boolean = false,
        color: String = "111111",
        sizeHalfPt: Int = 22
    ): String = buildString {
        append("<w:p>")
        if (style != null) append("""<w:pPr><w:pStyle w:val="${esc(style)}"/></w:pPr>""")
        append("<w:r><w:rPr>")
        if (bold) append("<w:b/>")
        append("""<w:color w:val="$color"/><w:sz w:val="$sizeHalfPt"/>""")
        append("</w:rPr><w:t xml:space=\"preserve\">${esc(text)}</w:t></w:r></w:p>")
    }

    private fun tableRow(cells: List<String>, isHeader: Boolean): String = buildString {
        append("<w:tr>")
        for (c in cells) {
            append("<w:tc><w:tcPr>")
            if (isHeader) append("""<w:shd w:val="clear" w:fill="0A0B0E"/>""")
            append("</w:tcPr>")
            append(paragraph(c, bold = isHeader, color = if (isHeader) "FFFFFF" else "111111", sizeHalfPt = 20))
            append("</w:tc>")
        }
        append("</w:tr>")
    }

    private fun addEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private const val CONTENT_TYPES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private const val DOC_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:rPr><w:b/><w:sz w:val="40"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:rPr><w:b/><w:sz w:val="28"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:rPr><w:b/><w:sz w:val="24"/></w:rPr></w:style>
</w:styles>"""
}
