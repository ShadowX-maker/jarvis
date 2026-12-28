package com.jarvis.assistant.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.jarvis.assistant.tools.BlockedApps
import java.util.ArrayDeque

/**
 * Privacy-safe in-memory notification listener for Jarvis summaries.
 * Drops self, ongoing, blocked-app (banking/UPI/password), and OTP/code notifications.
 * Nothing captured here is ever written to disk.
 */
class JarvisNotificationListener : NotificationListenerService() {

    data class CapturedNotification(
        val id: Int,
        val packageName: String,
        val appName: String,
        val title: String,
        val text: String,
        val postedAtMs: Long
    )

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        // Seed buffer with currently active notifications (filtered).
        runCatching {
            activeNotifications?.forEach { sbn -> recordIfAllowed(sbn, fromLivePost = false) }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) {
            instance = null
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        recordIfAllowed(sbn, fromLivePost = true)
    }

    private fun recordIfAllowed(sbn: StatusBarNotification, fromLivePost: Boolean) {
        val pkg = sbn.packageName.orEmpty()
        if (pkg.isEmpty() || pkg == packageName) return
        if (BlockedApps.isBlockedAppOrPackage(pkg)) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val body = (if (bigText.isNotEmpty()) bigText else extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty())
        if (title.isEmpty() && body.isEmpty()) return

        val combined = "$title $body"
        if (containsOtpOrSecret(combined)) return

        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai)?.toString()?.trim().orEmpty()
        }.getOrDefault("").ifBlank { pkg.substringAfterLast('.') }

        if (BlockedApps.isBlockedAppOrPackage(pkg, appLabel)) return

        com.jarvis.assistant.whatsapp.WhatsAppQuickReplyStore.captureIfWhatsApp(sbn, title)

        val entry = CapturedNotification(
            id = sbn.id,
            packageName = pkg,
            appName = appLabel,
            title = title.take(MAX_TITLE_CHARS),
            text = body.take(MAX_BODY_CHARS),
            postedAtMs = sbn.postTime
        )

        var added = false
        synchronized(buffer) {
            // Avoid exact back-to-back duplicate spam from the same app/title/text.
            val dup = buffer.any {
                it.packageName == entry.packageName &&
                    it.title == entry.title &&
                    it.text == entry.text
            }
            if (dup) return
            while (buffer.size >= MAX_BUFFERED) {
                buffer.removeLast()
            }
            buffer.addFirst(entry)
            added = true
        }
        if (fromLivePost && added) {
            runCatching {
                com.jarvis.assistant.agi.NotificationTriageEngine.record(
                    packageName = pkg,
                    appName = appLabel,
                    sender = entry.title,
                    rawText = entry.text,
                    timestampMs = sbn.postTime
                )
            }
            JarvisProactiveEngine.onAllowedNotificationPosted(
                context = applicationContext,
                packageName = pkg,
                appName = appLabel,
                postedAtMs = sbn.postTime
            )
            runCatching {
                com.jarvis.assistant.security.sovereign.CyberBrainRuntime.onLiveNotification(
                    context = applicationContext,
                    packageName = pkg,
                    appLabel = appLabel,
                    title = entry.title,
                    text = entry.text
                )
            }
        }
    }

    companion object {
        private const val MAX_BUFFERED = 50
        private const val MAX_TITLE_CHARS = 100
        private const val MAX_BODY_CHARS = 240

        private val OTP_KEYWORDS = Regex(
            """\b(otp|one[- ]?time|verification code|verify code|security code|login code|auth code|passcode|mpin|upi pin|cvv|cvc)\b""",
            RegexOption.IGNORE_CASE
        )
        private val CODE_DIGITS_WITH_HINT = Regex(
            """\b(code|pin|password|verify|verification)\b.{0,24}\b\d{4,8}\b|\b\d{4,8}\b.{0,24}\b(code|pin|otp|verify|verification)\b""",
            RegexOption.IGNORE_CASE
        )

        @Volatile
        var instance: JarvisNotificationListener? = null
            private set

        private val buffer = ArrayDeque<CapturedNotification>(MAX_BUFFERED)

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val expected = ComponentName(context, JarvisNotificationListener::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        fun getRecent(limit: Int = 10, appFilter: String? = null): List<CapturedNotification> {
            val clamped = limit.coerceIn(1, 25)
            val filter = appFilter?.trim().orEmpty()
            return synchronized(buffer) {
                val seq = if (filter.isEmpty()) {
                    buffer.asSequence()
                } else {
                    buffer.asSequence().filter {
                        it.appName.contains(filter, ignoreCase = true) ||
                            it.packageName.contains(filter, ignoreCase = true)
                    }
                }
                seq.take(clamped).toList()
            }
        }

        fun clearBuffer() {
            synchronized(buffer) { buffer.clear() }
        }

        internal fun containsOtpOrSecret(text: String): Boolean {
            if (OTP_KEYWORDS.containsMatchIn(text)) return true
            if (CODE_DIGITS_WITH_HINT.containsMatchIn(text)) return true
            return BlockedApps.isSensitiveTextInput(false, "", text)
        }
    }
}
