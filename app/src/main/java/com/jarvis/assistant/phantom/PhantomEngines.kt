package com.jarvis.assistant.phantom

import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.tools.TavilySearchHelper
import java.net.URI
import java.util.Locale

/**
 * PROJECT PHANTOM — Core Evidence, Disambiguation, Reliability, Timeline & Analysis Engines.
 * 100% pure Kotlin / JVM-testable logic (except live Tavily discovery call).
 */

object ProfessionalEntityResolutionEngine {
    /**
     * Never merges two people solely by matching names and never uses facial matching.
     * Evaluates corroboration across name + supplied profile URL / organization / role / region.
     */
    fun assessIdentity(subject: PhantomSubject, snippets: List<String>): Pair<IdentityMatch, String> {
        val joined = snippets.joinToString(" ").lowercase(Locale.US)
        val nameTokens = subject.fullName.lowercase(Locale.US).split(Regex("\\s+")).filter { it.length >= 2 }
        val nameMatched = nameTokens.isNotEmpty() && nameTokens.all { joined.contains(it) }

        val contextHits = mutableListOf<String>()
        if (subject.organization.isNotBlank() && joined.contains(subject.organization.lowercase(Locale.US))) {
            contextHits.add("organization")
        }
        if (subject.role.isNotBlank() && joined.contains(subject.role.lowercase(Locale.US))) {
            contextHits.add("role")
        }
        if (subject.industry.isNotBlank() && joined.contains(subject.industry.lowercase(Locale.US))) {
            contextHits.add("industry")
        }
        if (subject.region.isNotBlank() && joined.contains(subject.region.lowercase(Locale.US))) {
            contextHits.add("region")
        }
        if (subject.profileUrl.isNotBlank()) {
            val host = runCatching { URI(subject.profileUrl).host?.removePrefix("www.").orEmpty() }.getOrDefault("")
            if (host.isNotBlank() && joined.contains(host.lowercase(Locale.US))) {
                contextHits.add("profile URL")
            }
        }

        return when {
            !nameMatched || snippets.isEmpty() ->
                IdentityMatch.INSUFFICIENT_EVIDENCE to "Insufficient public-source evidence matching full name."
            contextHits.size >= 2 ->
                IdentityMatch.STRONG_CONTEXTUAL to "Corroborated by ${contextHits.joinToString(", ")} (no facial matching used)."
            contextHits.size == 1 ->
                IdentityMatch.PROBABLE_CONTEXTUAL to "Name + ${contextHits.first()} match; verify against secondary source."
            else ->
                IdentityMatch.AMBIGUOUS to "Only name matched — possible namesake collision. Add organization/role/URL."
        }
    }
}

object PhantomSourceReliabilityEngine {

    private val primaryDomains = listOf(
        ".gov", ".edu", ".ac.in", "linkedin.com", "github.com", "scholar.google",
        "orcid.org", "arxiv.org", "ieee.org", "acm.org", "crunchbase.com", "sec.gov", "mca.gov.in"
    )
    private val mediaDomains = listOf(
        "reuters.com", "bloomberg.com", "forbes.com", "techcrunch.com", "thehindu.com",
        "economictimes", "livemint.com", "bbc.com", "nytimes.com", "wsj.com", "medium.com",
        "wikipedia.org", "business-standard.com"
    )

    fun extractHost(url: String): String =
        runCatching { URI(url.trim()).host?.lowercase(Locale.US)?.removePrefix("www.").orEmpty() }.getOrDefault("")

    fun normalizeUrl(url: String): String {
        val raw = url.trim()
        if (raw.isEmpty()) return ""
        return runCatching {
            val u = URI(raw)
            val cleanQuery = u.rawQuery
                ?.split("&")
                ?.filter { param ->
                    val k = param.substringBefore("=").lowercase(Locale.US)
                    !k.startsWith("utm_") && k != "fbclid" && k != "gclid" && k != "ref"
                }
                ?.takeIf { it.isNotEmpty() }
                ?.joinToString("&")
            val scheme = (u.scheme ?: "https").lowercase(Locale.US)
            val host = (u.host ?: "").lowercase(Locale.US).removePrefix("www.")
            val path = (u.path ?: "").trimEnd('/')
            buildString {
                append("$scheme://$host$path")
                if (!cleanQuery.isNullOrBlank()) append("?$cleanQuery")
            }
        }.getOrDefault(raw.lowercase(Locale.US).trimEnd('/'))
    }

    fun scoreReliability(url: String): Pair<SourceReliability, String> {
        val host = extractHost(url)
        return when {
            host.isBlank() -> SourceReliability.UNKNOWN to "Unknown"
            primaryDomains.any { host.contains(it) } -> SourceReliability.HIGH to "Official / Primary"
            mediaDomains.any { host.contains(it) } -> SourceReliability.MODERATE to "Established Media"
            else -> SourceReliability.LOW to "Web / Secondary"
        }
    }

    /** Normalized content fingerprint to catch syndicated copies of the exact same press release. */
    fun contentFingerprint(snippet: String): String =
        snippet.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 3 }
            .take(12)
            .joinToString("_")
}

object PhantomSourceDiscoveryEngine {

    fun buildQueries(subject: PhantomSubject, scope: InvestigationScope, depth: InvestigationDepth): List<Pair<String, String>> {
        val anchor = buildString {
            append("\"${subject.fullName}\"")
            if (subject.organization.isNotBlank()) append(" ${subject.organization}")
            if (subject.role.isNotBlank()) append(" ${subject.role}")
        }.trim()

        val candidates = mutableListOf<Pair<String, String>>()
        when (scope) {
            InvestigationScope.CAREER -> {
                candidates.add("ProfessionalResearchCapability" to "$anchor career biography LinkedIn")
                candidates.add("TimelineAnalysisCapability" to "$anchor previous role history")
            }
            InvestigationScope.EDUCATION -> {
                candidates.add("EducationResearchCapability" to "$anchor university degree alumni")
            }
            InvestigationScope.BUSINESS -> {
                candidates.add("BusinessResearchCapability" to "$anchor company founder executive")
            }
            InvestigationScope.PUBLICATIONS -> {
                candidates.add("PublicationResearchCapability" to "$anchor publications papers talks books")
            }
            InvestigationScope.NEWS -> {
                candidates.add("NewsResearchCapability" to "$anchor news interview press")
            }
            InvestigationScope.TIMELINE -> {
                candidates.add("TimelineAnalysisCapability" to "$anchor founded joined appointed announced")
            }
            InvestigationScope.VERIFICATION -> {
                candidates.add("SourceVerificationCapability" to "$anchor official profile")
            }
            InvestigationScope.COMPLETE -> {
                candidates.add("ProfessionalResearchCapability" to "$anchor profile biography")
                candidates.add("BusinessResearchCapability" to "$anchor company founder role")
                candidates.add("EducationResearchCapability" to "$anchor education university")
                candidates.add("PublicationResearchCapability" to "$anchor publications interview research")
                candidates.add("NewsResearchCapability" to "$anchor news announcement press")
                candidates.add("TimelineAnalysisCapability" to "$anchor career timeline milestones")
            }
        }
        return candidates.take(depth.maxQueries)
    }

    /** Executes one public search query via existing TavilySearchHelper (already PromptGuard-sanitized). */
    fun executePublicSearch(prefs: JarvisPreferences, query: String): Result<List<RawHit>> {
        val obj = TavilySearchHelper.search(prefs, query, includeImages = false)
        val ok = obj.get("ok")?.asBoolean ?: false
        if (!ok) {
            val err = obj.get("error")?.asString ?: "search_unavailable"
            return Result.failure(IllegalStateException(err))
        }
        val arr = obj.getAsJsonArray("results") ?: return Result.success(emptyList())
        val hits = mutableListOf<RawHit>()
        arr.forEach { el ->
            val o = el.asJsonObject
            val url = o.get("url")?.asString.orEmpty()
            val title = o.get("title")?.asString.orEmpty()
            val snippet = o.get("snippet")?.asString.orEmpty()
            if (url.isNotBlank() && snippet.isNotBlank()) {
                hits.add(RawHit(title, url, snippet))
            }
        }
        return Result.success(hits)
    }

    /** Deduplicates both normalized URLs and syndicated press-release fingerprints. */
    fun deduplicateHits(raw: List<RawHit>): List<RawHit> {
        val seenUrls = mutableSetOf<String>()
        val seenPrints = mutableSetOf<String>()
        return raw.filter { hit ->
            val norm = PhantomSourceReliabilityEngine.normalizeUrl(hit.url)
            val fp = PhantomSourceReliabilityEngine.contentFingerprint(hit.snippet)
            val uniqueUrl = norm.isNotBlank() && seenUrls.add(norm)
            val uniqueFp = fp.length < 16 || seenPrints.add(fp)
            uniqueUrl && uniqueFp
        }
    }

    data class RawHit(val title: String, val url: String, val snippet: String)
}

object PhantomClaimVerifier {

    private val yearRegex = Regex("\\b(19[5-9][0-9]|20[0-3][0-9])\\b")

    /**
     * Classifies claims conservatively and keeps Source Reliability separate from Corroboration.
     * Detects conflicting years for the same subject keyword when two sources disagree.
     */
    fun verifyClaims(
        investigationId: String,
        evidence: List<PhantomEvidence>,
        subject: PhantomSubject
    ): List<PhantomClaim> {
        if (evidence.isEmpty()) {
            return listOf(
                PhantomClaim(
                    id = "cl_${investigationId}_empty",
                    investigationId = investigationId,
                    text = "No publicly retrievable sources were found for '${subject.fullName}' with the provided context.",
                    category = "Coverage",
                    statementType = StatementType.UNKNOWN,
                    classification = EvidenceClass.UNVERIFIED
                )
            )
        }

        val claims = mutableListOf<PhantomClaim>()
        val roleYears = mutableMapOf<String, MutableList<Pair<String, String>>>()

        evidence.forEachIndexed { idx, ev ->
            val sentence = ev.excerpt.trim().take(220)
            val lower = sentence.lowercase(Locale.US)
            val years = yearRegex.findAll(sentence).map { it.value }.distinct().toList()
            val roleKey = when {
                lower.contains("founded") || lower.contains("co-founded") -> "founded"
                lower.contains("ceo") || lower.contains("chief executive") -> "ceo"
                lower.contains("graduated") || lower.contains("degree") -> "education"
                else -> ""
            }
            if (roleKey.isNotBlank() && years.isNotEmpty()) {
                roleYears.getOrPut(roleKey) { mutableListOf() }.add(years.first() to ev.id)
            }

            val cls = when {
                ev.reliability == SourceReliability.HIGH -> EvidenceClass.PRIMARY
                ev.classification == EvidenceClass.CORROBORATED -> EvidenceClass.CORROBORATED
                ev.reliability == SourceReliability.UNKNOWN -> EvidenceClass.UNVERIFIED
                else -> EvidenceClass.SINGLE_SOURCE
            }

            val stmtType = when (cls) {
                EvidenceClass.PRIMARY, EvidenceClass.CORROBORATED -> StatementType.FACT
                EvidenceClass.CONFLICTING, EvidenceClass.UNVERIFIED -> StatementType.OPEN_QUESTION
                else -> StatementType.ASSESSMENT
            }

            claims.add(
                PhantomClaim(
                    id = "cl_${investigationId}_$idx",
                    investigationId = investigationId,
                    text = sentence,
                    category = roleKey.ifBlank { "Professional Background" }.replaceFirstChar { it.uppercase() },
                    statementType = stmtType,
                    classification = cls,
                    supportingEvidenceIds = listOf(ev.id)
                )
            )
        }

        // Flag conflicting years across distinct sources for the same milestone keyword
        roleYears.forEach { (key, entries) ->
            val distinctYears = entries.map { it.first }.distinct()
            if (distinctYears.size >= 2) {
                claims.add(
                    PhantomClaim(
                        id = "cl_${investigationId}_conflict_$key",
                        investigationId = investigationId,
                        text = "Conflicting dates reported for '$key': ${distinctYears.joinToString(" vs ")}.",
                        category = "Conflict Check",
                        statementType = StatementType.OPEN_QUESTION,
                        classification = EvidenceClass.CONFLICTING,
                        supportingEvidenceIds = entries.map { it.second }.distinct(),
                        conflictNote = "Manual verification recommended across primary records."
                    )
                )
            }
        }

        return claims
    }
}

object PhantomTimelineBuilder {
    private val fullYear = Regex("\\b(19[5-9][0-9]|20[0-3][0-9])\\b")

    /** Builds chronological events using only explicitly stated dates; never invents dates. */
    fun build(investigationId: String, evidence: List<PhantomEvidence>, claims: List<PhantomClaim>): List<PhantomTimelineEvent> {
        val conflictedYears = claims.any { it.classification == EvidenceClass.CONFLICTING }
        val events = mutableListOf<PhantomTimelineEvent>()
        evidence.forEachIndexed { idx, ev ->
            val match = fullYear.find(ev.excerpt)
            val year = match?.value?.toIntOrNull() ?: 9999
            val dateLabel = match?.value ?: "Date unknown"
            val precision = if (match != null) DatePrecision.YEAR_ONLY else DatePrecision.UNKNOWN
            events.add(
                PhantomTimelineEvent(
                    id = "tl_${investigationId}_$idx",
                    investigationId = investigationId,
                    dateDisplay = dateLabel,
                    sortYear = year,
                    precision = precision,
                    milestone = ev.excerpt.trim().take(120),
                    evidenceId = ev.id,
                    hasConflict = conflictedYears && match != null
                )
            )
        }
        return events.sortedBy { it.sortYear }
    }
}

object PhantomProfessionalRelationshipMapper {
    /** Maps only evidence-backed public entities (organizations/roles/projects). Zero private graphs. */
    fun map(investigationId: String, subject: PhantomSubject, evidence: List<PhantomEvidence>): List<PhantomRelationship> {
        val rels = mutableListOf<PhantomRelationship>()
        if (subject.organization.isNotBlank() && evidence.isNotEmpty()) {
            val supporting = evidence.firstOrNull {
                it.excerpt.contains(subject.organization, ignoreCase = true)
            }
            if (supporting != null) {
                rels.add(
                    PhantomRelationship(
                        id = "rel_${investigationId}_org",
                        investigationId = investigationId,
                        fromEntity = subject.fullName,
                        relation = subject.role.ifBlank { "Affiliated with" },
                        toEntity = subject.organization,
                        evidenceId = supporting.id
                    )
                )
            }
        }
        evidence.take(8).forEachIndexed { idx, ev ->
            val host = PhantomSourceReliabilityEngine.extractHost(ev.sourceUrl)
            if (host.isNotBlank()) {
                rels.add(
                    PhantomRelationship(
                        id = "rel_${investigationId}_src_$idx",
                        investigationId = investigationId,
                        fromEntity = subject.fullName,
                        relation = "Documented on",
                        toEntity = host,
                        evidenceId = ev.id
                    )
                )
            }
        }
        return rels
    }
}
