package com.jarvis.assistant.system.storage

import android.os.Environment
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import com.jarvis.assistant.system.storage.agi.DevJunkCleaner
import java.io.File

/**
 * Finds exact SHA-256 duplicates across `Download/` & WhatsApp, leftover `.apk` installers (>7 days),
 * old downloads (>30 days), and ranks safe cleanup suggestions with exact MB savings.
 */
object DuplicateAndBloatEngine {

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun buildSafeCleanupPlan(nowMs: Long = System.currentTimeMillis()): List<CleanupSuggestion> {
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }
            .getOrElse { File("/storage/emulated/0") }
        val downloadDir = File(extRoot, Environment.DIRECTORY_DOWNLOADS)
        val waDir = File(extRoot, "Android/media/com.whatsapp/WhatsApp/Media")
        val suggestions = mutableListOf<CleanupSuggestion>()

        // 1. Leftover APKs older than 7 days
        val apkCut = nowMs - 7L * DAY_MS
        val leftoverApks = collectFiles(listOf(downloadDir), maxDepth = 3) {
            it.extension.equals("apk", true) && it.lastModified() in 1L..apkCut
        }
        if (leftoverApks.isNotEmpty()) {
            suggestions.add(
                CleanupSuggestion(
                    category = CleanupCategory.LEFTOVER_APKS,
                    title = "${leftoverApks.size} leftover APK installer(s)",
                    filePaths = leftoverApks.map { it.absolutePath },
                    reclaimableBytes = leftoverApks.sumOf { it.length() },
                    reason = "7+ din purane APK installers in Download/"
                )
            )
        }

        // 2. Exact SHA-256 duplicates (same-size bucket first for speed)
        val dupCandidates = collectFiles(listOf(downloadDir, waDir), maxDepth = 3) {
            it.length() in 100_000L..(120L * 1024L * 1024L)
        }
        val duplicateFiles = findExactDuplicates(dupCandidates)
        if (duplicateFiles.isNotEmpty()) {
            suggestions.add(
                CleanupSuggestion(
                    category = CleanupCategory.EXACT_DUPLICATES,
                    title = "${duplicateFiles.size} exact duplicate file(s)",
                    filePaths = duplicateFiles.map { it.absolutePath },
                    reclaimableBytes = duplicateFiles.sumOf { it.length() },
                    reason = "Exact SHA-256 match (1 original safe rakha jayega)"
                )
            )
        }

        // 3. Dev & temp junk
        val devJunk = DevJunkCleaner.scan()
        if (devJunk.files.isNotEmpty()) {
            suggestions.add(
                CleanupSuggestion(
                    category = CleanupCategory.DEV_JUNK,
                    title = "${devJunk.files.size} temp/log/partial junk file(s)",
                    filePaths = devJunk.files.map { it.absolutePath },
                    reclaimableBytes = devJunk.totalBytes,
                    reason = "Zero source code touched — sirf .tmp/.log/.part/.apk"
                )
            )
        }

        // 4. Old Downloads (>30d, non-code/non-pdf)
        val oldCut = nowMs - 30L * DAY_MS
        val protectedExts = setOf("pdf", "docx", "doc", "kt", "java", "py", "xlsx", "pptx")
        val oldDownloads = collectFiles(listOf(downloadDir), maxDepth = 2) {
            it.lastModified() in 1L..oldCut && it.extension.lowercase() !in protectedExts
        }
        if (oldDownloads.isNotEmpty()) {
            suggestions.add(
                CleanupSuggestion(
                    category = CleanupCategory.OLD_DOWNLOADS,
                    title = "${oldDownloads.size} old download(s) (>30 days)",
                    filePaths = oldDownloads.map { it.absolutePath },
                    reclaimableBytes = oldDownloads.sumOf { it.length() },
                    reason = "Documents & code safe rakhe gaye hain"
                )
            )
        }

        return suggestions.sortedByDescending { it.reclaimableBytes }
    }

    /**
     * Pure JVM exact SHA-256 duplicate finder (keeps the oldest/original file, returns extras).
     */
    fun findExactDuplicates(files: List<File>): List<File> {
        val extras = mutableListOf<File>()
        val bySize = files.filter { it.isFile && it.canRead() }.groupBy { it.length() }
        for ((_, sameSizeGroup) in bySize) {
            if (sameSizeGroup.size < 2) continue
            val byHash = mutableMapOf<String, MutableList<File>>()
            for (f in sameSizeGroup) {
                val hash = FileOperationsEngine.computeSha256(f) ?: continue
                byHash.getOrPut(hash) { mutableListOf() }.add(f)
            }
            for ((_, dupGroup) in byHash) {
                if (dupGroup.size >= 2) {
                    val ordered = dupGroup.sortedBy { it.lastModified() }
                    extras.addAll(ordered.drop(1))
                }
            }
        }
        return extras
    }

    private fun collectFiles(roots: List<File>, maxDepth: Int, predicate: (File) -> Boolean): List<File> {
        val out = mutableListOf<File>()
        val cap = 1_500
        for (root in roots) {
            if (!root.exists() || !root.isDirectory) continue
            runCatching {
                root.walkTopDown().maxDepth(maxDepth).forEach { f ->
                    if (out.size >= cap) return@forEach
                    if (f.isFile && !f.name.startsWith(".") && predicate(f)) {
                        out.add(f)
                    }
                }
            }
        }
        return out
    }
}
