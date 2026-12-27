package com.jarvis.assistant.google_workspace

import android.content.Context
import android.net.Uri
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.agents.PromptGuardAgent
import com.jarvis.assistant.core.HttpClientPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/**
 * Google Drive REST v3 service: search files, upload generated documents into a FRIDAY
 * folder, and download Drive files into app cache for preview/sharing.
 */
class DriveService(private val context: Context, private val auth: GoogleAuthManager) {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun searchFiles(query: String, maxResults: Int = 8): JsonObject = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken() ?: return@withContext notConnected()
        val escaped = query.replace("'", "\\'").trim()
        val driveQ = if (escaped.isBlank()) "trashed = false" else "name contains '$escaped' and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files?pageSize=${maxResults.coerceIn(1, 20)}" +
            "&fields=files(id,name,mimeType,size,modifiedTime,webViewLink)&q=${Uri.encode(driveQ)}"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()

        runCatching {
            HttpClientPool.researchClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext errorJson("drive_http_${resp.code}", "Drive search failed (HTTP ${resp.code}).")
                val files = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                    .getAsJsonArray("files") ?: JsonArray()
                val arr = JsonArray()
                files.forEach { el ->
                    val o = el.asJsonObject
                    val safeName = PromptGuardAgent.sanitize(o.get("name")?.asString.orEmpty(), "drive_filename", 120).text
                    arr.add(JsonObject().apply {
                        addProperty("id", o.get("id")?.asString.orEmpty())
                        addProperty("name", safeName)
                        addProperty("mimeType", o.get("mimeType")?.asString.orEmpty())
                        addProperty("modifiedTime", o.get("modifiedTime")?.asString.orEmpty())
                        addProperty("webViewLink", o.get("webViewLink")?.asString.orEmpty())
                    })
                }
                auth.markSyncedNow()
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("count", arr.size())
                    add("files", arr)
                }
            }
        }.getOrElse { err ->
            errorJson("drive_error", err.message ?: "Drive search error.")
        }
    }

    suspend fun uploadFile(localPath: String, mimeType: String = "application/octet-stream"): JsonObject = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken() ?: return@withContext notConnected()
        val file = File(localPath)
        if (!file.exists() || !file.isFile) {
            return@withContext errorJson("file_missing", "Local file not found: ${file.name}")
        }
        val folderId = ensureFridayFolder(token)
        val metaJson = JsonObject().apply {
            addProperty("name", file.name)
            if (!folderId.isNullOrBlank()) {
                add("parents", JsonArray().apply { add(folderId) })
            }
        }
        val body = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metaJson.toString().toRequestBody(jsonMedia))
            .addPart(file.asRequestBody(mimeType.toMediaTypeOrNull()))
            .build()

        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink")
            .header("Authorization", "Bearer $token")
            .post(body)
            .build()

        runCatching {
            HttpClientPool.researchClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext errorJson("drive_upload_http_${resp.code}", "Drive upload failed (HTTP ${resp.code}).")
                val obj = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                auth.markSyncedNow()
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("id", obj.get("id")?.asString.orEmpty())
                    addProperty("name", obj.get("name")?.asString.orEmpty())
                    addProperty("webViewLink", obj.get("webViewLink")?.asString.orEmpty())
                    addProperty("message", "Uploaded ${file.name} to Google Drive/FRIDAY.")
                }
            }
        }.getOrElse { err ->
            errorJson("drive_upload_error", err.message ?: "Drive upload failed.")
        }
    }

    suspend fun downloadToCache(fileId: String, fileName: String): File? = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken() ?: return@withContext null
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/${Uri.encode(fileId)}?alt=media")
            .header("Authorization", "Bearer $token")
            .build()
        runCatching {
            HttpClientPool.researchClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val out = File(context.cacheDir, fileName.ifBlank { "drive_$fileId" })
                resp.body?.byteStream()?.use { input -> out.outputStream().use { input.copyTo(it) } }
                if (out.exists() && out.length() > 0L) out else null
            }
        }.getOrNull()
    }

    private fun ensureFridayFolder(token: String): String? {
        val q = Uri.encode("name = 'FRIDAY' and mimeType = 'application/vnd.google-apps.folder' and trashed = false")
        val findReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=files(id)&q=$q")
            .header("Authorization", "Bearer $token")
            .build()
        val existing = runCatching {
            HttpClientPool.shared.newCall(findReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                    .getAsJsonArray("files")?.firstOrNull()?.asJsonObject?.get("id")?.asString
            }
        }.getOrNull()
        if (!existing.isNullOrBlank()) return existing

        val payload = JsonObject().apply {
            addProperty("name", "FRIDAY")
            addProperty("mimeType", "application/vnd.google-apps.folder")
        }
        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $token")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        return runCatching {
            HttpClientPool.shared.newCall(createReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject.get("id")?.asString
            }
        }.getOrNull()
    }

    private fun notConnected() = errorJson(
        "google_not_connected",
        "Connect your Google account in Settings -> Connected Apps -> Google Workspace first."
    )

    private fun errorJson(code: String, msg: String) = JsonObject().apply {
        addProperty("ok", false)
        addProperty("code", code)
        addProperty("message", msg)
    }
}
