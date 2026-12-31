package com.jarvis.assistant.phantom

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * PROJECT PHANTOM — Data Models & Strict Evidence Classifications.
 * Public-source professional OSINT only. Zero private dossiers, zero face recognition.
 */
enum class InvestigationDepth(val label: String, val maxQueries: Int) {
    QUICK_SCAN("Quick Scan", 3),
    STANDARD("Standard", 6),
    DEEP_INVESTIGATION("Deep Investigation", 10);

    companion object {
        fun fromString(raw: String?): InvestigationDepth = when (raw?.trim()?.uppercase()) {
            "QUICK", "QUICK_SCAN" -> QUICK_SCAN
            "DEEP", "DEEP_INVESTIGATION" -> DEEP_INVESTIGATION
            else -> STANDARD
        }
    }
}

enum class InvestigationScope(val label: String) {
    COMPLETE("Complete Professional Investigation"),
    CAREER("Career Investigation"),
    EDUCATION("Education Verification"),
    BUSINESS("Business & Company Investigation"),
    PUBLICATIONS("Public Publications & Achievements"),
    NEWS("News & Media Investigation"),
    TIMELINE("Professional Timeline"),
    VERIFICATION("Source & Claim Verification")
}

enum class EvidenceClass(val label: String) {
    PRIMARY("Primary"),
    CORROBORATED("Corroborated"),
    SINGLE_SOURCE("Single Source"),
    CONFLICTING("Conflicting"),
    UNVERIFIED("Unverified"),
    OUTDATED("Outdated")
}

enum class IdentityMatch(val label: String) {
    STRONG_CONTEXTUAL("Strong contextual match"),
    PROBABLE_CONTEXTUAL("Probable contextual match"),
    AMBIGUOUS("Ambiguous match — needs more context"),
    INSUFFICIENT_EVIDENCE("Insufficient evidence")
}

enum class StatementType(val label: String) {
    FACT("FACT"),
    ASSESSMENT("ASSESSMENT"),
    OPEN_QUESTION("OPEN QUESTION"),
    UNKNOWN("UNKNOWN")
}

enum class SourceReliability(val label: String, val rank: Int) {
    HIGH("High (Official / Academic / Primary)", 3),
    MODERATE("Moderate (Established Media / Professional)", 2),
    LOW("Low (Blog / Aggregator / Unverified)", 1),
    UNKNOWN("Unknown Source", 0)
}

enum class DatePrecision {
    EXACT,
    MONTH_YEAR,
    YEAR_ONLY,
    APPROXIMATE,
    UNKNOWN
}

enum class PhantomStatus {
    DRAFT,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class PhantomStage(val order: Int, val label: String) {
    INIT(1, "Scope & Consent"),
    DISAMBIGUATION(2, "Entity Disambiguation"),
    DISCOVERY(3, "Public Source Discovery"),
    EVIDENCE_COLLECTION(4, "Evidence Collection"),
    CLAIM_VERIFICATION(5, "Claim Verification"),
    TIMELINE_GRAPH(6, "Timeline & Relationships"),
    ANALYSIS(7, "Intelligence Analysis"),
    REPORT_READY(8, "Briefing Ready")
}

data class PhantomSubject(
    val id: String,
    val investigationId: String,
    val fullName: String,
    val profileUrl: String = "",
    val organization: String = "",
    val role: String = "",
    val industry: String = "",
    val region: String = "",
    val additionalContext: String = "",
    val identityMatch: IdentityMatch = IdentityMatch.INSUFFICIENT_EVIDENCE,
    val identityNotes: String = ""
)

data class PhantomInvestigation(
    val id: String,
    val title: String,
    val scope: InvestigationScope,
    val depth: InvestigationDepth,
    val status: PhantomStatus,
    val currentStage: PhantomStage,
    val consentConfirmed: Boolean,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val limitationsNote: String = "Public-source results only; completeness is not guaranteed."
)

data class PhantomResearchTask(
    val id: String,
    val investigationId: String,
    val capability: String,
    val query: String,
    val status: String,
    val resultSummary: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class PhantomSource(
    val id: String,
    val investigationId: String,
    val title: String,
    val url: String,
    val normalizedUrl: String,
    val publisher: String,
    val category: String,
    val reliability: SourceReliability,
    val publishedDate: String = "",
    val retrievedAtMs: Long = System.currentTimeMillis(),
    val fetchStatus: String = "SNIPPET_ONLY",
    val fingerprint: String = ""
)

data class PhantomEvidence(
    val id: String,
    val investigationId: String,
    val sourceId: String,
    val sourceTitle: String,
    val sourceUrl: String,
    val excerpt: String,
    val classification: EvidenceClass,
    val reliability: SourceReliability,
    val retrievedAtMs: Long,
    val limitation: String = "Snippet captured via public search API"
)

data class PhantomClaim(
    val id: String,
    val investigationId: String,
    val text: String,
    val category: String,
    val statementType: StatementType,
    val classification: EvidenceClass,
    val supportingEvidenceIds: List<String> = emptyList(),
    val conflictNote: String = ""
)

data class PhantomTimelineEvent(
    val id: String,
    val investigationId: String,
    val dateDisplay: String,
    val sortYear: Int,
    val precision: DatePrecision,
    val milestone: String,
    val evidenceId: String,
    val hasConflict: Boolean = false
)

data class PhantomRelationship(
    val id: String,
    val investigationId: String,
    val fromEntity: String,
    val relation: String,
    val toEntity: String,
    val evidenceId: String
)

data class PhantomAuditEvent(
    val id: String,
    val investigationId: String,
    val eventType: String,
    val detail: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PhantomDossier(
    val investigation: PhantomInvestigation,
    val subject: PhantomSubject,
    val tasks: List<PhantomResearchTask>,
    val sources: List<PhantomSource>,
    val evidence: List<PhantomEvidence>,
    val claims: List<PhantomClaim>,
    val timeline: List<PhantomTimelineEvent>,
    val relationships: List<PhantomRelationship>,
    val auditEvents: List<PhantomAuditEvent>
) {
    fun toSummaryJson(): JsonObject = JsonObject().apply {
        addProperty("investigation_id", investigation.id)
        addProperty("subject", subject.fullName)
        addProperty("identity_match", subject.identityMatch.label)
        addProperty("scope", investigation.scope.label)
        addProperty("depth", investigation.depth.label)
        addProperty("status", investigation.status.name)
        addProperty("stage", investigation.currentStage.label)
        addProperty("sources_count", sources.size)
        addProperty("evidence_count", evidence.size)
        addProperty("claims_count", claims.size)
        addProperty("timeline_count", timeline.size)
        addProperty("relationships_count", relationships.size)
        addProperty("limitations", investigation.limitationsNote)
        add("top_facts", JsonArray().apply {
            claims.filter { it.statementType == StatementType.FACT }.take(5).forEach { add(it.text) }
        })
        add("open_questions", JsonArray().apply {
            claims.filter { it.statementType == StatementType.OPEN_QUESTION || it.classification == EvidenceClass.CONFLICTING }
                .take(4).forEach { add(it.text) }
        })
    }
}
