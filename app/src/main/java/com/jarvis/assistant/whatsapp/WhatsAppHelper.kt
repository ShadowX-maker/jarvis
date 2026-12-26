package com.jarvis.assistant.whatsapp

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.jarvis.assistant.agents.PromptGuardAgent
import com.jarvis.assistant.documents.DocumentStorage
import com.jarvis.assistant.documents.GeneratedDocument
import com.jarvis.assistant.service.JarvisNotificationListener
import java.io.File
import java.net.URLEncoder

/**
 * Full WhatsApp & WhatsApp Business helper:
 * - Package detection (com.whatsapp / com.whatsapp.w4b)
 * - Smart text dispatch (direct wa.me/phone chat intent or ACTION_SEND chooser)
 * - FileProvider document & media dispatch with exact MIME types
 * - Zero-screen-flicker RemoteInput quick replies
 * - PromptGuard-sanitized unread WhatsApp notification digest
 */
object WhatsAppHelper {

    fun detectInstalledPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in listOf(WhatsAppQuickReplyStore.PKG_WHATSAPP, WhatsAppQuickReplyStore.PKG_WHATSAPP_BUSINESS)) {
            if (runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess) return pkg
        }
        return null
    }

    fun sendTextIntent(
        context: Context,
        phone: String,
        message: String,
        preferredPkg: String? = null
    ): Result<String> {
        val pkg = preferredPkg ?: detectInstalledPackage(context)
            ?: return Result.failure(IllegalStateException("WhatsApp is not installed on this device."))
        val digits = phone.filter { it.isDigit() }
        val normalized = if (digits.length == 10) "91$digits" else digits
        return runCatching {
            val intent = if (normalized.length >= 10) {
                val encoded = URLEncoder.encode(message, "UTF-8")
                Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$normalized&text=$encoded")).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage(pkg)
                    putExtra(Intent.EXTRA_TEXT, message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            pkg
        }
    }

    fun sendDocument(
        context: Context,
        doc: GeneratedDocument,
        recipientPhone: String = "",
        caption: String = "",
        preferredPkg: String? = null
    ): Result<String> {
        val pkg = preferredPkg ?: detectInstalledPackage(context)
            ?: return Result.failure(IllegalStateException("WhatsApp is not installed on this device."))
        val file = File(doc.absolutePath)
        if (!file.exists()) return Result.failure(IllegalArgumentException("File does not exist: ${doc.fileName}"))

        return runCatching {
            val uri = DocumentStorage.getShareUri(context, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = doc.format.mimeType
                setPackage(pkg)
                putExtra(Intent.EXTRA_STREAM, uri)
                if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
                val digits = recipientPhone.filter { it.isDigit() }
                if (digits.length >= 10) {
                    val waDigits = if (digits.length == 10) "91$digits" else digits
                    // Supported by WhatsApp to jump directly to the contact chat sheet with attachment
                    putExtra("jid", "$waDigits@s.whatsapp.net")
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            pkg
        }
    }

    data class UnreadDigest(
        val count: Int,
        val messages: List<String>,
        val injectionFlagged: Boolean
    )

    fun summarizeUnreadNotifications(limit: Int = 10): UnreadDigest {
        val notes = JarvisNotificationListener.getRecent(limit = limit, appFilter = "whatsapp")
        var injectionSeen = false
        val lines = notes.map { n ->
            val safeBody = PromptGuardAgent.sanitize(n.text, "whatsapp:${n.title}", 220)
            if (safeBody.injectionDetected) injectionSeen = true
            "${n.title}: ${safeBody.text}"
        }
        return UnreadDigest(count = lines.size, messages = lines, injectionFlagged = injectionSeen)
    }
}
