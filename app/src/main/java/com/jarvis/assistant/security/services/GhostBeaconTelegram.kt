package com.jarvis.assistant.security.services

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Telegram Bot delivery + persistent offline retry queue for Ghost Beacon v2.
 * Supports sendMessage (pings/alerts), sendPhoto (FRONT + BACK), and sendAudio (10s ambient clip).
 */
object GhostBeaconTelegram {

    private const val QUEUE_DIR = "ghost_queue"
    private const val QUEUE_FILE = "pending.json"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    data class QueueItem(
        val type: String, // "message" | "photo" | "audio"
        val filePath: String? = null,
        val caption: String,
        val createdAt: Long = System.currentTimeMillis()
    )

    private fun queueDir(context: Context): File =
        File(context.applicationContext.filesDir, QUEUE_DIR).apply { if (!exists()) mkdirs() }

    private fun queueFile(context: Context): File = File(queueDir(context), QUEUE_FILE)

    fun sendMessage(token: String, chatId: String, text: String): Result<Unit> = runCatching {
        if (token.isBlank() || chatId.isBlank()) error("Telegram token or chat ID missing.")
        val form = FormBody.Builder()
            .add("chat_id", chatId)
            .add("text", text)
            .build()
        val req = Request.Builder()
            .url("https://api.telegram.org/bot$token/sendMessage")
            .post(form)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string().orEmpty().take(90)}")
        }
    }

    fun sendPhoto(token: String, chatId: String, file: File, caption: String): Result<Unit> = runCatching {
        if (token.isBlank() || chatId.isBlank()) error("Telegram token or chat ID missing.")
        if (!file.exists()) error("Photo file missing.")
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("chat_id", chatId)
            .addFormDataPart("caption", caption.take(900))
            .addFormDataPart("photo", file.name, file.asRequestBody("image/jpeg".toMediaTypeOrNull()))
            .build()
        val req = Request.Builder()
            .url("https://api.telegram.org/bot$token/sendPhoto")
            .post(body)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string().orEmpty().take(90)}")
        }
    }

    fun sendAudio(token: String, chatId: String, file: File, caption: String): Result<Unit> = runCatching {
        if (token.isBlank() || chatId.isBlank()) error("Telegram token or chat ID missing.")
        if (!file.exists()) error("Audio file missing.")
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("chat_id", chatId)
            .addFormDataPart("caption", caption.take(900))
            .addFormDataPart("audio", file.name, file.asRequestBody("audio/mp4".toMediaTypeOrNull()))
            .build()
        val req = Request.Builder()
            .url("https://api.telegram.org/bot$token/sendAudio")
            .post(body)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string().orEmpty().take(90)}")
        }
    }

    fun testConnection(context: Context): Pair<Boolean, String> {
        val vault = EncryptedVaultManager(context)
        val token = vault.getTelegramBotToken()
        val chatId = vault.getTelegramChatId()
        if (token.isBlank() || chatId.isBlank()) {
            return false to "Save Bot Token & Chat ID first."
        }
        val ts = SimpleDateFormat("dd MMM · HH:mm:ss", Locale.US).format(Date())
        val res = sendMessage(token, chatId, "F.R.I.D.A.Y. Ghost Beacon test OK · $ts")
        val status = res.fold(
            onSuccess = { "OK · Test sent at $ts" },
            onFailure = { "Failed · ${it.message ?: "error"}" }
        )
        vault.setGhostLastDelivery(status)
        return res.isSuccess to status
    }

    /** Copies a media file into the persistent offline retry queue (max 15 pending items). */
    fun enqueue(context: Context, type: String, sourceFile: File?, caption: String) {
        val appContext = context.applicationContext
        val storedPath = if (sourceFile != null && sourceFile.exists()) {
            val dest = File(queueDir(appContext), "q_${System.currentTimeMillis()}_${sourceFile.name}")
            runCatching { sourceFile.copyTo(dest, overwrite = true); dest.absolutePath }.getOrNull()
        } else null

        val items = readQueue(appContext).toMutableList()
        items.add(QueueItem(type = type, filePath = storedPath, caption = caption))
        while (items.size > 15) {
            val dropped = items.removeAt(0)
            dropped.filePath?.let { runCatching { File(it).delete() } }
        }
        writeQueue(appContext, items)
    }

    fun pendingCount(context: Context): Int = readQueue(context.applicationContext).size

    /** Attempts to deliver all queued offline items; keeps any that still fail. Returns sent count. */
    fun flushPending(context: Context): Int {
        val appContext = context.applicationContext
        val vault = EncryptedVaultManager(appContext)
        val token = vault.getTelegramBotToken()
        val chatId = vault.getTelegramChatId()
        if (token.isBlank() || chatId.isBlank()) return 0

        val items = readQueue(appContext)
        if (items.isEmpty()) return 0

        val remaining = mutableListOf<QueueItem>()
        var sent = 0
        for (item in items) {
            val res = when (item.type) {
                "photo" -> {
                    val f = item.filePath?.let { File(it) }
                    if (f != null && f.exists()) sendPhoto(token, chatId, f, item.caption)
                    else Result.success(Unit) // discard orphaned entry
                }
                "audio" -> {
                    val f = item.filePath?.let { File(it) }
                    if (f != null && f.exists()) sendAudio(token, chatId, f, item.caption)
                    else Result.success(Unit)
                }
                else -> sendMessage(token, chatId, item.caption)
            }
            if (res.isSuccess) {
                sent++
                item.filePath?.let { runCatching { File(it).delete() } }
            } else {
                remaining.add(item)
            }
        }
        writeQueue(appContext, remaining)
        if (sent > 0) {
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            vault.setGhostLastDelivery("Delivered $sent queued item(s) · $ts")
        }
        return sent
    }

    private fun readQueue(context: Context): List<QueueItem> = runCatching {
        val f = queueFile(context)
        if (!f.exists()) return emptyList()
        val arr = JsonParser.parseString(f.readText()).asJsonArray
        arr.mapNotNull { el ->
            val obj = el.asJsonObject
            QueueItem(
                type = obj.get("type")?.asString ?: "message",
                filePath = obj.get("filePath")?.takeIf { !it.isJsonNull }?.asString,
                caption = obj.get("caption")?.asString.orEmpty(),
                createdAt = obj.get("createdAt")?.asLong ?: 0L
            )
        }
    }.getOrDefault(emptyList())

    private fun writeQueue(context: Context, items: List<QueueItem>) {
        runCatching {
            val arr = JsonArray()
            items.forEach { itItem ->
                arr.add(JsonObject().apply {
                    addProperty("type", itItem.type)
                    if (itItem.filePath != null) addProperty("filePath", itItem.filePath)
                    addProperty("caption", itItem.caption)
                    addProperty("createdAt", itItem.createdAt)
                })
            }
            queueFile(context).writeText(arr.toString())
        }
    }
}
