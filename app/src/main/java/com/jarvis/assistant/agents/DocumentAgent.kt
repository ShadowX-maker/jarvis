package com.jarvis.assistant.agents

import android.content.Context
import com.jarvis.assistant.core.AgentResult
import com.jarvis.assistant.documents.DocumentFormat
import com.jarvis.assistant.documents.DocumentStorage
import com.jarvis.assistant.documents.DocxReportGenerator
import com.jarvis.assistant.documents.GeneratedDocument
import com.jarvis.assistant.documents.PdfReportGenerator
import com.jarvis.assistant.documents.StructuredReport
import com.jarvis.assistant.documents.XlsxReportGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Generates formatted .pdf, .docx, .xlsx, .csv, and .md documents offline inside
 * Documents/FRIDAY/ and records them in DocumentStorage for preview & WhatsApp sharing.
 */
class DocumentAgent(private val context: Context) : SubAgent<DocumentAgent.DocumentRequest, GeneratedDocument> {

    data class DocumentRequest(
        val report: StructuredReport,
        val format: DocumentFormat
    )

    override val name: String = "DocumentAgent"

    override suspend fun execute(request: DocumentRequest): AgentResult<GeneratedDocument> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        runCatching {
            val dir = DocumentStorage.getOutputDir(context)
            val fileName = DocumentStorage.safeFileName(request.report.title, request.format)
            val outFile = File(dir, fileName)

            val saved = when (request.format) {
                DocumentFormat.PDF -> PdfReportGenerator.generate(request.report, outFile)
                DocumentFormat.DOCX -> DocxReportGenerator.generate(request.report, outFile)
                DocumentFormat.XLSX -> XlsxReportGenerator.generateXlsx(request.report, outFile)
                DocumentFormat.CSV -> XlsxReportGenerator.generateCsv(request.report, outFile)
                DocumentFormat.MD -> XlsxReportGenerator.generateMarkdown(request.report, outFile)
            }

            val summaryText = request.report.executiveSummary.ifBlank {
                request.report.sections.firstOrNull()?.body?.take(120) ?: "${request.report.sections.size} section(s)"
            }
            val meta = GeneratedDocument(
                fileName = saved.name,
                absolutePath = saved.absolutePath,
                format = request.format,
                title = request.report.title,
                summary = summaryText.take(180),
                sizeBytes = saved.length(),
                createdAtMs = request.report.createdAtMs
            )
            DocumentStorage.recordGenerated(meta)
            AgentResult.Success(meta, System.currentTimeMillis() - t0, request.format.extension)
        }.getOrElse { err ->
            AgentResult.Failure(
                code = "document_build_failed",
                message = err.message ?: "Failed to generate ${request.format.extension} document.",
                retryable = false,
                latencyMs = System.currentTimeMillis() - t0
            )
        }
    }
}
