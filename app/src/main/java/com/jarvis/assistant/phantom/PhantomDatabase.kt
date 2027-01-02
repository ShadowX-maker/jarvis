package com.jarvis.assistant.phantom

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * PROJECT PHANTOM — Native SQLite persistence (zero Room/KAPT overhead).
 * Implements all 12 normalized tables with URL deduplication, resume support,
 * audit logging, and full user-initiated deletion.
 */
class PhantomDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE phantom_investigations (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                scope TEXT NOT NULL,
                depth TEXT NOT NULL,
                status TEXT NOT NULL,
                current_stage TEXT NOT NULL,
                consent_confirmed INTEGER NOT NULL,
                created_at_ms INTEGER NOT NULL,
                updated_at_ms INTEGER NOT NULL,
                limitations_note TEXT NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_subjects (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                full_name TEXT NOT NULL,
                profile_url TEXT,
                organization TEXT,
                role TEXT,
                industry TEXT,
                region TEXT,
                additional_context TEXT,
                identity_match TEXT NOT NULL,
                identity_notes TEXT
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_research_tasks (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                capability TEXT NOT NULL,
                query TEXT NOT NULL,
                status TEXT NOT NULL,
                result_summary TEXT,
                updated_at_ms INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_sources (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                normalized_url TEXT NOT NULL,
                publisher TEXT NOT NULL,
                category TEXT NOT NULL,
                reliability TEXT NOT NULL,
                published_date TEXT,
                retrieved_at_ms INTEGER NOT NULL,
                fetch_status TEXT NOT NULL,
                fingerprint TEXT
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_claims (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                text TEXT NOT NULL,
                category TEXT NOT NULL,
                statement_type TEXT NOT NULL,
                classification TEXT NOT NULL,
                conflict_note TEXT
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_evidence (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                source_id TEXT NOT NULL,
                source_title TEXT NOT NULL,
                source_url TEXT NOT NULL,
                excerpt TEXT NOT NULL,
                classification TEXT NOT NULL,
                reliability TEXT NOT NULL,
                retrieved_at_ms INTEGER NOT NULL,
                limitation TEXT
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_claim_evidence (
                claim_id TEXT NOT NULL,
                evidence_id TEXT NOT NULL,
                PRIMARY KEY (claim_id, evidence_id)
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_verifications (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                claim_id TEXT NOT NULL,
                status TEXT NOT NULL,
                notes TEXT,
                checked_at_ms INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_timeline_events (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                date_display TEXT NOT NULL,
                sort_year INTEGER NOT NULL,
                precision TEXT NOT NULL,
                milestone TEXT NOT NULL,
                evidence_id TEXT NOT NULL,
                has_conflict INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_relationships (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                from_entity TEXT NOT NULL,
                relation TEXT NOT NULL,
                to_entity TEXT NOT NULL,
                evidence_id TEXT NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_reports (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                file_path TEXT NOT NULL,
                created_at_ms INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE phantom_audit_events (
                id TEXT PRIMARY KEY,
                investigation_id TEXT NOT NULL,
                event_type TEXT NOT NULL,
                detail TEXT NOT NULL,
                timestamp_ms INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_phantom_src_inv ON phantom_sources(investigation_id, normalized_url)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_phantom_ev_inv ON phantom_evidence(investigation_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_phantom_cl_inv ON phantom_claims(investigation_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive future migrations go here without destroying user investigations.
    }

    fun upsertInvestigation(inv: PhantomInvestigation) {
        writableDatabase.insertWithOnConflict("phantom_investigations", null, ContentValues().apply {
            put("id", inv.id)
            put("title", inv.title)
            put("scope", inv.scope.name)
            put("depth", inv.depth.name)
            put("status", inv.status.name)
            put("current_stage", inv.currentStage.name)
            put("consent_confirmed", if (inv.consentConfirmed) 1 else 0)
            put("created_at_ms", inv.createdAtMs)
            put("updated_at_ms", inv.updatedAtMs)
            put("limitations_note", inv.limitationsNote)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertSubject(s: PhantomSubject) {
        writableDatabase.insertWithOnConflict("phantom_subjects", null, ContentValues().apply {
            put("id", s.id)
            put("investigation_id", s.investigationId)
            put("full_name", s.fullName)
            put("profile_url", s.profileUrl)
            put("organization", s.organization)
            put("role", s.role)
            put("industry", s.industry)
            put("region", s.region)
            put("additional_context", s.additionalContext)
            put("identity_match", s.identityMatch.name)
            put("identity_notes", s.identityNotes)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertTask(t: PhantomResearchTask) {
        writableDatabase.insertWithOnConflict("phantom_research_tasks", null, ContentValues().apply {
            put("id", t.id)
            put("investigation_id", t.investigationId)
            put("capability", t.capability)
            put("query", t.query)
            put("status", t.status)
            put("result_summary", t.resultSummary)
            put("updated_at_ms", t.updatedAtMs)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertSource(src: PhantomSource) {
        writableDatabase.insertWithOnConflict("phantom_sources", null, ContentValues().apply {
            put("id", src.id)
            put("investigation_id", src.investigationId)
            put("title", src.title)
            put("url", src.url)
            put("normalized_url", src.normalizedUrl)
            put("publisher", src.publisher)
            put("category", src.category)
            put("reliability", src.reliability.name)
            put("published_date", src.publishedDate)
            put("retrieved_at_ms", src.retrievedAtMs)
            put("fetch_status", src.fetchStatus)
            put("fingerprint", src.fingerprint)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertEvidence(ev: PhantomEvidence) {
        writableDatabase.insertWithOnConflict("phantom_evidence", null, ContentValues().apply {
            put("id", ev.id)
            put("investigation_id", ev.investigationId)
            put("source_id", ev.sourceId)
            put("source_title", ev.sourceTitle)
            put("source_url", ev.sourceUrl)
            put("excerpt", ev.excerpt)
            put("classification", ev.classification.name)
            put("reliability", ev.reliability.name)
            put("retrieved_at_ms", ev.retrievedAtMs)
            put("limitation", ev.limitation)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertClaim(cl: PhantomClaim) {
        val db = writableDatabase
        db.insertWithOnConflict("phantom_claims", null, ContentValues().apply {
            put("id", cl.id)
            put("investigation_id", cl.investigationId)
            put("text", cl.text)
            put("category", cl.category)
            put("statement_type", cl.statementType.name)
            put("classification", cl.classification.name)
            put("conflict_note", cl.conflictNote)
        }, SQLiteDatabase.CONFLICT_REPLACE)
        cl.supportingEvidenceIds.forEach { evId ->
            db.insertWithOnConflict("phantom_claim_evidence", null, ContentValues().apply {
                put("claim_id", cl.id)
                put("evidence_id", evId)
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        db.insertWithOnConflict("phantom_verifications", null, ContentValues().apply {
            put("id", "ver_${cl.id}")
            put("investigation_id", cl.investigationId)
            put("claim_id", cl.id)
            put("status", cl.classification.name)
            put("notes", cl.conflictNote)
            put("checked_at_ms", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertTimelineEvent(ev: PhantomTimelineEvent) {
        writableDatabase.insertWithOnConflict("phantom_timeline_events", null, ContentValues().apply {
            put("id", ev.id)
            put("investigation_id", ev.investigationId)
            put("date_display", ev.dateDisplay)
            put("sort_year", ev.sortYear)
            put("precision", ev.precision.name)
            put("milestone", ev.milestone)
            put("evidence_id", ev.evidenceId)
            put("has_conflict", if (ev.hasConflict) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertRelationship(rel: PhantomRelationship) {
        writableDatabase.insertWithOnConflict("phantom_relationships", null, ContentValues().apply {
            put("id", rel.id)
            put("investigation_id", rel.investigationId)
            put("from_entity", rel.fromEntity)
            put("relation", rel.relation)
            put("to_entity", rel.toEntity)
            put("evidence_id", rel.evidenceId)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun recordReport(id: String, investigationId: String, filePath: String) {
        writableDatabase.insertWithOnConflict("phantom_reports", null, ContentValues().apply {
            put("id", id)
            put("investigation_id", investigationId)
            put("file_path", filePath)
            put("created_at_ms", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun logAudit(event: PhantomAuditEvent) {
        writableDatabase.insertWithOnConflict("phantom_audit_events", null, ContentValues().apply {
            put("id", event.id)
            put("investigation_id", event.investigationId)
            put("event_type", event.eventType)
            put("detail", event.detail)
            put("timestamp_ms", event.timestampMs)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun listInvestigations(): List<PhantomInvestigation> {
        val out = mutableListOf<PhantomInvestigation>()
        readableDatabase.rawQuery(
            "SELECT * FROM phantom_investigations ORDER BY updated_at_ms DESC LIMIT 30", null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    PhantomInvestigation(
                        id = c.getString(0),
                        title = c.getString(1),
                        scope = runCatching { InvestigationScope.valueOf(c.getString(2)) }.getOrDefault(InvestigationScope.COMPLETE),
                        depth = runCatching { InvestigationDepth.valueOf(c.getString(3)) }.getOrDefault(InvestigationDepth.STANDARD),
                        status = runCatching { PhantomStatus.valueOf(c.getString(4)) }.getOrDefault(PhantomStatus.DRAFT),
                        currentStage = runCatching { PhantomStage.valueOf(c.getString(5)) }.getOrDefault(PhantomStage.INIT),
                        consentConfirmed = c.getInt(6) == 1,
                        createdAtMs = c.getLong(7),
                        updatedAtMs = c.getLong(8),
                        limitationsNote = c.getString(9).orEmpty()
                    )
                )
            }
        }
        return out
    }

    fun loadDossier(investigationId: String): PhantomDossier? {
        val db = readableDatabase
        var inv: PhantomInvestigation? = null
        db.rawQuery("SELECT * FROM phantom_investigations WHERE id = ? LIMIT 1", arrayOf(investigationId)).use { c ->
            if (c.moveToNext()) {
                inv = PhantomInvestigation(
                    id = c.getString(0),
                    title = c.getString(1),
                    scope = runCatching { InvestigationScope.valueOf(c.getString(2)) }.getOrDefault(InvestigationScope.COMPLETE),
                    depth = runCatching { InvestigationDepth.valueOf(c.getString(3)) }.getOrDefault(InvestigationDepth.STANDARD),
                    status = runCatching { PhantomStatus.valueOf(c.getString(4)) }.getOrDefault(PhantomStatus.DRAFT),
                    currentStage = runCatching { PhantomStage.valueOf(c.getString(5)) }.getOrDefault(PhantomStage.INIT),
                    consentConfirmed = c.getInt(6) == 1,
                    createdAtMs = c.getLong(7),
                    updatedAtMs = c.getLong(8),
                    limitationsNote = c.getString(9).orEmpty()
                )
            }
        }
        val safeInv = inv ?: return null

        var subject: PhantomSubject? = null
        db.rawQuery("SELECT * FROM phantom_subjects WHERE investigation_id = ? LIMIT 1", arrayOf(investigationId)).use { c ->
            if (c.moveToNext()) {
                subject = PhantomSubject(
                    id = c.getString(0),
                    investigationId = c.getString(1),
                    fullName = c.getString(2),
                    profileUrl = c.getString(3).orEmpty(),
                    organization = c.getString(4).orEmpty(),
                    role = c.getString(5).orEmpty(),
                    industry = c.getString(6).orEmpty(),
                    region = c.getString(7).orEmpty(),
                    additionalContext = c.getString(8).orEmpty(),
                    identityMatch = runCatching { IdentityMatch.valueOf(c.getString(9)) }.getOrDefault(IdentityMatch.INSUFFICIENT_EVIDENCE),
                    identityNotes = c.getString(10).orEmpty()
                )
            }
        }

        val tasks = mutableListOf<PhantomResearchTask>()
        db.rawQuery("SELECT * FROM phantom_research_tasks WHERE investigation_id = ?", arrayOf(investigationId)).use { c ->
            while (c.moveToNext()) {
                tasks.add(PhantomResearchTask(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5).orEmpty(), c.getLong(6)))
            }
        }

        val sources = mutableListOf<PhantomSource>()
        db.rawQuery("SELECT * FROM phantom_sources WHERE investigation_id = ?", arrayOf(investigationId)).use { c ->
            while (c.moveToNext()) {
                sources.add(
                    PhantomSource(
                        c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4),
                        c.getString(5), c.getString(6),
                        runCatching { SourceReliability.valueOf(c.getString(7)) }.getOrDefault(SourceReliability.UNKNOWN),
                        c.getString(8).orEmpty(), c.getLong(9), c.getString(10), c.getString(11).orEmpty()
                    )
                )
            }
        }

        val evidence = mutableListOf<PhantomEvidence>()
        db.rawQuery("SELECT * FROM phantom_evidence WHERE investigation_id = ?", arrayOf(investigationId)).use { c ->
            while (c.moveToNext()) {
                evidence.add(
                    PhantomEvidence(
                        c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4),
                        c.getString(5),
                        runCatching { EvidenceClass.valueOf(c.getString(6)) }.getOrDefault(EvidenceClass.UNVERIFIED),
                        runCatching { SourceReliability.valueOf(c.getString(7)) }.getOrDefault(SourceReliability.UNKNOWN),
                        c.getLong(8), c.getString(9).orEmpty()
                    )
                )
            }
        }

        // Batch-load all claim -> evidence links in a single JOIN (eliminates N+1 queries)
        val claimEvidenceMap = mutableMapOf<String, MutableList<String>>()
        db.rawQuery(
            "SELECT ce.claim_id, ce.evidence_id FROM phantom_claim_evidence ce INNER JOIN phantom_claims c ON ce.claim_id = c.id WHERE c.investigation_id = ?",
            arrayOf(investigationId)
        ).use { ec ->
            while (ec.moveToNext()) {
                claimEvidenceMap.getOrPut(ec.getString(0)) { mutableListOf() }.add(ec.getString(1))
            }
        }

        val claims = mutableListOf<PhantomClaim>()
        db.rawQuery("SELECT * FROM phantom_claims WHERE investigation_id = ?", arrayOf(investigationId)).use { c ->
            while (c.moveToNext()) {
                val claimId = c.getString(0)
                claims.add(
                    PhantomClaim(
                        claimId, c.getString(1), c.getString(2), c.getString(3),
                        runCatching { StatementType.valueOf(c.getString(4)) }.getOrDefault(StatementType.ASSESSMENT),
                        runCatching { EvidenceClass.valueOf(c.getString(5)) }.getOrDefault(EvidenceClass.UNVERIFIED),
                        claimEvidenceMap[claimId].orEmpty(), c.getString(6).orEmpty()
                    )
                )
            }
        }

        val timeline = mutableListOf<PhantomTimelineEvent>()
        db.rawQuery("SELECT * FROM phantom_timeline_events WHERE investigation_id = ? ORDER BY sort_year ASC", arrayOf(investigationId)).use { c ->
            while (c.moveToNext()) {
                timeline.add(
                    PhantomTimelineEvent(
                        c.getString(0), c.getString(1), c.getString(2), c.getInt(3),
                        runCatching { DatePrecision.valueOf(c.getString(4)) }.getOrDefault(DatePrecision.UNKNOWN),
                        c.getString(5), c.getString(6), c.getInt(7) == 1
                    )
                )
            }
        }

        val rels = mutableListOf<PhantomRelationship>()
        db.rawQuery("SELECT * FROM phantom_relationships WHERE investigation_id = ?", arrayOf(investigationId)).use { c ->
            while (c.moveToNext()) {
                rels.add(PhantomRelationship(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5)))
            }
        }

        val audits = mutableListOf<PhantomAuditEvent>()
        db.rawQuery("SELECT * FROM phantom_audit_events WHERE investigation_id = ? ORDER BY timestamp_ms DESC LIMIT 50", arrayOf(investigationId)).use { c ->
            while (c.moveToNext()) {
                audits.add(PhantomAuditEvent(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4)))
            }
        }

        val safeSubject = subject ?: PhantomSubject("sub_${safeInv.id}", safeInv.id, safeInv.title)
        return PhantomDossier(safeInv, safeSubject, tasks, sources, evidence, claims, timeline, rels, audits)
    }

    /** Completely deletes an investigation and all linked records (DPDP right-to-erasure aligned). */
    fun deleteInvestigation(investigationId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                "DELETE FROM phantom_claim_evidence WHERE claim_id IN (SELECT id FROM phantom_claims WHERE investigation_id = ?)",
                arrayOf(investigationId)
            )
            listOf(
                "phantom_audit_events", "phantom_reports", "phantom_relationships",
                "phantom_timeline_events", "phantom_verifications", "phantom_evidence",
                "phantom_claims", "phantom_sources", "phantom_research_tasks",
                "phantom_subjects"
            ).forEach { table ->
                db.delete(table, "investigation_id = ?", arrayOf(investigationId))
            }
            db.delete("phantom_investigations", "id = ?", arrayOf(investigationId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        private const val DB_NAME = "friday_phantom.db"
        private const val DB_VERSION = 1

        @Volatile
        private var INSTANCE: PhantomDatabase? = null

        fun getInstance(context: Context): PhantomDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: PhantomDatabase(context).also { INSTANCE = it }
            }
    }
}
