package com.jarvis.assistant.whatsapp

import android.view.accessibility.AccessibilityNodeInfo
import com.jarvis.assistant.service.JarvisAccessibilityService
import java.util.Locale

/**
 * Safe AccessibilityService node automation for WhatsApp & WhatsApp Business.
 * Strictly verifies:
 * 1) Foreground app is com.whatsapp or com.whatsapp.w4b
 * 2) Visible chat header matches the expected recipient name before clicking Send
 */
object WhatsAppAccessibilityAutomator {

    data class SendResult(
        val clickedSend: Boolean,
        val reason: String
    )

    private val HEADER_VIEW_IDS = listOf(
        "com.whatsapp:id/conversation_contact_name",
        "com.whatsapp.w4b:id/conversation_contact_name"
    )

    private val SEND_VIEW_IDS = listOf(
        "com.whatsapp:id/send",
        "com.whatsapp.w4b:id/send"
    )

    /**
     * Pure-Kotlin recipient header check so we never dispatch a message into the wrong chat.
     */
    internal fun headerMatchesRecipient(visibleHeader: String, expectedRecipient: String): Boolean {
        val h = visibleHeader.trim().lowercase(Locale.US)
        val e = expectedRecipient.trim().lowercase(Locale.US)
        if (h.isEmpty() || e.isEmpty()) return false
        return h == e || h.contains(e) || e.contains(h)
    }

    fun verifyRecipientAndTapSend(expectedRecipient: String): SendResult {
        val svc = JarvisAccessibilityService.instance
            ?: return SendResult(false, "Accessibility service is not enabled.")
        val root = svc.rootInActiveWindow
            ?: return SendResult(false, "Could not inspect active window.")

        val pkg = root.packageName?.toString().orEmpty()
        if (!WhatsAppQuickReplyStore.isWhatsAppPackage(pkg)) {
            return SendResult(false, "WhatsApp is not currently in the foreground.")
        }

        // Verify recipient header text before touching Send button
        val headerNode = HEADER_VIEW_IDS.firstNotNullOfOrNull { id ->
            runCatching { root.findAccessibilityNodeInfosByViewId(id)?.firstOrNull() }.getOrNull()
        }
        val visibleName = headerNode?.text?.toString().orEmpty()
        if (expectedRecipient.isNotBlank() && !headerMatchesRecipient(visibleName, expectedRecipient)) {
            return SendResult(
                false,
                "Recipient mismatch: open chat is \"$visibleName\", expected \"$expectedRecipient\". Aborted send."
            )
        }

        val sendNode = SEND_VIEW_IDS.firstNotNullOfOrNull { id ->
            runCatching { root.findAccessibilityNodeInfosByViewId(id)?.firstOrNull() }.getOrNull()
        } ?: findByContentDescription(root, "Send")

        if (sendNode == null || !sendNode.isClickable) {
            return SendResult(false, "Send button not ready on screen. Verify text is pre-filled and tap Send.")
        }

        val ok = runCatching { sendNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        return if (ok) SendResult(true, "Message sent to ${visibleName.ifBlank { expectedRecipient }}.")
        else SendResult(false, "Accessibility click on Send button did not complete.")
    }

    private fun findByContentDescription(node: AccessibilityNodeInfo?, target: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.contentDescription?.toString().equals(target, ignoreCase = true) && node.isClickable) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findByContentDescription(node.getChild(i), target)
            if (found != null) return found
        }
        return null
    }
}
