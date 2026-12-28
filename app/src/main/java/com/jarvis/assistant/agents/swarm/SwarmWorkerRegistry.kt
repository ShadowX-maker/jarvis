package com.jarvis.assistant.agents.swarm

import android.content.Context
import com.jarvis.assistant.agents.DocumentAgent
import com.jarvis.assistant.agents.ResearchAgent
import com.jarvis.assistant.agents.WhatsAppAgent
import com.jarvis.assistant.core.AgentResult
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.documents.DocumentFormat
import com.jarvis.assistant.documents.ReportSection
import com.jarvis.assistant.documents.StructuredReport
import com.jarvis.assistant.files.FileCategory
import com.jarvis.assistant.files.FileShareDispatcher
import com.jarvis.assistant.files.SmartFileFinder
import com.jarvis.assistant.google_workspace.DriveService
import com.jarvis.assistant.google_workspace.GmailService
import com.jarvis.assistant.google_workspace.GoogleAuthManager
import com.jarvis.assistant.google_workspace.GoogleCalendarService
import com.jarvis.assistant.media.MediaControlManager
import com.jarvis.assistant.rides.RideBookingAgent

/**
 * Maps every SwarmAgentType to its real, working F.R.I.D.A.Y. sub-agent implementation.
 * Hard safety rule: never auto-sends WhatsApp/Gmail, never confirms ride payments,
 * and never deletes files without explicit user_confirmed=true.
 */
class SwarmWorkerRegistry(
    context: Context,
    private val prefs: JarvisPreferences,
    private val aliasesProvider: () -> Map<String, String> = { emptyMap() }
) {
    private val appContext = context.applicationContext
    private val researchAgent = ResearchAgent(prefs)
    private val documentAgent = DocumentAgent(appContext)
    private val whatsAppAgent = WhatsAppAgent(appContext, aliasesProvider)
    private val rideAgent = RideBookingAgent(appContext)
    private val googleAuth = GoogleAuthManager.getInstance(appContext)
    private val gmail = GmailService(googleAuth)
    private val drive = DriveService(appContext, googleAuth)
    private val gcal = GoogleCalendarService(googleAuth)

    suspend fun run(task: SwarmTask, depResults: Map<String, AgentResult<String>>): AgentResult<String> {
        val p = task.parameters
        fun str(key: String, def: String = "") = p.get(key)?.asString?.trim().orEmpty().ifBlank { def }
        fun bool(key: String) = runCatching { p.get(key)?.asBoolean ?: false }.getOrDefault(false)

        return when (task.agentType) {
            SwarmAgentType.RESEARCH -> {
                val topic = str("topic", str("query", task.title))
                val res = researchAgent.execute(ResearchAgent.ResearchRequest(topic = topic))
                when (res) {
                    is AgentResult.Success -> {
                        val txt = res.data.combinedAnswer.ifBlank { "Found ${res.data.sources.size} source(s) for $topic." }
                        com.jarvis.assistant.security.sovereign.CyberBrainRuntime.inspectExternalToolOutput(appContext, "tavily_search", txt)
                        AgentResult.Success(txt, res.latencyMs, res.source)
                    }
                    is AgentResult.Partial -> {
                        val txt = res.data.combinedAnswer.ifBlank { "Found ${res.data.sources.size} source(s) for $topic." }
                        com.jarvis.assistant.security.sovereign.CyberBrainRuntime.inspectExternalToolOutput(appContext, "tavily_search", txt)
                        AgentResult.Partial(txt, res.warning, res.latencyMs)
                    }
                    is AgentResult.Failure -> res
                }
            }

            SwarmAgentType.DOCUMENT -> {
                val title = str("title", task.title)
                val format = DocumentFormat.fromString(str("format", "pdf"))
                val parentContext = depResults.values.filterIsInstance<AgentResult.Success<String>>().joinToString("\n") { it.data }
                val report = StructuredReport(
                    title = title,
                    executiveSummary = parentContext.take(400).ifBlank { str("summary", title) },
                    sections = listOf(ReportSection("Content", str("content", parentContext)))
                )
                val res = documentAgent.execute(DocumentAgent.DocumentRequest(report, format))
                when (res) {
                    is AgentResult.Success -> AgentResult.Success("Created ${res.data.fileName}", res.latencyMs, res.source)
                    is AgentResult.Partial -> AgentResult.Partial("Created ${res.data.fileName}", res.warning, res.latencyMs)
                    is AgentResult.Failure -> res
                }
            }

            SwarmAgentType.FILE_FINDER -> {
                val q = str("query", task.title)
                val cat = FileCategory.fromRaw(str("category", "any"))
                val found = SmartFileFinder.search(appContext, q, cat, str("recency_hint"))
                val best = found.matches.firstOrNull()
                    ?: return AgentResult.Failure("file_not_found", "No local file matched \"$q\".", false)
                AgentResult.Success("${best.name} (${best.humanSize()})", source = "SmartFileFinder")
            }

            SwarmAgentType.WHATSAPP -> {
                val action = str("action", "unread").lowercase()
                if (action == "send_file" || depResults.isNotEmpty()) {
                    val json = FileShareDispatcher.findAndSendWhatsApp(
                        context = appContext,
                        query = str("file_query", str("query")),
                        categoryRaw = str("category", "any"),
                        recipientQuery = str("recipient"),
                        userConfirmed = false, // Swarm strictly never auto-sends
                        aliases = aliasesProvider()
                    )
                    AgentResult.Success(json.get("message")?.asString.orEmpty(), source = "FileShareDispatcher")
                } else {
                    val res = whatsAppAgent.execute(WhatsAppAgent.WhatsAppCommand.SummarizeUnread(5))
                    when (res) {
                        is AgentResult.Success -> {
                            com.jarvis.assistant.security.sovereign.CyberBrainRuntime.inspectExternalToolOutput(appContext, "summarize_whatsapp_unread", res.data.summary)
                            AgentResult.Success(res.data.summary, res.latencyMs, res.source)
                        }
                        is AgentResult.Partial -> {
                            com.jarvis.assistant.security.sovereign.CyberBrainRuntime.inspectExternalToolOutput(appContext, "summarize_whatsapp_unread", res.data.summary)
                            AgentResult.Partial(res.data.summary, res.warning, res.latencyMs)
                        }
                        is AgentResult.Failure -> res
                    }
                }
            }

            SwarmAgentType.GOOGLE_WORKSPACE -> {
                val action = str("action", "gmail_read").lowercase()
                val json = when {
                    action.contains("drive") -> drive.searchFiles(str("query"))
                    action.contains("calendar") -> gcal.listEvents(2)
                    else -> gmail.readEmails(str("query", "is:unread"), 5)
                }
                if (json.get("ok")?.asBoolean == true) {
                    val msg = json.get("message")?.asString ?: "Checked $action (${json.get("count")?.asInt ?: 0} items)."
                    val originTool = if (action.contains("drive")) "drive_search" else if (action.contains("calendar")) "calendar_list_events" else "gmail_read"
                    com.jarvis.assistant.security.sovereign.CyberBrainRuntime.inspectExternalToolOutput(appContext, originTool, json.toString())
                    AgentResult.Success(msg, source = "GoogleWorkspace")
                } else {
                    AgentResult.Failure(
                        json.get("code")?.asString ?: "gws_error",
                        json.get("message")?.asString ?: "Google Workspace error",
                        false
                    )
                }
            }

            SwarmAgentType.MEDIA -> {
                val json = MediaControlManager.controlMusic(
                    context = appContext,
                    action = str("action", "status"),
                    app = str("app"),
                    positionSeconds = p.get("position_seconds")?.asDouble,
                    deltaSeconds = p.get("delta_seconds")?.asDouble,
                    query = str("query")
                )
                if (json.get("ok")?.asBoolean == true) {
                    AgentResult.Success("Music: ${json.get("action")?.asString} (${json.get("track")?.asString.orEmpty()})", source = "MediaControl")
                } else {
                    AgentResult.Failure("media_error", json.get("message")?.asString ?: "Media action failed.", false)
                }
            }

            SwarmAgentType.RIDE_BOOKING -> {
                val res = rideAgent.execute(
                    RideBookingAgent.RideRequest(
                        provider = str("provider", "auto_best"),
                        pickup = str("pickup", "my_location"),
                        destination = str("destination", str("query")),
                        comparePrices = bool("compare_prices")
                    )
                )
                when (res) {
                    is AgentResult.Success -> AgentResult.Success(res.data.message, res.latencyMs, res.source)
                    is AgentResult.Partial -> AgentResult.Partial(res.data.message, res.warning, res.latencyMs)
                    is AgentResult.Failure -> res
                }
            }

            SwarmAgentType.MEMORY -> {
                val q = str("query", task.title)
                val facts = com.jarvis.assistant.data.JarvisMemoryStore(appContext).searchMemory(q)
                AgentResult.Success("Memory hits: ${facts.size} for \"$q\"", source = "Memory")
            }

            SwarmAgentType.SYSTEM -> {
                AgentResult.Success("Ready for system command: ${str("query", task.title)}", source = "System")
            }
        }
    }
}
