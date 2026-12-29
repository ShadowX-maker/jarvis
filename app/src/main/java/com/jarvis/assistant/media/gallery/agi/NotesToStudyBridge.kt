package com.jarvis.assistant.media.gallery.agi

import android.content.Context
import android.os.Environment
import com.google.gson.JsonObject
import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Converts OCR text from whiteboard/notebook photos into structured Markdown revision notes
 * saved inside `Documents/FRIDAY/notes/`. 100% offline, 0 LLM tokens.
 */
object NotesToStudyBridge {

    data class NoteExportResult(
        val success: Boolean,
        val message: String,
        val filePath: String? = null,
        val markdown: String = ""
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("success", success)
            addProperty("message", message)
            filePath?.let { addProperty("file_path", it) }
            if (markdown.isNotBlank()) addProperty("preview", markdown.take(400))
        }
    }

    /**
     * Pure-Kotlin formatter converting raw OCR / photo text into structured Markdown notes.
     */
    fun formatToMarkdown(
        title: String,
        rawText: String,
        sourceName: String,
        timestampMs: Long = System.currentTimeMillis()
    ): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(timestampMs))
        val lines = rawText
            .lines()
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.length >= 2 }

        val sb = StringBuilder()
        sb.appendLine("# $title")
        sb.appendLine()
        sb.appendLine("- **Source:** $sourceName")
        sb.appendLine("- **Created:** $dateStr")
        sb.appendLine()
        sb.appendLine("## Key Points")
        sb.appendLine()

        if (lines.isEmpty()) {
            sb.appendLine("- *(No OCR text extracted yet — open the photo or run visual read to capture text.)*")
        } else {
            for (line in lines) {
                val cleaned = line.removePrefix("-").removePrefix("•").removePrefix("*").trim()
                if (cleaned.endsWith(":") && cleaned.length < 48) {
                    sb.appendLine()
                    sb.appendLine("### ${cleaned.removeSuffix(":")}")
                    sb.appendLine()
                } else {
                    sb.appendLine("- $cleaned")
                }
            }
        }
        return sb.toString().trim() + "\n"
    }

    fun exportPhotoToNotes(
        context: Context,
        item: GalleryIndexEntity,
        overrideText: String? = null
    ): NoteExportResult {
        val sourceText = overrideText?.takeIf { it.isNotBlank() } ?: item.ocrText
        val cleanBase = item.displayName.substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(40)
            .ifBlank { "photo_note_${item.mediaId}" }

        val title = cleanBase.replace('_', ' ').trim().replaceFirstChar { it.uppercase() }
        val markdown = formatToMarkdown(title, sourceText, item.displayName, item.dateTakenMs)

        return runCatching {
            val docsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                "FRIDAY/notes"
            )
            if (!docsDir.exists()) docsDir.mkdirs()
            val outFile = File(docsDir, "${cleanBase}_${System.currentTimeMillis() % 10000}.md")
            outFile.writeText(markdown)
            NoteExportResult(
                success = true,
                message = "Study notes saved: ${outFile.name}",
                filePath = outFile.absolutePath,
                markdown = markdown
            )
        }.getOrElse { e ->
            // Fallback to app-private notes dir if scoped storage blocks public Documents write.
            runCatching {
                val privateDir = File(context.filesDir, "notes").apply { mkdirs() }
                val outFile = File(privateDir, "${cleanBase}.md")
                outFile.writeText(markdown)
                NoteExportResult(
                    success = true,
                    message = "Study notes saved to private vault: ${outFile.name}",
                    filePath = outFile.absolutePath,
                    markdown = markdown
                )
            }.getOrElse {
                NoteExportResult(false, "Notes save error: ${e.message ?: "storage unavailable"}")
            }
        }
    }
}
