package com.jarvis.assistant.whatsapp

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/**
 * RAM-only store capturing active WhatsApp Notification RemoteInput reply actions
 * so F.R.I.D.A.Y. can send zero-screen-flicker inline replies without launching WhatsApp.
 * Never persisted to disk and automatically pruned.
 */
object WhatsAppQuickReplyStore {

    const val PKG_WHATSAPP = "com.whatsapp"
    const val PKG_WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    data class ReplyHandle(
        val senderKey: String,
        val senderDisplay: String,
        val packageName: String,
        val action: Notification.Action,
        val remoteInput: RemoteInput,
        val postedAtMs: Long
    )

    private val handles = ConcurrentHashMap<String, ReplyHandle>()
    private const val MAX_HANDLES = 30
    private const val TTL_MS = 60 * 60_000L

    fun isWhatsAppPackage(pkg: String): Boolean = pkg == PKG_WHATSAPP || pkg == PKG_WHATSAPP_BUSINESS

    fun captureIfWhatsApp(sbn: StatusBarNotification, senderTitle: String) {
        val pkg = sbn.packageName.orEmpty()
        if (!isWhatsAppPackage(pkg) || senderTitle.isBlank()) return
        val actions = sbn.notification?.actions ?: return
        for (act in actions) {
            val inputs = act.remoteInputs ?: continue
            val ri = inputs.firstOrNull { it.allowFreeFormInput } ?: continue
            val key = senderTitle.trim().lowercase()
            handles[key] = ReplyHandle(
                senderKey = key,
                senderDisplay = senderTitle.trim(),
                packageName = pkg,
                action = act,
                remoteInput = ri,
                postedAtMs = sbn.postTime
            )
            prune()
            return
        }
    }

    fun findBestHandle(query: String): ReplyHandle? {
        prune()
        val q = query.trim().lowercase()
        if (q.isEmpty()) return handles.values.maxByOrNull { it.postedAtMs }
        handles[q]?.let { return it }
        return handles.values
            .filter { it.senderKey.contains(q) || q.contains(it.senderKey) }
            .maxByOrNull { it.postedAtMs }
    }

    fun recentSenderNames(limit: Int = 15): List<String> {
        prune()
        return handles.values
            .sortedByDescending { it.postedAtMs }
            .take(limit)
            .map { it.senderDisplay }
            .distinct()
    }

    fun sendQuickReply(context: Context, senderQuery: String, replyText: String): Result<String> {
        val cleanReply = replyText.trim()
        if (cleanReply.isEmpty()) return Result.failure(IllegalArgumentException("Reply message is empty."))
        val handle = findBestHandle(senderQuery)
            ?: return Result.failure(NoSuchElementException("No active replyable WhatsApp notification found for \"$senderQuery\"."))

        return runCatching {
            val intent = Intent()
            val bundle = Bundle().apply {
                putCharSequence(handle.remoteInput.resultKey, cleanReply)
            }
            RemoteInput.addResultsToIntent(arrayOf(handle.remoteInput), intent, bundle)
            handle.action.actionIntent.send(context, 0, intent)
            handle.senderDisplay
        }
    }

    fun clear() {
        handles.clear()
    }

    private fun prune() {
        val cutoff = System.currentTimeMillis() - TTL_MS
        handles.entries.removeIf { it.value.postedAtMs < cutoff }
        if (handles.size > MAX_HANDLES) {
            handles.entries.sortedBy { it.value.postedAtMs }
                .take(handles.size - MAX_HANDLES)
                .forEach { handles.remove(it.key) }
        }
    }
}
