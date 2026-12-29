package com.jarvis.assistant.core.pipelines

import android.content.Context
import com.google.gson.JsonObject
import com.jarvis.assistant.media.gallery.agi.NotesToStudyBridge
import com.jarvis.assistant.media.gallery.agi.ReceiptExpenseExtractor
import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity
import com.jarvis.assistant.security.sovereign.DecisionAuditTrail
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import com.jarvis.assistant.system.filemanager.SafeArchiveEngine
import java.io.File

/**
 * v10.0 Cross-Brain Autonomous Pipelines (100% local, 0 LLM tokens):
 * 1. Malicious Drop Quarantine (`.apk`/`.zip` double-ext + Zip-Slip/Bomb inspection -> quarantine preview)
 * 2. Receipt -> Expense Ledger pipeline
 * 3. Whiteboard -> Study Pack Markdown pipeline
 */
object CrossBrainPipelines {

    enum class DropRiskLevel {
        SAFE,
        CAUTION,
        CRITICAL
    }

    data class QuarantineAssessment(
        val filePath: String,
        val fileName: String,
        val riskLevel: DropRiskLevel,
        val reasons: List<String>,
        val recommendQuarantine: Boolean
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("file_name", fileName)
            addProperty("risk_level", riskLevel.name)
            addProperty("recommend_quarantine", recommendQuarantine)
            addProperty("reason", reasons.joinToString("; "))
        }
    }

    private val DOUBLE_EXT_REGEX = Regex(
        "\\.(pdf|jpg|jpeg|png|mp4|docx?|txt)\\.(apk|xapk|exe|bat|sh)$",
        RegexOption.IGNORE_CASE
    )

    /**
     * Pipeline 1: Inspect a newly dropped `.apk` or `.zip` without extracting it.
     */
    fun inspectDroppedFile(file: File): QuarantineAssessment {
        val reasons = mutableListOf<String>()
        var level = DropRiskLevel.SAFE

        if (DOUBLE_EXT_REGEX.containsMatchIn(file.name)) {
            level = DropRiskLevel.CRITICAL
            reasons.add("Double-extension disguised executable/APK")
        }

        if (file.extension.equals("zip", ignoreCase = true) && file.exists() && file.isFile) {
            val preview = SafeArchiveEngine.previewArchive(file)
            if (preview.hasZipSlipEntry) {
                level = DropRiskLevel.CRITICAL
                reasons.add("Zip-Slip path traversal entry detected")
            }
            if (preview.riskyEntries.isNotEmpty()) {
                if (level != DropRiskLevel.CRITICAL) level = DropRiskLevel.CAUTION
                reasons.add("Risky archive entries: ${preview.riskyEntries.take(3).joinToString(", ")}")
            }
        }

        if (reasons.isEmpty()) {
            reasons.add("No disguised extension or archive traversal found")
        }

        return QuarantineAssessment(
            filePath = file.absolutePath,
            fileName = file.name,
            riskLevel = level,
            reasons = reasons,
            recommendQuarantine = level == DropRiskLevel.CRITICAL
        )
    }

    /**
     * Move a flagged file into an isolated `FRIDAY_Quarantine/` folder ONLY after explicit confirmation.
     */
    fun quarantineFile(context: Context, file: File, userConfirmed: Boolean): JsonObject {
        if (!userConfirmed) {
            return JsonObject().apply {
                addProperty("success", false)
                addProperty("requires_confirmation", true)
                addProperty("message", "Quarantine move requires Boss confirmation (user_confirmed=true).")
            }
        }
        val ops = FileOperationsEngine(context)
        val qDir = File(context.filesDir, "FRIDAY_Quarantine").apply { mkdirs() }
        val res = ops.copyOrMoveFiles(listOf(file), qDir, isMove = true)
        if (res.success) {
            DecisionAuditTrail.getInstance(context).log(
                DecisionAuditTrail.DecisionRecord(
                    module = "CrossBrainPipelines",
                    actionTaken = "quarantine_file",
                    confidence = 0.95f,
                    taintLevel = "TRUSTED_USER",
                    reasoningSummary = "Quarantined suspicious file ${file.name}"
                )
            )
        }
        return res.toJson()
    }

    /**
     * Pipeline 2: Receipt screenshot -> Expense Ledger sync.
     */
    fun runReceiptToLedger(context: Context, items: List<GalleryIndexEntity>): Int =
        ReceiptExpenseExtractor.syncReceiptsToLedger(context, items).size

    /**
     * Pipeline 3: Whiteboard photo -> Markdown Study Pack in `Documents/FRIDAY/notes/`.
     */
    fun runWhiteboardToStudyPack(context: Context, item: GalleryIndexEntity): NotesToStudyBridge.NoteExportResult =
        NotesToStudyBridge.exportPhotoToNotes(context, item)
}
