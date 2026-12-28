package com.jarvis.assistant.tools

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.data.JarvisPreferences
import java.util.Locale
import kotlin.math.min

/**
 * #4 On-Device Document / PDF Brain (Local SAF RAG).
 * Indexes text/markdown/csv/json/log files and extracts readable text runs from standard PDFs
 * strictly inside the user's SAF-picked Documents folder — zero MANAGE_EXTERNAL_STORAGE.
 */
object DocBrainIndexer {

    private const val PREFS_NAME = "jarvis_doc_brain"
    private const val KEY_CHUNKS = "chunks_json"
    private const val KEY_INDEXED_AT = "indexed_at_ms"
    private const val KEY_DOC_COUNT = "doc_count"

    private const val MAX_DOCS = 60
    private const val MAX_FILE_BYTES = 192 * 1024
    private const val MAX_DOC_CHARS = 4800
    private const val CHUNK_SIZE = 420
    private const val CHUNK_OVERLAP = 80
    private const val MAX_RESULTS = 5

    data class DocChunk(
        val fileName: String,
        val snippet: String,
        val chunkIndex: Int
    )

    fun indexFolder(context: Context, prefs: JarvisPreferences): JsonObject {
        val treeUriStr = prefs.getDocsFolderUri()
            ?: return fail(
                "docs_folder_not_set",
                "Pick a folder once in Friday Settings -> Security Center -> Documents Folder."
            )

        val treeUri = runCatching { Uri.parse(treeUriStr) }.getOrNull()
            ?: return fail("invalid_folder_uri", "Re-select your Documents folder in Security Center.")

        val chunks = mutableListOf<DocChunk>()
        var filesRead = 0
        var scannedPdfCount = 0

        runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            walkAndIndex(
                context = context,
                treeUri = treeUri,
                parentDocId = rootDocId,
                depth = 0,
                maxDepth = 2,
                outChunks = chunks,
                onFileIndexed = { filesRead++ },
                onUnreadablePdf = { scannedPdfCount++ }
            )
        }.onFailure { err ->
            return fail("docs_index_error", err.message ?: "Failed to index Documents folder.")
        }

        val arr = JsonArray()
        chunks.forEach { c ->
            arr.add(
                JsonObject().apply {
                    addProperty("f", c.fileName)
                    addProperty("s", c.snippet)
                    addProperty("i", c.chunkIndex)
                }
            )
        }

        val nowMs = System.currentTimeMillis()
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CHUNKS, arr.toString())
            .putLong(KEY_INDEXED_AT, nowMs)
            .putInt(KEY_DOC_COUNT, filesRead)
            .apply()

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("docs_indexed", filesRead)
            addProperty("chunks_indexed", chunks.size)
            if (scannedPdfCount > 0) {
                addProperty("unreadable_or_scanned_pdfs", scannedPdfCount)
            }
            addProperty(
                "message",
                "Indexed $filesRead document(s) into ${chunks.size} searchable snippet(s)." +
                    if (scannedPdfCount > 0) " ($scannedPdfCount PDF(s) appear compressed/scanned and need OCR.)" else ""
            )
        }
    }

    fun search(context: Context, prefs: JarvisPreferences, rawQuery: String): JsonObject {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return fail("empty_query", "Provide a question or keywords to search your indexed documents.")
        }

        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!sp.contains(KEY_CHUNKS)) {
            val indexed = indexFolder(context, prefs)
            if (indexed.get("ok")?.asBoolean != true) return indexed
        }

        val raw = sp.getString(KEY_CHUNKS, "[]").orEmpty()
        val stored = runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val o = el.asJsonObject
                    DocChunk(
                        fileName = o.get("f").asString,
                        snippet = o.get("s").asString,
                        chunkIndex = o.get("i").asInt
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())

        val ranked = scoreAndRank(stored, query, MAX_RESULTS)
        val matches = JsonArray()
        for ((chunk, score) in ranked) {
            val safeSnippet = com.jarvis.assistant.agents.PromptGuardAgent.sanitize(
                chunk.snippet, "doc_brain:${chunk.fileName}", 360
            ).text
            matches.add(
                JsonObject().apply {
                    addProperty("file", chunk.fileName)
                    addProperty("score", score)
                    addProperty("snippet", safeSnippet)
                }
            )
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("query", query)
            addProperty("total_indexed_docs", sp.getInt(KEY_DOC_COUNT, 0))
            addProperty("match_count", matches.size())
            add("matches", matches)
            if (matches.size() == 0) {
                addProperty("message", "No matching text found for '$query' in indexed documents.")
            }
        }
    }

    internal fun scoreAndRank(
        chunks: List<DocChunk>,
        query: String,
        limit: Int
    ): List<Pair<DocChunk, Int>> {
        val tokens = query.lowercase(Locale.US)
            .split(Regex("""[^a-z0-9\u0900-\u097f]+"""))
            .filter { it.length >= 2 }
            .distinct()
        if (tokens.isEmpty()) return emptyList()

        return chunks.mapNotNull { c ->
            val nameLow = c.fileName.lowercase(Locale.US)
            val textLow = c.snippet.lowercase(Locale.US)
            var score = 0
            for (tok in tokens) {
                if (nameLow.contains(tok)) score += 3
                val occurrences = textLow.windowed(tok.length, 1).count { it == tok }
                if (occurrences > 0) score += min(occurrences, 5) * 2
            }
            if (score > 0) c to score else null
        }
            .sortedByDescending { it.second }
            .take(limit)
    }

    internal fun chunkText(fileName: String, rawText: String): List<DocChunk> {
        val clean = rawText.replace(Regex("""\s+"""), " ").trim().take(MAX_DOC_CHARS)
        if (clean.isEmpty()) return emptyList()
        val out = mutableListOf<DocChunk>()
        var start = 0
        var idx = 0
        while (start < clean.length) {
            val end = min(start + CHUNK_SIZE, clean.length)
            out.add(DocChunk(fileName = fileName, snippet = clean.substring(start, end), chunkIndex = idx))
            if (end == clean.length) break
            start = (end - CHUNK_OVERLAP).coerceAtLeast(start + 1)
            idx++
        }
        return out
    }

    internal fun extractReadablePdfRuns(bytes: ByteArray): String {
        val latin = String(bytes, Charsets.ISO_8859_1)
        val regex = Regex("""\(([^()\\]{4,180})\)""")
        val pieces = regex.findAll(latin)
            .map { it.groupValues[1] }
            .filter { s -> s.count { it.isLetterOrDigit() || it == ' ' } >= s.length * 0.72 }
            .take(120)
            .toList()
        return pieces.joinToString(" ").trim()
    }

    private fun walkAndIndex(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        depth: Int,
        maxDepth: Int,
        outChunks: MutableList<DocChunk>,
        onFileIndexed: () -> Unit,
        onUnreadablePdf: () -> Unit
    ) {
        if (depth > maxDepth || outChunks.size >= MAX_DOCS * 8) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

            var docsSeen = 0
            while (cursor.moveToNext() && docsSeen < MAX_DOCS) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L

                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    walkAndIndex(context, treeUri, docId, depth + 1, maxDepth, outChunks, onFileIndexed, onUnreadablePdf)
                    continue
                }
                if (size > MAX_FILE_BYTES) continue

                val lower = name.lowercase(Locale.US)
                val isText = mime.startsWith("text/") ||
                    lower.endsWith(".txt") || lower.endsWith(".md") ||
                    lower.endsWith(".csv") || lower.endsWith(".json") || lower.endsWith(".log")
                val isPdf = mime == "application/pdf" || lower.endsWith(".pdf")
                if (!isText && !isPdf) continue

                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val bytes = runCatching {
                    context.contentResolver.openInputStream(docUri)?.use { it.readBytes() }
                }.getOrNull() ?: continue

                val extracted = if (isPdf) {
                    val text = extractReadablePdfRuns(bytes)
                    if (text.length < 24) {
                        onUnreadablePdf()
                        ""
                    } else text
                } else {
                    String(bytes, Charsets.UTF_8)
                }

                if (extracted.isNotBlank()) {
                    outChunks.addAll(chunkText(name, extracted))
                    onFileIndexed()
                    docsSeen++
                }
            }
        }
    }

    private fun fail(error: String, hint: String): JsonObject {
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", error)
            addProperty("hint", hint)
        }
    }
}
