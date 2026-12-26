package com.jarvis.assistant.agents

import android.content.Context
import com.jarvis.assistant.core.AgentResult
import com.jarvis.assistant.documents.GeneratedDocument
import com.jarvis.assistant.whatsapp.WhatsAppContactResolver
import com.jarvis.assistant.whatsapp.WhatsAppHelper
import com.jarvis.assistant.whatsapp.WhatsAppQuickReplyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Specialized WhatsApp sub-agent coordinating contact resolution, quick inline replies,
 * smart text dispatch, FileProvider document sharing, and sanitized unread summaries.
 */
class WhatsAppAgent(
    private val context: Context,
    private val aliasesProvider: () -> Map<String, String> = { emptyMap() }
) : SubAgent<WhatsAppAgent.WhatsAppCommand, WhatsAppAgent.WhatsAppOutcome> {

    sealed class WhatsAppCommand {
        data class Resolve(val query: String) : WhatsAppCommand()
        data class QuickReply(val recipient: String, val message: String) : WhatsAppCommand()
        data class SendText(val recipient: String, val message: String) : WhatsAppCommand()
        data class SendDocument(val recipient: String, val doc: GeneratedDocument, val caption: String = "", val userConfirmed: Boolean = false) : WhatsAppCommand()
        data class SummarizeUnread(val limit: Int = 10) : WhatsAppCommand()
    }

    data class WhatsAppOutcome(
        val summary: String,
        val resolvedName: String = "",
        val resolvedPhone: String = "",
        val needsConfirmation: Boolean = false,
        val ambiguousOptions: List<String> = emptyList(),
        val injectionFlagged: Boolean = false
    )

    override val name: String = "WhatsAppAgent"

    override suspend fun execute(request: WhatsAppCommand): AgentResult<WhatsAppOutcome> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        when (request) {
            is WhatsAppCommand.Resolve -> {
                when (val res = WhatsAppContactResolver.resolve(context, request.query, aliasesProvider())) {
                    is WhatsAppContactResolver.Resolution.Resolved -> AgentResult.Success(
                        WhatsAppOutcome("Resolved ${res.contact.name}", res.contact.name, res.contact.phone),
                        System.currentTimeMillis() - t0, "resolver"
                    )
                    is WhatsAppContactResolver.Resolution.Ambiguous -> AgentResult.Partial(
                        WhatsAppOutcome(
                            summary = "Multiple matches found: ${res.candidates.joinToString(", ") { it.name }}",
                            ambiguousOptions = res.candidates.map { it.name }
                        ),
                        warning = "ambiguous_contact",
                        latencyMs = System.currentTimeMillis() - t0
                    )
                    is WhatsAppContactResolver.Resolution.NotFound -> AgentResult.Failure(
                        "contact_not_found",
                        "Could not find WhatsApp contact matching \"${request.query}\".",
                        false,
                        System.currentTimeMillis() - t0
                    )
                }
            }

            is WhatsAppCommand.QuickReply -> {
                WhatsAppQuickReplyStore.sendQuickReply(context, request.recipient, request.message)
                    .fold(
                        onSuccess = { sender ->
                            AgentResult.Success(
                                WhatsAppOutcome("Replied inline to $sender.", resolvedName = sender),
                                System.currentTimeMillis() - t0,
                                "remote_input"
                            )
                        },
                        onFailure = { err ->
                            AgentResult.Failure("quick_reply_failed", err.message ?: "No active WhatsApp reply notification.", false, System.currentTimeMillis() - t0)
                        }
                    )
            }

            is WhatsAppCommand.SendText -> {
                val res = WhatsAppContactResolver.resolve(context, request.recipient, aliasesProvider())
                if (res is WhatsAppContactResolver.Resolution.Ambiguous) {
                    return@withContext AgentResult.Partial(
                        WhatsAppOutcome(
                            summary = "Multiple contacts match \"${request.recipient}\": ${res.candidates.joinToString(", ") { it.name }}. Which one should I message?",
                            ambiguousOptions = res.candidates.map { it.name },
                            needsConfirmation = true
                        ),
                        warning = "ambiguous_contact",
                        latencyMs = System.currentTimeMillis() - t0
                    )
                }
                val phone = (res as? WhatsAppContactResolver.Resolution.Resolved)?.contact?.phone.orEmpty()
                val label = (res as? WhatsAppContactResolver.Resolution.Resolved)?.contact?.name ?: request.recipient
                WhatsAppHelper.sendTextIntent(context, phone, request.message)
                    .fold(
                        onSuccess = {
                            AgentResult.Success(
                                WhatsAppOutcome("Opened WhatsApp chat for $label with message ready.", label, phone),
                                System.currentTimeMillis() - t0,
                                "intent"
                            )
                        },
                        onFailure = { err ->
                            AgentResult.Failure("whatsapp_send_failed", err.message ?: "Failed launching WhatsApp.", false, System.currentTimeMillis() - t0)
                        }
                    )
            }

            is WhatsAppCommand.SendDocument -> {
                val res = WhatsAppContactResolver.resolve(context, request.recipient, aliasesProvider())
                if (res is WhatsAppContactResolver.Resolution.Ambiguous) {
                    return@withContext AgentResult.Partial(
                        WhatsAppOutcome(
                            summary = "Multiple matches for \"${request.recipient}\": ${res.candidates.joinToString(", ") { it.name }}. Confirm recipient before sending ${request.doc.fileName}.",
                            ambiguousOptions = res.candidates.map { it.name },
                            needsConfirmation = true
                        ),
                        warning = "ambiguous_contact",
                        latencyMs = System.currentTimeMillis() - t0
                    )
                }
                val label = (res as? WhatsAppContactResolver.Resolution.Resolved)?.contact?.name ?: request.recipient
                val phone = (res as? WhatsAppContactResolver.Resolution.Resolved)?.contact?.phone.orEmpty()
                if (!request.userConfirmed) {
                    return@withContext AgentResult.Partial(
                        WhatsAppOutcome(
                            summary = "Ready to send \"${request.doc.fileName}\" to $label on WhatsApp. Please confirm before I dispatch it.",
                            resolvedName = label,
                            resolvedPhone = phone,
                            needsConfirmation = true
                        ),
                        warning = "confirmation_required",
                        latencyMs = System.currentTimeMillis() - t0
                    )
                }
                WhatsAppHelper.sendDocument(context, request.doc, phone, request.caption)
                    .fold(
                        onSuccess = {
                            AgentResult.Success(
                                WhatsAppOutcome("Attached \"${request.doc.fileName}\" for $label on WhatsApp.", label, phone),
                                System.currentTimeMillis() - t0,
                                "fileprovider_whatsapp"
                            )
                        },
                        onFailure = { err ->
                            AgentResult.Failure("whatsapp_doc_failed", err.message ?: "Failed sharing document on WhatsApp.", false, System.currentTimeMillis() - t0)
                        }
                    )
            }

            is WhatsAppCommand.SummarizeUnread -> {
                val digest = WhatsAppHelper.summarizeUnreadNotifications(request.limit)
                val summary = if (digest.count == 0) {
                    "No unread WhatsApp notifications captured."
                } else {
                    "${digest.count} recent WhatsApp message(s):\n" + digest.messages.joinToString("\n")
                }
                AgentResult.Success(
                    WhatsAppOutcome(summary = summary, injectionFlagged = digest.injectionFlagged),
                    System.currentTimeMillis() - t0,
                    "notifications"
                )
            }
        }
    }
}
