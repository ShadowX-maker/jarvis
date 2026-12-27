package com.jarvis.assistant.files

import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.jarvis.assistant.documents.DocumentStorage
import com.jarvis.assistant.voice.accuracy.CommandIntentParser
import java.io.File
import java.util.Locale

/**
 * Multi-source smart file, folder, media, and installed-app finder.
 * Queries MediaStore (Files/Downloads/Audio), Documents/FRIDAY/, optional full storage
 * (when MANAGE_EXTERNAL_STORAGE is granted), and PackageManager.getInstalledApplications().
 */
object SmartFileFinder {

    data class SearchResult(
        val matches: List<SmartFileMatch>,
        val needsDisambiguation: Boolean
    )

    fun search(
        context: Context,
        query: String,
        category: FileCategory = FileCategory.ANY,
        recencyHint: String = "",
        maxResults: Int = 5
    ): SearchResult {
        val cleanQ = query.trim()
        val nowMs = System.currentTimeMillis()
        val candidates = mutableListOf<SmartFileMatch>()

        if (category == FileCategory.APP || category == FileCategory.ANY) {
            candidates += searchInstalledApps(context, cleanQ)
        }
        if (category != FileCategory.APP) {
            candidates += searchFridayDocs(context)
            candidates += searchMediaStore(context, category)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()) {
                candidates += searchExternalFoldersShallow(cleanQ, maxFiles = 250)
            }
        }

        val scored = candidates
            .distinctBy { if (it.packageName != null) "app:${it.packageName}" else "${it.name}:${it.sizeBytes}" }
            .map { item ->
                val score = scoreMatch(
                    name = item.name,
                    parentOrPath = item.path,
                    itemCategory = item.category,
                    lastModified = item.lastModified,
                    query = cleanQ,
                    requestedCategory = category,
                    recencyHint = recencyHint,
                    nowMs = nowMs
                )
                item.copy(matchScore = score)
            }
            .filter { cleanQ.isBlank() || it.matchScore >= 0.28f }
            .sortedWith(compareByDescending<SmartFileMatch> { it.matchScore }.thenByDescending { it.lastModified })
            .take(maxResults.coerceIn(1, 10))

        val ambiguous = scored.size >= 2 && (scored[0].matchScore - scored[1].matchScore) < 0.14f
        return SearchResult(scored, ambiguous)
    }

    /** Pure ranking function directly testable on JVM. */
    fun scoreMatch(
        name: String,
        parentOrPath: String,
        itemCategory: FileCategory,
        lastModified: Long,
        query: String,
        requestedCategory: FileCategory,
        recencyHint: String,
        nowMs: Long
    ): Float {
        var score = 0f
        val qLower = query.lowercase(Locale.US).trim()
        val nameLower = name.lowercase(Locale.US)
        val pathLower = parentOrPath.lowercase(Locale.US)
        val stem = nameLower.substringBeforeLast('.')

        if (qLower.isBlank()) {
            score += 0.35f
        } else {
            if (stem == qLower || nameLower == qLower) score += 1.0f
            else if (nameLower.contains(qLower)) score += 0.72f
            else if (pathLower.contains(qLower)) score += 0.42f

            val tokens = qLower.split(Regex("""[\s_\-.,]+""")).filter { it.length >= 2 }
            if (tokens.isNotEmpty()) {
                val hits = tokens.count { tok -> nameLower.contains(tok) || pathLower.contains(tok) }
                score += 0.45f * (hits.toFloat() / tokens.size.toFloat())
            }
            score += 0.30f * CommandIntentParser.similarity(stem, qLower)
        }

        if (requestedCategory != FileCategory.ANY && itemCategory == requestedCategory) {
            score += 0.25f
        }

        val hint = recencyHint.lowercase(Locale.US)
        val ageHours = ((nowMs - lastModified).coerceAtLeast(0L)) / 3_600_000.0
        when {
            (hint.contains("aaj") || hint.contains("today") || hint.contains("latest") || hint.contains("abhi")) && ageHours <= 24.0 -> score += 0.30f
            (hint.contains("kal") || hint.contains("yesterday")) && ageHours in 18.0..54.0 -> score += 0.25f
            ageHours <= 72.0 -> score += 0.08f
        }
        return score
    }

    private fun searchFridayDocs(context: Context): List<SmartFileMatch> = runCatching {
        val dir = DocumentStorage.getOutputDir(context)
        dir.listFiles()?.filter { it.isFile }?.map { f ->
            SmartFileMatch(
                id = "friday:${f.absolutePath}",
                name = f.name,
                path = f.absolutePath,
                uri = Uri.fromFile(f).toString(),
                mimeType = mimeFromName(f.name),
                sizeBytes = f.length(),
                lastModified = f.lastModified(),
                category = FileCategory.fromFileName(f.name),
                matchScore = 0f
            )
        }.orEmpty()
    }.getOrDefault(emptyList())

    private fun searchMediaStore(context: Context, category: FileCategory): List<SmartFileMatch> {
        val results = mutableListOf<SmartFileMatch>()
        val contentUri = when (category) {
            FileCategory.AUDIO_MUSIC -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            FileCategory.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            FileCategory.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Files.getContentUri("external")
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED
        )
        val sort = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        runCatching {
            context.contentResolver.query(contentUri, projection, null, null, sort)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val pathIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                var count = 0
                while (cursor.moveToNext() && count < 220) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    if (name.isBlank()) continue
                    val relPath = if (pathIdx >= 0) cursor.getString(pathIdx).orEmpty() else ""
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty().ifBlank { mimeFromName(name) } else mimeFromName(name)
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val modified = if (modIdx >= 0) cursor.getLong(modIdx) * 1000L else 0L
                    val itemUri = ContentUris.withAppendedId(contentUri, id)
                    val cat = FileCategory.fromFileName(name)
                    if (category != FileCategory.ANY && category != FileCategory.FOLDER && cat != category) continue
                    results += SmartFileMatch(
                        id = "ms:$id",
                        name = name,
                        path = relPath,
                        uri = itemUri.toString(),
                        mimeType = mime,
                        sizeBytes = size,
                        lastModified = modified,
                        category = cat,
                        matchScore = 0f
                    )
                    count++
                }
            }
        }
        return results
    }

    private fun searchExternalFoldersShallow(query: String, maxFiles: Int): List<SmartFileMatch> {
        val out = mutableListOf<SmartFileMatch>()
        val rootDirs = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        )
        for (dir in rootDirs) {
            if (!dir.exists()) continue
            val stack = ArrayDeque<Pair<File, Int>>()
            stack.add(dir to 0)
            while (stack.isNotEmpty() && out.size < maxFiles) {
                val (cur, depth) = stack.removeFirst()
                if (depth > 3) continue
                cur.listFiles()?.forEach { child ->
                    if (out.size >= maxFiles) return@forEach
                    if (child.isDirectory) {
                        if (query.isBlank() || child.name.contains(query, ignoreCase = true)) {
                            out += SmartFileMatch(
                                id = "dir:${child.absolutePath}",
                                name = child.name,
                                path = child.absolutePath,
                                uri = Uri.fromFile(child).toString(),
                                mimeType = "vnd.android.document/directory",
                                sizeBytes = 0L,
                                lastModified = child.lastModified(),
                                category = FileCategory.FOLDER,
                                matchScore = 0f
                            )
                        }
                        stack.add(child to depth + 1)
                    } else if (child.isFile) {
                        out += SmartFileMatch(
                            id = "ext:${child.absolutePath}",
                            name = child.name,
                            path = child.absolutePath,
                            uri = Uri.fromFile(child).toString(),
                            mimeType = mimeFromName(child.name),
                            sizeBytes = child.length(),
                            lastModified = child.lastModified(),
                            category = FileCategory.fromFileName(child.name),
                            matchScore = 0f
                        )
                    }
                }
            }
        }
        return out
    }

    private fun searchInstalledApps(context: Context, query: String): List<SmartFileMatch> = runCatching {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        apps.mapNotNull { info ->
            val launch = pm.getLaunchIntentForPackage(info.packageName) ?: return@mapNotNull null
            val label = pm.getApplicationLabel(info).toString()
            if (query.isNotBlank() && !label.contains(query, true) && !info.packageName.contains(query, true) &&
                CommandIntentParser.similarity(label, query) < 0.45f
            ) return@mapNotNull null
            SmartFileMatch(
                id = "app:${info.packageName}",
                name = label,
                path = info.packageName,
                uri = launch.toUri(0),
                mimeType = "application/vnd.android.package-archive",
                sizeBytes = 0L,
                lastModified = 0L,
                category = FileCategory.APP,
                matchScore = 0f,
                packageName = info.packageName
            )
        }.take(20)
    }.getOrDefault(emptyList())

    fun mimeFromName(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
        "pdf" -> "application/pdf"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "csv" -> "text/csv"
        "txt", "md" -> "text/plain"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "mp4" -> "video/mp4"
        "apk" -> "application/vnd.android.package-archive"
        else -> "*/*"
    }
}
