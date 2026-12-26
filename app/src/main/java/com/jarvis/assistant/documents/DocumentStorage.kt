package com.jarvis.assistant.documents

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

/**
 * Manages generated documents inside app-accessible Documents/FRIDAY/ folder,
 * exposes reactive latest/recent documents for in-app preview cards, and builds
 * secure FileProvider URIs for Open/Share/WhatsApp dispatch.
 */
object DocumentStorage {

    private val _recentDocs = MutableStateFlow<List<GeneratedDocument>>(emptyList())
    val recentDocs: StateFlow<List<GeneratedDocument>> = _recentDocs.asStateFlow()

    private val _latestDoc = MutableStateFlow<GeneratedDocument?>(null)
    val latestDoc: StateFlow<GeneratedDocument?> = _latestDoc.asStateFlow()

    fun getOutputDir(context: Context): File {
        val scoped = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
        val dir = File(scoped ?: context.filesDir, "FRIDAY")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun safeFileName(title: String, format: DocumentFormat): String {
        val slug = title.lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9]+"""), "_")
            .trim('_')
            .take(40)
            .ifBlank { "friday_report" }
        return "${slug}_${System.currentTimeMillis() % 100000}.${format.extension}"
    }

    fun recordGenerated(doc: GeneratedDocument) {
        _latestDoc.value = doc
        val updated = (listOf(doc) + _recentDocs.value.filterNot { it.absolutePath == doc.absolutePath }).take(15)
        _recentDocs.value = updated
    }

    fun dismissLatest() {
        _latestDoc.value = null
    }

    fun loadExistingFromDisk(context: Context) {
        val dir = getOutputDir(context)
        val existing = runCatching {
            dir.listFiles()
                ?.filter { it.isFile && it.length() > 0L }
                ?.sortedByDescending { it.lastModified() }
                ?.take(15)
                ?.map { f ->
                    GeneratedDocument(
                        fileName = f.name,
                        absolutePath = f.absolutePath,
                        format = DocumentFormat.fromString(f.extension),
                        title = f.nameWithoutExtension.replace('_', ' ').replaceFirstChar { it.uppercase() },
                        summary = "Saved in Documents/FRIDAY",
                        sizeBytes = f.length(),
                        createdAtMs = f.lastModified()
                    )
                }.orEmpty()
        }.getOrDefault(emptyList())
        if (existing.isNotEmpty()) {
            _recentDocs.value = existing
        }
    }

    fun findByNameOrLatest(context: Context, query: String?): GeneratedDocument? {
        val clean = query?.trim().orEmpty()
        if (clean.isEmpty()) return _latestDoc.value ?: _recentDocs.value.firstOrNull()
        val memHit = _recentDocs.value.firstOrNull {
            it.fileName.contains(clean, true) || it.title.contains(clean, true)
        }
        if (memHit != null) return memHit
        val diskHit = getOutputDir(context).listFiles()?.firstOrNull {
            it.isFile && it.name.contains(clean, true)
        } ?: return null
        val fmt = DocumentFormat.fromString(diskHit.extension)
        return GeneratedDocument(
            fileName = diskHit.name,
            absolutePath = diskHit.absolutePath,
            format = fmt,
            title = diskHit.nameWithoutExtension,
            summary = "Saved in Documents/FRIDAY",
            sizeBytes = diskHit.length(),
            createdAtMs = diskHit.lastModified()
        )
    }

    fun getShareUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun openDocument(context: Context, doc: GeneratedDocument): Result<Unit> = runCatching {
        val file = File(doc.absolutePath)
        require(file.exists()) { "Document file not found." }
        val uri = getShareUri(context, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, doc.format.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open ${doc.fileName}"))
    }

    fun shareDocument(context: Context, doc: GeneratedDocument): Result<Unit> = runCatching {
        val file = File(doc.absolutePath)
        require(file.exists()) { "Document file not found." }
        val uri = getShareUri(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = doc.format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, doc.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${doc.fileName}"))
    }
}
