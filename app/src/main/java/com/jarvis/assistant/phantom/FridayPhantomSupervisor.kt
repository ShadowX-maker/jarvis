package com.jarvis.assistant.phantom

import android.content.Context
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.security.sovereign.SwarmTrustGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * PROJECT PHANTOM — Bounded Investigation Supervisor.
 * Coordinates the 8 evidence-backed stages using existing TavilySearchHelper,
 * SwarmTrustGate, and PhantomDatabase (zero duplicate AI brains or mic services).
 */
object FridayPhantomSupervisor {

    data class LiveRunState(
        val activeInvestigationId: String? = null,
        val stage: PhantomStage = PhantomStage.INIT,
        val running: Boolean = false,
        val statusText: String = "Idle",
        val error: String = ""
    )

    private val _liveState = MutableStateFlow(LiveRunState())
    val liveState: StateFlow<LiveRunState> = _liveState.asStateFlow()

    @Volatile
    private var cancelledId: String? = null

    fun requestCancel(investigationId: String) {
        cancelledId = investigationId
    }

    suspend fun runInvestigation(
        context: Context,
        fullName: String,
        profileUrl: String = "",
        organization: String = "",
        role: String = "",
        industry: String = "",
        region: String = "",
        additionalContext: String = "",
        scope: InvestigationScope = InvestigationScope.COMPLETE,
        depth: InvestigationDepth = InvestigationDepth.STANDARD,
        consentConfirmed: Boolean
    ): Result<PhantomDossier> = withContext(Dispatchers.IO) {
        if (!consentConfirmed) {
            return@withContext Result.failure(
                IllegalStateException("Explicit user confirmation is required before starting a PROJECT PHANTOM investigation.")
            )
        }
        val cleanName = fullName.trim()
        if (cleanName.length < 2) {
            return@withContext Result.failure(IllegalArgumentException("Provide a valid subject full name."))
        }

        val db = PhantomDatabase.getInstance(context)
        val prefs = JarvisPreferences(context)
        val invId = "ph_${UUID.randomUUID().toString().take(8)}"
        val now = System.currentTimeMillis()
        cancelledId = null

        var inv = PhantomInvestigation(
            id = invId,
            title = cleanName,
            scope = scope,
            depth = depth,
            status = PhantomStatus.RUNNING,
            currentStage = PhantomStage.INIT,
            consentConfirmed = true,
            createdAtMs = now,
            updatedAtMs = now
        )
        var subject = PhantomSubject(
            id = "sub_$invId",
            investigationId = invId,
            fullName = cleanName,
            profileUrl = profileUrl.trim(),
            organization = organization.trim(),
            role = role.trim(),
            industry = industry.trim(),
            region = region.trim(),
            additionalContext = additionalContext.trim()
        )

        fun updateStage(stage: PhantomStage, text: String) {
            inv = inv.copy(currentStage = stage, updatedAtMs = System.currentTimeMillis())
            db.upsertInvestigation(inv)
            db.logAudit(PhantomAuditEvent("aud_${UUID.randomUUID().toString().take(8)}", invId, stage.name, text))
            _liveState.value = LiveRunState(invId, stage, true, text)
        }

        try {
            db.upsertInvestigation(inv)
            db.upsertSubject(subject)
            updateStage(PhantomStage.INIT, "Investigation initiated with explicit consent ($depth).")

            // Stage 2: Query Plan & Disambiguation setup
            updateStage(PhantomStage.DISAMBIGUATION, "Planning bounded public-source queries (no face ID).")
            val queries = PhantomSourceDiscoveryEngine.buildQueries(subject, scope, depth)

            // Stage 3: Public Source Discovery (rate-limited, deduplicated)
            updateStage(PhantomStage.DISCOVERY, "Searching ${queries.size} public-source channels...")
            val rawHits = mutableListOf<PhantomSourceDiscoveryEngine.RawHit>()
            var apiFailure: String? = null
            queries.forEachIndexed { idx, (cap, q) ->
                coroutineContext.ensureActive()
                if (cancelledId == invId) throw CancellationException("User cancelled investigation")
                val taskId = "tsk_${invId}_$idx"
                db.upsertTask(PhantomResearchTask(taskId, invId, cap, q, "RUNNING"))
                val res = PhantomSourceDiscoveryEngine.executePublicSearch(prefs, q)
                res.onSuccess { hits ->
                    rawHits.addAll(hits)
                    db.upsertTask(PhantomResearchTask(taskId, invId, cap, q, "DONE", "${hits.size} hits"))
                }.onFailure { err ->
                    apiFailure = err.message
                    db.upsertTask(PhantomResearchTask(taskId, invId, cap, q, "FAILED", err.message.orEmpty()))
                }
            }

            // Stage 4: Evidence Collection & Taint Isolation
            updateStage(PhantomStage.EVIDENCE_COLLECTION, "Deduplicating sources and isolating untrusted content...")
            val deduped = PhantomSourceDiscoveryEngine.deduplicateHits(rawHits)
            val sources = mutableListOf<PhantomSource>()
            val evidenceList = mutableListOf<PhantomEvidence>()

            deduped.forEachIndexed { idx, hit ->
                val normUrl = PhantomSourceReliabilityEngine.normalizeUrl(hit.url)
                val (reliability, category) = PhantomSourceReliabilityEngine.scoreReliability(hit.url)
                val fp = PhantomSourceReliabilityEngine.contentFingerprint(hit.snippet)
                val host = PhantomSourceReliabilityEngine.extractHost(hit.url).ifBlank { "unknown" }
                val taint = SwarmTrustGate.classifyOrigin("tavily_search")
                val srcId = "src_${invId}_$idx"
                val src = PhantomSource(
                    id = srcId,
                    investigationId = invId,
                    title = hit.title.ifBlank { host },
                    url = hit.url,
                    normalizedUrl = normUrl,
                    publisher = host,
                    category = category,
                    reliability = reliability,
                    fingerprint = fp
                )
                db.upsertSource(src)
                sources.add(src)

                val evClass = when (reliability) {
                    SourceReliability.HIGH -> EvidenceClass.PRIMARY
                    SourceReliability.MODERATE -> EvidenceClass.CORROBORATED
                    SourceReliability.LOW -> EvidenceClass.SINGLE_SOURCE
                    SourceReliability.UNKNOWN -> EvidenceClass.UNVERIFIED
                }
                val ev = PhantomEvidence(
                    id = "ev_${invId}_$idx",
                    investigationId = invId,
                    sourceId = srcId,
                    sourceTitle = src.title,
                    sourceUrl = src.url,
                    excerpt = hit.snippet,
                    classification = evClass,
                    reliability = reliability,
                    retrievedAtMs = System.currentTimeMillis(),
                    limitation = "Public snippet (${taint.name}); full page not bypassed."
                )
                db.upsertEvidence(ev)
                evidenceList.add(ev)
            }

            // Update Subject Identity-Match assessment
            val (idMatch, idNotes) = ProfessionalEntityResolutionEngine.assessIdentity(
                subject, evidenceList.map { "${it.sourceTitle} ${it.excerpt}" }
            )
            subject = subject.copy(identityMatch = idMatch, identityNotes = idNotes)
            db.upsertSubject(subject)

            // Stage 5: Claim Verification & Conflict Check
            updateStage(PhantomStage.CLAIM_VERIFICATION, "Verifying claims and checking date conflicts...")
            val claims = PhantomClaimVerifier.verifyClaims(invId, evidenceList, subject)
            claims.forEach { db.upsertClaim(it) }

            // Stage 6: Timeline & Relationship Map
            updateStage(PhantomStage.TIMELINE_GRAPH, "Building chronological timeline and public relationship map...")
            val timeline = PhantomTimelineBuilder.build(invId, evidenceList, claims)
            timeline.forEach { db.upsertTimelineEvent(it) }
            val rels = PhantomProfessionalRelationshipMapper.map(invId, subject, evidenceList)
            rels.forEach { db.upsertRelationship(it) }

            // Stage 7: Intelligence Analysis
            updateStage(PhantomStage.ANALYSIS, "Separating FACT, ASSESSMENT, OPEN QUESTION, and UNKNOWN...")
            val limitNote = if (evidenceList.isEmpty() && apiFailure != null) {
                "Source search unavailable ($apiFailure). Configure Tavily API key in Settings -> API Keys."
            } else {
                "Public-source results only; syndicated duplicates removed; completeness is not guaranteed."
            }

            // Stage 8: Briefing Ready
            inv = inv.copy(
                status = PhantomStatus.COMPLETED,
                currentStage = PhantomStage.REPORT_READY,
                updatedAtMs = System.currentTimeMillis(),
                limitationsNote = limitNote
            )
            db.upsertInvestigation(inv)
            db.logAudit(PhantomAuditEvent("aud_${UUID.randomUUID().toString().take(8)}", invId, "COMPLETED", "Dossier ready (${sources.size} sources, ${claims.size} claims)."))
            _liveState.value = LiveRunState(invId, PhantomStage.REPORT_READY, false, "Briefing ready")

            val dossier = db.loadDossier(invId) ?: return@withContext Result.failure(IllegalStateException("Failed to load dossier"))
            Result.success(dossier)
        } catch (ce: CancellationException) {
            inv = inv.copy(status = PhantomStatus.CANCELLED, updatedAtMs = System.currentTimeMillis())
            db.upsertInvestigation(inv)
            _liveState.value = LiveRunState(invId, inv.currentStage, false, "Cancelled")
            Result.failure(ce)
        } catch (e: Exception) {
            inv = inv.copy(status = PhantomStatus.FAILED, updatedAtMs = System.currentTimeMillis(), limitationsNote = e.message.orEmpty())
            db.upsertInvestigation(inv)
            _liveState.value = LiveRunState(invId, inv.currentStage, false, "Failed", e.message.orEmpty())
            Result.failure(e)
        }
    }

    /**
     * Strictly evidence-grounded Q&A ("Ask Friday" — Screen J & Voice Briefing).
     * Never invents facts outside saved evidence; explicitly states when evidence is missing.
     */
    fun askFriday(dossier: PhantomDossier, question: String): String {
        val tokens = question.lowercase().split(Regex("\\W+")).filter { it.length >= 3 }
        if (dossier.evidence.isEmpty()) {
            return "No saved public evidence is available for ${dossier.subject.fullName} yet. Run an investigation first."
        }
        val matches = dossier.evidence.filter { ev ->
            val hay = "${ev.sourceTitle} ${ev.excerpt}".lowercase()
            tokens.isEmpty() || tokens.any { hay.contains(it) }
        }.take(3)

        if (matches.isEmpty()) {
            return "Insufficient evidence in the saved dossier for that question. Try broadening the public-source scope."
        }
        return matches.joinToString("\n\n") { ev ->
            "[${ev.id} · ${ev.classification.label}] ${ev.excerpt.take(200)} (Source: ${ev.sourceTitle})"
        }
    }
}
