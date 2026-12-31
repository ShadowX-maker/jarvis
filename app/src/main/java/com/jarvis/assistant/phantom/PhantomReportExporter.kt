package com.jarvis.assistant.phantom

import android.content.Context
import com.jarvis.assistant.documents.DocumentStorage
import com.jarvis.assistant.documents.PdfReportGenerator
import com.jarvis.assistant.documents.ReportSection
import com.jarvis.assistant.documents.ReportTable
import com.jarvis.assistant.documents.StructuredReport
import java.io.File
import java.util.UUID

/**
 * PROJECT PHANTOM — Reuses existing PdfReportGenerator + DocumentStorage
 * to export the structured Professional OSINT Investigation Report (23 sections).
 */
object PhantomReportExporter {

    fun exportPdf(context: Context, dossier: PhantomDossier): Result<File> = runCatching {
        val inv = dossier.investigation
        val sub = dossier.subject
        val facts = dossier.claims.filter { it.statementType == StatementType.FACT }
        val assessments = dossier.claims.filter { it.statementType == StatementType.ASSESSMENT }
        val openQs = dossier.claims.filter { it.statementType == StatementType.OPEN_QUESTION }
        val conflicts = dossier.claims.filter { it.classification == EvidenceClass.CONFLICTING }

        val sections = listOf(
            ReportSection("1. Investigation Mandate & Scope", "Scope: ${inv.scope.label} | Depth: ${inv.depth.label}"),
            ReportSection("2. Subject Identification", "${sub.fullName} — ${sub.role.ifBlank { "Role unspecified" }} at ${sub.organization.ifBlank { "Org unspecified" }}"),
            ReportSection("3. Entity Disambiguation Assessment", "${sub.identityMatch.label}: ${sub.identityNotes}"),
            ReportSection("4. Executive Summary", "Collected ${dossier.sources.size} deduplicated public sources, ${dossier.evidence.size} evidence items, and ${dossier.claims.size} claims."),
            ReportSection("5. Verified Facts (FACT)", bullets = facts.map { "[${it.supportingEvidenceIds.joinToString(",")}] ${it.text}" }.ifEmpty { listOf("No high-corroboration facts recorded.") }),
            ReportSection("6. Analytical Assessments (ASSESSMENT)", bullets = assessments.map { it.text }.ifEmpty { listOf("None.") }),
            ReportSection("7. Career History", bullets = dossier.claims.filter { it.category.contains("Professional", true) || it.category.contains("Ceo", true) }.map { it.text }.ifEmpty { listOf("No career records retrieved.") }),
            ReportSection("8. Education Verification", bullets = dossier.claims.filter { it.category.contains("Education", true) }.map { it.text }.ifEmpty { listOf("Insufficient public education evidence.") }),
            ReportSection("9. Business & Company Affiliations", bullets = dossier.relationships.map { "${it.fromEntity} -> ${it.relation} -> ${it.toEntity} [${it.evidenceId}]" }.ifEmpty { listOf("No public affiliations verified.") }),
            ReportSection("10. Public Publications & Achievements", bullets = dossier.evidence.filter { it.sourceTitle.contains("paper", true) || it.sourceUrl.contains("arxiv", true) || it.sourceUrl.contains("scholar", true) }.map { "[${it.id}] ${it.sourceTitle}" }.ifEmpty { listOf("No academic/publication hits found in current scope.") }),
            ReportSection("11. News & Media Coverage", bullets = dossier.evidence.filter { it.reliability == SourceReliability.MODERATE }.map { "[${it.id}] ${it.sourceTitle} — ${it.sourceUrl}" }.ifEmpty { listOf("None captured.") }),
            ReportSection("12. Chronological Professional Timeline", bullets = dossier.timeline.map { "${it.dateDisplay} (${it.precision.name}): ${it.milestone} [${it.evidenceId}]" }.ifEmpty { listOf("No dated milestones.") }),
            ReportSection("13. Conflict Detection Log", bullets = conflicts.map { "${it.text} (${it.conflictNote})" }.ifEmpty { listOf("No date/affiliation conflicts detected.") }),
            ReportSection("14. Open Questions", bullets = openQs.map { it.text }.ifEmpty { listOf("None.") }),
            ReportSection("15. Unknowns & Coverage Gaps", "Items outside public search visibility are intentionally marked UNKNOWN rather than speculated."),
            ReportSection("16. Evidence Classifications", "PRIMARY=${dossier.evidence.count { it.classification == EvidenceClass.PRIMARY }}, CORROBORATED=${dossier.evidence.count { it.classification == EvidenceClass.CORROBORATED }}, SINGLE_SOURCE=${dossier.evidence.count { it.classification == EvidenceClass.SINGLE_SOURCE }}, CONFLICTING=${conflicts.size}, UNVERIFIED=${dossier.evidence.count { it.classification == EvidenceClass.UNVERIFIED }}"),
            ReportSection("17. Source Reliability Overview", "HIGH=${dossier.sources.count { it.reliability == SourceReliability.HIGH }}, MODERATE=${dossier.sources.count { it.reliability == SourceReliability.MODERATE }}, LOW=${dossier.sources.count { it.reliability == SourceReliability.LOW }}"),
            ReportSection("18. Syndication & Duplicate Handling", "Normalized URLs and content-fingerprinted press releases to prevent fake corroboration."),
            ReportSection("19. Excluded Data Statement", "No private addresses, private phone numbers, family/romantic graphs, login bypasses, or face recognition performed."),
            ReportSection("20. Security & Prompt-Injection Isolation", "All retrieved web content labeled UNTRUSTED_EXTERNAL and sanitized before analysis."),
            ReportSection("21. Methodological Limitations", inv.limitationsNote),
            ReportSection("22. Audit Trail Summary", bullets = dossier.auditEvents.take(10).map { "${it.eventType}: ${it.detail}" }),
            ReportSection("23. Data Handling & Retention", "Stored locally in SQLite (friday_phantom.db). User can delete the full investigation at any time.")
        )

        val evidenceTable = ReportTable(
            title = "Evidence Register",
            headers = listOf("ID", "Class", "Reliability", "Source"),
            rows = dossier.evidence.take(25).map { listOf(it.id, it.classification.label, it.reliability.name, it.sourceTitle.take(36)) }
        )

        val report = StructuredReport(
            title = "F.R.I.D.A.Y. — PROJECT PHANTOM",
            subtitle = "Professional OSINT Investigation Report — Public Source Evidence | ${sub.fullName}",
            executiveSummary = "PUBLIC-SOURCE INTELLIGENCE INVESTIGATION REPORT. Identity Match: ${sub.identityMatch.label}. Completeness is not guaranteed.",
            sections = sections,
            tables = if (evidenceTable.rows.isNotEmpty()) listOf(evidenceTable) else emptyList(),
            sources = dossier.sources.map { "${it.title} — ${it.url}" }
        )

        val dir = DocumentStorage.getOutputDir(context)
        val safeSlug = sub.fullName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(28).ifBlank { "subject" }
        val outFile = File(dir, "phantom_${safeSlug}_${System.currentTimeMillis()}.pdf")
        PdfReportGenerator.generate(report, outFile)
        PhantomDatabase.getInstance(context).recordReport("rep_${UUID.randomUUID().toString().take(8)}", inv.id, outFile.absolutePath)
        outFile
    }
}
