package com.jarvis.assistant.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.whatsapp.WhatsAppContactResolver
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.File

/**
 * Dispatches found local files/apps cleanly via FileProvider URIs with exact MIME types.
 * End-to-end WhatsApp share runs file search & contact resolution IN PARALLEL and
 * strictly enforces explicit user confirmation before launching WhatsApp send intent.
 */
object FileShareDispatcher {

    fun openLocalItem(context: Context, uriOrPackage: String, mimeType: String = "*/*"): JsonObject {
        val clean = uriOrPackage.trim()
        if (clean.isBlank()) return errorJson("missing_target", "No URI or package name provided.")

        // Try installed app package first
        if (!clean.startsWith("content://") && !clean.startsWith("file://") && !clean.startsWith("/")) {
            val launch = context.packageManager.getLaunchIntentForPackage(clean)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val ok = runCatching { context.startActivity(launch); true }.getOrDefault(false)
                return JsonObject().apply {
                    addProperty("ok", ok)
                    addProperty("opened_app", clean)
                }
            }
        }

        val shareUri = toShareableUri(context, clean)
            ?: return errorJson("uri_error", "Could not build safe URI for $clean.")

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(shareUri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
        return JsonObject().apply {
            addProperty("ok", ok)
            addProperty("uri", shareUri.toString())
            if (!ok) addProperty("message", "No app found to open this file type.")
        }
    }

    suspend fun findAndSendWhatsApp(
        context: Context,
        query: String,
        categoryRaw: String,
        recipientQuery: String,
        userConfirmed: Boolean,
        aliases: Map<String, String> = emptyMap()
    ): JsonObject = coroutineScope {
        val cat = FileCategory.fromRaw(categoryRaw)
        val fileDeferred = async { SmartFileFinder.search(context, query, cat) }
        val contactDeferred = async { WhatsAppContactResolver.resolve(context, recipientQuery, aliases) }

        val fileRes = fileDeferred.await()
        val contactRes = contactDeferred.await()

        val bestFile = fileRes.matches.firstOrNull { it.category != FileCategory.APP }
            ?: return@coroutineScope errorJson("file_not_found", "Could not find a file matching \"$query\".")

        if (fileRes.needsDisambiguation && !userConfirmed) {
            val opts = JsonArray().apply {
                fileRes.matches.take(3).forEach { m ->
                    add("${m.name} (${m.humanSize()})")
                }
            }
            return@coroutineScope JsonObject().apply {
                addProperty("ok", true)
                addProperty("needs_disambiguation", true)
                add("options", opts)
                addProperty("message", "Boss, multiple files matched \"$query\". Which one should I send?")
            }
        }

        val recipientName = when (contactRes) {
            is WhatsAppContactResolver.Resolution.Resolved -> contactRes.contact.name
            is WhatsAppContactResolver.Resolution.Ambiguous -> {
                val names = contactRes.candidates.take(3).map { it.name }
                return@coroutineScope JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("ambiguous_contact", true)
                    add("candidates", JsonArray().apply { names.forEach(::add) })
                    addProperty("message", "Multiple contacts match \"$recipientQuery\": ${names.joinToString(", ")}. Which one, Boss?")
                }
            }
            is WhatsAppContactResolver.Resolution.NotFound -> recipientQuery
        }

        if (!userConfirmed) {
            return@coroutineScope JsonObject().apply {
                addProperty("ok", true)
                addProperty("needs_confirmation", true)
                addProperty("file_name", bestFile.name)
                addProperty("file_size", bestFile.humanSize())
                addProperty("recipient", recipientName)
                addProperty("uri", bestFile.uri)
                addProperty(
                    "message",
                    "Boss, '${bestFile.name}' (${bestFile.humanSize()}) mili hai. $recipientName ko WhatsApp kar doon?"
                )
            }
        }

        val shareUri = toShareableUri(context, bestFile.uri)
            ?: return@coroutineScope errorJson("fileprovider_error", "Could not grant WhatsApp read access to ${bestFile.name}.")

        val waPkg = if (isInstalled(context, "com.whatsapp")) "com.whatsapp"
        else if (isInstalled(context, "com.whatsapp.w4b")) "com.whatsapp.w4b"
        else null

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = bestFile.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_TEXT, bestFile.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (waPkg != null) setPackage(waPkg)
        }
        val ok = runCatching { context.startActivity(sendIntent); true }.getOrDefault(false)
        JsonObject().apply {
            addProperty("ok", ok)
            addProperty("file_name", bestFile.name)
            addProperty("recipient", recipientName)
            addProperty("whatsapp_package", waPkg ?: "chooser")
            addProperty("message", if (ok) "Opening WhatsApp share for ${bestFile.name} -> $recipientName." else "Failed to launch WhatsApp share.")
        }
    }

    fun toShareableUri(context: Context, uriOrPath: String): Uri? = runCatching {
        when {
            uriOrPath.startsWith("content://") -> Uri.parse(uriOrPath)
            uriOrPath.startsWith("file://") -> {
                val f = File(Uri.parse(uriOrPath).path ?: return null)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            }
            uriOrPath.startsWith("/") -> {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(uriOrPath))
            }
            else -> Uri.parse(uriOrPath)
        }
    }.getOrNull()

    private fun isInstalled(context: Context, pkg: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    private fun errorJson(code: String, message: String) = JsonObject().apply {
        addProperty("ok", false)
        addProperty("code", code)
        addProperty("message", message)
    }
}
