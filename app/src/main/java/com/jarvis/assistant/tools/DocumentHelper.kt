package com.jarvis.assistant.tools

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Privacy-safe document search inside a single user-selected folder via Android SAF.
 * Never requests MANAGE_EXTERNAL_STORAGE.
 */
object DocumentHelper {

    private const val MAX_RESULTS = 20
    private const val MAX_TEXT_BYTES = 64 * 1024
    private const val MAX_SNIPPET_CHARS = 360

    fun searchFiles(context: Context, prefs: JarvisPreferences, rawQuery: String): JsonObject {
        val treeUriStr = prefs.getDocsFolderUri()
            ?: return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "docs_folder_not_set")
                addProperty(
                    "hint",
                    "Ask the user to pick a folder once in Friday Settings -> Privacy Shield -> Documents folder."
                )
            }

        val query = rawQuery.trim().lowercase(Locale.US)
        val treeUri = runCatching { Uri.parse(treeUriStr) }.getOrNull()
            ?: return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "invalid_folder_uri")
                addProperty("hint", "Ask the user to re-select the documents folder in Privacy Shield.")
            }

        val matches = JsonArray()
        var totalScanned = 0
        val fmt = SimpleDateFormat("MMM d, yyyy", Locale.US)

        runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            scanFolder(
                context = context,
                treeUri = treeUri,
                parentDocId = rootDocId,
                query = query,
                depth = 0,
                maxDepth = 2,
                matches = matches,
                dateFmt = fmt,
                onScan = { totalScanned++ }
            )
        }.onFailure { err ->
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("error", "docs_read_error")
                addProperty("hint", err.message ?: "Could not read the selected folder. Re-select it in Privacy Shield.")
            }
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", matches.size())
            addProperty("scanned", totalScanned)
            add("files", matches)
            if (matches.size() == 0) {
                addProperty("message", "No matching files found for '$rawQuery'.")
            }
        }
    }

    private fun scanFolder(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        query: String,
        depth: Int,
        maxDepth: Int,
        matches: JsonArray,
        dateFmt: SimpleDateFormat,
        onScan: () -> Unit
    ) {
        if (matches.size() >= MAX_RESULTS || depth > maxDepth) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (cursor.moveToNext() && matches.size() < MAX_RESULTS) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                val modified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                onScan()

                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (depth < maxDepth) {
                        scanFolder(context, treeUri, docId, query, depth + 1, maxDepth, matches, dateFmt, onScan)
                    }
                    continue
                }

                if (query.isEmpty() || name.lowercase(Locale.US).contains(query)) {
                    val item = JsonObject().apply {
                        addProperty("name", name)
                        addProperty("mime", mime)
                        addProperty("size_kb", (size / 1024L).coerceAtLeast(1L))
                        if (modified > 0L) addProperty("modified", dateFmt.format(Date(modified)))
                    }
                    if (isPlainTextFile(name, mime) && size in 1..MAX_TEXT_BYTES.toLong()) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        readSnippet(context, docUri)?.let { snippet ->
                            item.addProperty("snippet", snippet)
                        }
                    }
                    matches.add(item)
                }
            }
        }
    }

    private fun readSnippet(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(MAX_SNIPPET_CHARS * 2)
                val read = stream.read(buf)
                if (read <= 0) null
                else {
                    val text = String(buf, 0, read, Charsets.UTF_8).replace(Regex("""\s+"""), " ").trim()
                    if (BlockedApps.isSensitiveTextInput(false, "", text)) null
                    else text.take(MAX_SNIPPET_CHARS)
                }
            }
        }.getOrNull()
    }

    private fun isPlainTextFile(name: String, mime: String): Boolean {
        val lower = name.lowercase(Locale.US)
        return mime.startsWith("text/") ||
            lower.endsWith(".txt") ||
            lower.endsWith(".md") ||
            lower.endsWith(".csv")
    }
}
