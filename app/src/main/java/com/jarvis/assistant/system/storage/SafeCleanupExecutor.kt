package com.jarvis.assistant.system.storage

import android.content.Context
import com.jarvis.assistant.security.sovereign.DecisionAuditTrail
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import java.io.File

/**
 * Confirm-gated cleanup executor.
 * NEVER deletes anything unless `userConfirmed == true`.
 * Logs reclaimed MB into `DecisionAuditTrail`.
 */
object SafeCleanupExecutor {

    fun execute(
        context: Context?,
        suggestion: CleanupSuggestion,
        userConfirmed: Boolean
    ): CleanupExecutionResult {
        if (!userConfirmed) {
            return CleanupExecutionResult(
                success = false,
                message = "Cleanup blocked: Boss ka explicit confirmation (user_confirmed=true) zaroori hai. " +
                    "${suggestion.filePaths.size} files (${FileOperationsEngine.formatBytes(suggestion.reclaimableBytes)}) safe hain.",
                requiresConfirmation = true
            )
        }

        var deleted = 0
        var reclaimed = 0L
        for (path in suggestion.filePaths) {
            val file = File(path)
            if (!file.exists() || !file.isFile) continue
            val size = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                deleted++
                reclaimed += size
            }
        }

        if (deleted > 0 && context != null) {
            runCatching {
                DecisionAuditTrail.getInstance(context).log(
                    DecisionAuditTrail.DecisionRecord(
                        module = "SafeCleanupExecutor",
                        actionTaken = "cleanup_${suggestion.category.name.lowercase()}",
                        confidence = 1.0f,
                        taintLevel = "TRUSTED_USER",
                        reasoningSummary = "User-confirmed cleanup deleted $deleted file(s), freed ${FileOperationsEngine.formatBytes(reclaimed)}"
                    )
                )
            }
        }

        return CleanupExecutionResult(
            success = deleted > 0,
            message = if (deleted > 0) {
                "Cleaned $deleted file(s) · Freed ${FileOperationsEngine.formatBytes(reclaimed)}!"
            } else {
                "Koi file delete nahi hui (already removed ya scoped storage restriction)."
            },
            deletedCount = deleted,
            reclaimedBytes = reclaimed
        )
    }
}
