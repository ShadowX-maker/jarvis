package com.jarvis.assistant

import com.jarvis.assistant.phantom.DatePrecision
import com.jarvis.assistant.phantom.EvidenceClass
import com.jarvis.assistant.phantom.FridayPhantomSupervisor
import com.jarvis.assistant.phantom.InvestigationDepth
import com.jarvis.assistant.phantom.InvestigationScope
import com.jarvis.assistant.phantom.PhantomClaimVerifier
import com.jarvis.assistant.phantom.PhantomDossier
import com.jarvis.assistant.phantom.PhantomEvidence
import com.jarvis.assistant.phantom.PhantomInvestigation
import com.jarvis.assistant.phantom.PhantomProfessionalRelationshipMapper
import com.jarvis.assistant.phantom.PhantomSourceDiscoveryEngine
import com.jarvis.assistant.phantom.PhantomSourceReliabilityEngine
import com.jarvis.assistant.phantom.PhantomStage
import com.jarvis.assistant.phantom.PhantomStatus
import com.jarvis.assistant.phantom.PhantomSubject
import com.jarvis.assistant.phantom.PhantomTimelineBuilder
import com.jarvis.assistant.phantom.ProfessionalEntityResolutionEngine
import com.jarvis.assistant.phantom.SourceReliability
import com.jarvis.assistant.phantom.StatementType
import com.jarvis.assistant.phantom.IdentityMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhantomOsintTest {

    private fun sampleSubject(
        name: String = "Aarav Mehta",
        org: String = "Helios Robotics",
        role: String = "Founder"
    ) = PhantomSubject("sub_1", "inv_1", name, organization = org, role = role)

    @Test
    fun disambiguation_doesNotMergeSolelyByName() {
        val (match, notes) = ProfessionalEntityResolutionEngine.assessIdentity(
            sampleSubject(),
            listOf("Aarav Mehta is a chef who opened a bakery in Goa.")
        )
        assertEquals(IdentityMatch.AMBIGUOUS, match)
        assertTrue(notes.contains("namesake", ignoreCase = true))
    }

    @Test
    fun disambiguation_strongMatchWithOrgAndRole() {
        val (match, notes) = ProfessionalEntityResolutionEngine.assessIdentity(
            sampleSubject(),
            listOf("Aarav Mehta, Founder of Helios Robotics, spoke at a conference.")
        )
        assertEquals(IdentityMatch.STRONG_CONTEXTUAL, match)
        assertTrue(notes.contains("no facial matching", ignoreCase = true))
    }

    @Test
    fun urlNormalizationAndSyndicatedDeduplication() {
        val a = PhantomSourceReliabilityEngine.normalizeUrl("https://www.reuters.com/tech/post/?utm_source=x&fbclid=123/")
        val b = PhantomSourceReliabilityEngine.normalizeUrl("https://reuters.com/tech/post")
        assertEquals(a, b)

        val raw = listOf(
            PhantomSourceDiscoveryEngine.RawHit("Copy 1", "https://news-a.com/story?utm_source=1", "Helios Robotics announced a major series A funding round today in Bengaluru."),
            PhantomSourceDiscoveryEngine.RawHit("Copy 2", "https://news-b.com/story", "Helios Robotics announced a major series A funding round today in Bengaluru.")
        )
        assertEquals(1, PhantomSourceDiscoveryEngine.deduplicateHits(raw).size)
    }

    @Test
    fun sourceReliabilityDistinguishesPrimaryVsUnknown() {
        assertEquals(SourceReliability.HIGH, PhantomSourceReliabilityEngine.scoreReliability("https://arxiv.org/abs/2501.0001").first)
        assertEquals(SourceReliability.MODERATE, PhantomSourceReliabilityEngine.scoreReliability("https://www.reuters.com/world").first)
        assertEquals(SourceReliability.UNKNOWN, PhantomSourceReliabilityEngine.scoreReliability("").first)
    }

    @Test
    fun conflictingYearsFlaggedAsOpenQuestion() {
        val ev1 = PhantomEvidence("ev_1", "inv_1", "src_1", "Site A", "https://a.com", "Aarav Mehta founded Helios Robotics in 2019.", EvidenceClass.SINGLE_SOURCE, SourceReliability.MODERATE, 0L)
        val ev2 = PhantomEvidence("ev_2", "inv_1", "src_2", "Site B", "https://b.com", "Aarav Mehta founded Helios Robotics in 2021.", EvidenceClass.SINGLE_SOURCE, SourceReliability.MODERATE, 0L)
        val claims = PhantomClaimVerifier.verifyClaims("inv_1", listOf(ev1, ev2), sampleSubject())
        assertTrue(claims.any { it.classification == EvidenceClass.CONFLICTING && it.statementType == StatementType.OPEN_QUESTION })
    }

    @Test
    fun emptyEvidenceFlagsUnknownRatherThanSpeculating() {
        val claims = PhantomClaimVerifier.verifyClaims("inv_1", emptyList(), sampleSubject())
        assertEquals(1, claims.size)
        assertEquals(StatementType.UNKNOWN, claims.first().statementType)
    }

    @Test
    fun timelineNeverInventsMissingDatesAndSortsAscending() {
        val evNoDate = PhantomEvidence("ev_1", "inv_1", "src_1", "Bio", "https://linkedin.com/in/x", "Aarav Mehta leads Helios Robotics.", EvidenceClass.PRIMARY, SourceReliability.HIGH, 0L)
        val ev2020 = PhantomEvidence("ev_2", "inv_1", "src_2", "Press", "https://reuters.com/x", "Joined Helios Robotics in 2020.", EvidenceClass.CORROBORATED, SourceReliability.MODERATE, 0L)
        val tl = PhantomTimelineBuilder.build("inv_1", listOf(evNoDate, ev2020), emptyList())
        assertEquals("2020", tl.first().dateDisplay)
        assertEquals(DatePrecision.YEAR_ONLY, tl.first().precision)
        assertEquals("Date unknown", tl.last().dateDisplay)
        assertEquals(DatePrecision.UNKNOWN, tl.last().precision)
    }

    @Test
    fun relationshipMapperBuildsOnlyEvidenceBackedLinks() {
        val ev = PhantomEvidence("ev_1", "inv_1", "src_1", "LinkedIn", "https://linkedin.com/in/aarav", "Founder at Helios Robotics.", EvidenceClass.PRIMARY, SourceReliability.HIGH, 0L)
        val rels = PhantomProfessionalRelationshipMapper.map("inv_1", sampleSubject(), listOf(ev))
        assertTrue(rels.any { it.toEntity == "Helios Robotics" && it.evidenceId == "ev_1" })
    }

    @Test
    fun askFridayReturnsInsufficientEvidenceWhenUnmatched() {
        val dossier = PhantomDossier(
            investigation = PhantomInvestigation("inv_1", "Aarav Mehta", InvestigationScope.COMPLETE, InvestigationDepth.STANDARD, PhantomStatus.COMPLETED, PhantomStage.REPORT_READY, true, 0L, 0L),
            subject = sampleSubject(),
            tasks = emptyList(),
            sources = emptyList(),
            evidence = listOf(PhantomEvidence("ev_1", "inv_1", "src_1", "Site", "https://a.com", "Founded Helios Robotics in 2020.", EvidenceClass.PRIMARY, SourceReliability.HIGH, 0L)),
            claims = emptyList(),
            timeline = emptyList(),
            relationships = emptyList(),
            auditEvents = emptyList()
        )
        assertTrue(FridayPhantomSupervisor.askFriday(dossier, "patents quantum rocket").contains("Insufficient evidence"))
        assertTrue(FridayPhantomSupervisor.askFriday(dossier, "Helios Robotics").contains("[ev_1"))
    }
}
