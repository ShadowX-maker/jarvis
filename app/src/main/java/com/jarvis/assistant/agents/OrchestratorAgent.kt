package com.jarvis.assistant.agents

import android.content.Context
import com.google.gson.JsonParser
import com.jarvis.assistant.core.AgentResult
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.documents.DocumentFormat
import com.jarvis.assistant.documents.GeneratedDocument
import com.jarvis.assistant.documents.ReportSection
import com.jarvis.assistant.documents.ReportTable
import com.jarvis.assistant.documents.StructuredReport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Parallel Multi-Agent Orchestrator (F.R.I.D.A.Y. Core).
 * Coordinates SpeedRouterAgent, ResearchAgent, DocumentAgent, WhatsAppAgent,
 * and SystemToolAgent concurrently using SupervisorJob + async { }.
 */
class OrchestratorAgent(
    context: Context,
    prefs: JarvisPreferences,
    aliasesProvider: () -> Map<String, String> = { emptyMap() }
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val speedRouter = SpeedRouterAgent(prefs)
    val researchAgent = ResearchAgent(prefs)
    val documentAgent = DocumentAgent(appContext)
    val whatsAppAgent = WhatsAppAgent(appContext, aliasesProvider)

    private val _progress = MutableStateFlow<AgentProgressUpdate?>(null)
    val progress: StateFlow<AgentProgressUpdate?> = _progress.asStateFlow()

    data class PipelineOutcome(
        val document: GeneratedDocument,
        val whatsAppStatus: String = "",
        val needsWhatsAppConfirm: Boolean = false,
        val sourceCount: Int = 0,
        val injectionFlagged: Boolean = false
    )

    private fun emitStatus(agent: String, status: String) {
        _progress.value = AgentProgressUpdate(agent, status)
    }

    /**
     * End-to-end parallel Research -> AI Structure -> Document Build -> Optional WhatsApp Dispatch.
     * Runs Tavily search AND WhatsApp contact resolution simultaneously using async { }.
     */
    suspend fun runResearchToDocumentPipeline(
        topic: String,
        format: DocumentFormat,
        whatsAppRecipient: String? = null,
        userConfirmedSend: Boolean = false
    ): AgentResult<PipelineOutcome> = withContext(scope.coroutineContext) {
        val t0 = System.currentTimeMillis()
        emitStatus("Orchestrator", "Starting parallel research for \"$topic\"...")

        val researchDeferred = async {
            researchAgent.execute(
                ResearchAgent.ResearchRequest(
                    topic = topic,
                    subQueries = listOf("$topic key statistics", "$topic latest trends"),
                    maxResultsPerQuery = 4
                )
            )
        }
        val recipientDeferred = if (!whatsAppRecipient.isNullOrBlank()) {
            async { whatsAppAgent.execute(WhatsAppAgent.WhatsAppCommand.Resolve(whatsAppRecipient)) }
        } else null

        val researchRes = researchDeferred.await()
        val bundle = researchRes.getOrNull()
        val structured = if (bundle != null) {
            emitStatus("SpeedRouterAgent", "Structuring ${format.extension.uppercase()} report...")
            buildReportWithAi(topic, bundle)
        } else {
            // Honest fallback: generate a concise template note if Tavily key missing/offline
            StructuredReport(
                title = topic.replaceFirstChar { it.uppercase() },
                executiveSummary = "Live web research was unavailable (${(researchRes as? AgentResult.Failure)?.message ?: "no data"}). Add a Tavily API key in Settings -> API Keys for live cited research.",
                sections = listOf(
                    ReportSection(
                        heading = "Requested Topic",
                        body = topic,
                        bullets = listOf("Connect Tavily API key to automatically populate verified facts and citations.")
                    )
                )
            )
        }

        emitStatus("DocumentAgent", "Compiling ${format.extension.uppercase()} file...")
        val docRes = documentAgent.execute(DocumentAgent.DocumentRequest(structured, format))
        val doc = docRes.getOrNull()
            ?: return@withContext docRes as AgentResult.Failure

        var waStatus = ""
        var needsConfirm = false
        if (recipientDeferred != null && !whatsAppRecipient.isNullOrBlank()) {
            val resolved = recipientDeferred.await().getOrNull()?.resolvedName.orEmpty().ifBlank { whatsAppRecipient }
            emitStatus("WhatsAppAgent", "Preparing WhatsApp share for $resolved...")
            val waRes = whatsAppAgent.execute(
                WhatsAppAgent.WhatsAppCommand.SendDocument(
                    recipient = resolved,
                    doc = doc,
                    caption = "${doc.title} (${doc.format.label})",
                    userConfirmed = userConfirmedSend
                )
            )
            waStatus = waRes.getOrNull()?.summary ?: (waRes as? AgentResult.Failure)?.message.orEmpty()
            needsConfirm = waRes.getOrNull()?.needsConfirmation == true
        }

        emitStatus("Orchestrator", "Completed ${doc.fileName}")
        AgentResult.Success(
            PipelineOutcome(
                document = doc,
                whatsAppStatus = waStatus,
                needsWhatsAppConfirm = needsConfirm,
                sourceCount = bundle?.sources?.size ?: 0,
                injectionFlagged = bundle?.injectionFlagged == true
            ),
            latencyMs = System.currentTimeMillis() - t0,
            source = "multi_agent_pipeline"
        )
    }

    private suspend fun buildReportWithAi(
        topic: String,
        bundle: ResearchAgent.ResearchBundle
    ): StructuredReport {
        val rawEvidence = buildString {
            if (bundle.combinedAnswer.isNotBlank()) appendLine(bundle.combinedAnswer)
            bundle.sources.take(6).forEachIndexed { idx, s ->
                appendLine("${idx + 1}. ${s.title} (${s.url}): ${s.snippet}")
            }
        }
        val safeBlock = PromptGuardAgent.wrapUntrustedBlock("tavily_research", rawEvidence, 2_800)

        val sysPrompt = """
            You are F.R.I.D.A.Y.'s technical report structurer.
            Return ONLY valid JSON with this shape:
            {"title":"...","executiveSummary":"2-3 crisp sentences","sections":[{"heading":"...","body":"...","bullets":["..."]}],"tableTitle":"Key Takeaways","tableHeaders":["Aspect","Summary"],"tableRows":[["...","..."]]}
            Keep all facts grounded strictly in the provided data block. Never invent fake numbers.
        """.trimIndent()

        val aiRes = speedRouter.execute(
            SpeedRouterAgent.PromptRequest(
                systemPrompt = sysPrompt,
                userPrompt = "Topic: $topic\n\n$safeBlock",
                maxTokens = 850,
                temperature = 0.2f
            )
        )

        val aiJson = aiRes.getOrNull()
        if (!aiJson.isNullOrBlank()) {
            parseStructuredReport(topic, aiJson, bundle.sources.map { "${it.title} — ${it.url}" })?.let { return it }
        }

        // Deterministic fallback if AI unavailable/malformed
        return StructuredReport(
            title = topic.replaceFirstChar { it.uppercase() },
            executiveSummary = bundle.combinedAnswer.take(400).ifBlank { "Research findings compiled from ${bundle.sources.size} web source(s)." },
            sections = listOf(
                ReportSection(
                    heading = "Key Findings",
                    bullets = bundle.sources.take(6).map { "${it.title}: ${it.snippet.take(140)}" }
                )
            ),
            tables = if (bundle.sources.isNotEmpty()) listOf(
                ReportTable(
                    title = "Source Overview",
                    headers = listOf("Title", "URL"),
                    rows = bundle.sources.take(6).map { listOf(it.title.take(40), it.url.take(55)) }
                )
            ) else emptyList(),
            sources = bundle.sources.map { "${it.title} — ${it.url}" }
        )
    }

    internal fun parseStructuredReport(
        fallbackTitle: String,
        rawJson: String,
        sources: List<String>
    ): StructuredReport? = runCatching {
        val cleaned = rawJson.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val s = cleaned.indexOf('{')
        val e = cleaned.lastIndexOf('}')
        if (s < 0 || e <= s) return null
        val obj = JsonParser.parseString(cleaned.substring(s, e + 1)).asJsonObject
        val title = obj.get("title")?.asString?.take(90).orEmpty().ifBlank { fallbackTitle }
        val summary = obj.get("executiveSummary")?.asString?.take(500).orEmpty()
        val sections = obj.getAsJsonArray("sections")?.mapNotNull { el ->
            runCatching {
                val o = el.asJsonObject
                val h = o.get("heading")?.asString?.trim().orEmpty()
                val b = o.get("body")?.asString?.trim().orEmpty()
                val bullets = o.getAsJsonArray("bullets")?.mapNotNull { it.asString?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()
                if (h.isBlank() && b.isBlank() && bullets.isEmpty()) null else ReportSection(h, b, bullets)
            }.getOrNull()
        }.orEmpty()
        val headers = obj.getAsJsonArray("tableHeaders")?.mapNotNull { it.asString?.trim() }.orEmpty()
        val rows = obj.getAsJsonArray("tableRows")?.mapNotNull { r ->
            runCatching { r.asJsonArray.map { it.asString.orEmpty() } }.getOrNull()
        }.orEmpty()
        val tables = if (headers.isNotEmpty() && rows.isNotEmpty()) {
            listOf(ReportTable(obj.get("tableTitle")?.asString?.ifBlank { "Key Summary" } ?: "Key Summary", headers, rows))
        } else emptyList()

        StructuredReport(title = title, executiveSummary = summary, sections = sections, tables = tables, sources = sources)
    }.getOrNull()

    companion object {
        @Volatile
        private var instance: OrchestratorAgent? = null

        fun getInstance(
            context: Context,
            prefs: JarvisPreferences,
            aliasesProvider: () -> Map<String, String> = { emptyMap() }
        ): OrchestratorAgent = instance ?: synchronized(this) {
            instance ?: OrchestratorAgent(context, prefs, aliasesProvider).also { instance = it }
        }
    }
}
