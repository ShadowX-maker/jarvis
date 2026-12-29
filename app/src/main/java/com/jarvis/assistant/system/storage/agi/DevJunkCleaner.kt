package com.jarvis.assistant.system.storage.agi

import android.os.Environment
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import java.io.File
import java.util.Locale

/**
 * Categorizes leftover `.apk`, `.log`, `.tmp`, `.part`, `.crdownload` files inside `Download/`
 * and `Documents/` while strictly NEVER touching `.pdf`, `.docx`, `.kt`, `.py`, or user source code.
 */
object DevJunkCleaner {

    private val JUNK_EXTENSIONS = setOf("apk", "log", "tmp", "temp", "part", "crdownload", "bak")
    private val PROTECTED_EXTENSIONS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "kt", "java", "py", "js", "ts", "html", "css", "json", "xml", "md", "sql", "c", "cpp", "rs", "go"
    )

    data class JunkScanResult(
        val files: List<File>,
        val categoryBreakdown: Map<String, Long>,
        val totalBytes: Long
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("file_count", files.size)
            addProperty("total_bytes", totalBytes)
            addProperty("total_human", FileOperationsEngine.formatBytes(totalBytes))
            val cats = JsonObject()
            categoryBreakdown.forEach { (k, v) -> cats.addProperty(k, v) }
            add("breakdown", cats)
            val arr = JsonArray()
            files.take(15).forEach { arr.add(it.name) }
            add("sample_files", arr)
        }
    }

    /**
     * Pure JVM classifier directly unit-testable.
     */
    fun isSafeJunkFile(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty() || ext in PROTECTED_EXTENSIONS) return false
        return ext in JUNK_EXTENSIONS
    }

    fun scan(customRoots: List<File>? = null): JunkScanResult {
        val roots = customRoots ?: run {
            val extRoot = runCatching { Environment.getExternalStorageDirectory() }
                .getOrElse { File("/storage/emulated/0") }
            listOf(
                File(extRoot, Environment.DIRECTORY_DOWNLOADS),
                File(extRoot, Environment.DIRECTORY_DOCUMENTS)
            )
        }

        val junk = mutableListOf<File>()
        val breakdown = linkedMapOf<String, Long>()
        var total = 0L

        for (root in roots) {
            if (!root.exists() || !root.isDirectory) continue
            runCatching {
                root.walkTopDown().maxDepth(3).forEach { f ->
                    if (!f.isFile || f.name.startsWith(".")) return@forEach
                    if (isSafeJunkFile(f.name)) {
                        val size = f.length()
                        val ext = f.extension.uppercase(Locale.ROOT)
                        junk.add(f)
                        breakdown[ext] = (breakdown[ext] ?: 0L) + size
                        total += size
                    }
                }
            }
        }

        return JunkScanResult(
            files = junk.sortedByDescending { it.length() },
            categoryBreakdown = breakdown,
            totalBytes = total
        )
    }
}
