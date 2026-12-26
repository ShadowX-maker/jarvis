package com.jarvis.assistant.security.domain.scanners

import android.os.Environment
import java.io.File
import java.util.Locale

/**
 * Flags double-extension masquerading (.pdf.apk, .jpg.exe) and risky archive/macro files in Downloads.
 */
object FileExtensionWatcher {

    data class FlaggedFile(val name: String, val path: String, val reason: String, val severity: String)

    private val DOUBLE_EXT = Regex("""\.(pdf|jpg|jpeg|png|mp4|doc|docx|xls|txt)\.(apk|exe|bat|sh|scr|js)$""", RegexOption.IGNORE_CASE)
    private val RISKY_EXTS = setOf("apk", "xapk", "exe", "bat", "sh", "docm", "xlsm", "scr")

    fun scanDownloads(): List<FlaggedFile> {
        val dir = runCatching {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }.getOrNull() ?: return emptyList()
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return emptyList()
        return evaluateFileNames(files)
    }

    internal fun evaluateFileNames(files: Array<File>): List<FlaggedFile> {
        val flagged = mutableListOf<FlaggedFile>()
        for (f in files) {
            if (!f.isFile) continue
            val name = f.name
            val lower = name.lowercase(Locale.US)
            val ext = lower.substringAfterLast('.', "")
            when {
                DOUBLE_EXT.containsMatchIn(lower) ->
                    flagged.add(FlaggedFile(name, f.absolutePath, "Double extension masquerade", "HIGH"))
                ext in RISKY_EXTS ->
                    flagged.add(FlaggedFile(name, f.absolutePath, "Executable/macro file (.$ext)", "MEDIUM"))
            }
        }
        return flagged
    }
}
