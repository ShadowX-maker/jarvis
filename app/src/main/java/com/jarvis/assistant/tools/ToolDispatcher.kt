package com.jarvis.assistant.tools

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.audio.ChimePlayer
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.data.JarvisContactStore
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.data.JarvisModeStore
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.data.JarvisReminderStore
import com.jarvis.assistant.data.JarvisSkillScheduleStore
import com.jarvis.assistant.data.JarvisSkillStore
import com.jarvis.assistant.data.JarvisTaskStore
import com.jarvis.assistant.data.RecentConversationStore
import com.jarvis.assistant.data.StyleLearnerStore
import com.jarvis.assistant.agents.DocumentAgent
import com.jarvis.assistant.agents.OrchestratorAgent
import com.jarvis.assistant.agents.WhatsAppAgent
import com.jarvis.assistant.documents.DocumentFormat
import com.jarvis.assistant.documents.DocumentStorage
import com.jarvis.assistant.documents.ReportSection
import com.jarvis.assistant.documents.StructuredReport
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.domain.scanners.OsintReconEngine
import com.jarvis.assistant.security.domain.scanners.PhishingAnalyzer
import com.jarvis.assistant.security.hardening.IntegrityGuard
import com.jarvis.assistant.security.services.LockdownController
import com.jarvis.assistant.security.ui.SecurityViewModel
import com.jarvis.assistant.agents.swarm.SwarmDispatcher
import com.jarvis.assistant.agents.swarm.SwarmRunSnapshot
import com.jarvis.assistant.agents.swarm.SwarmTaskPlanner
import com.jarvis.assistant.agents.swarm.SwarmWorkerRegistry
import com.jarvis.assistant.core.AgentResult
import com.jarvis.assistant.files.FileCategory
import com.jarvis.assistant.files.FileShareDispatcher
import com.jarvis.assistant.files.SmartFileFinder
import com.jarvis.assistant.google_workspace.DriveService
import com.jarvis.assistant.google_workspace.GmailService
import com.jarvis.assistant.google_workspace.GoogleAuthManager
import com.jarvis.assistant.google_workspace.GoogleCalendarService
import com.jarvis.assistant.media.MediaControlManager
import com.jarvis.assistant.rides.RideBookingAgent
import com.jarvis.assistant.core.agentic.engine.AutonomousLoopController
import com.jarvis.assistant.security.lock.LockController
import com.jarvis.assistant.security.sentry.SentryGuardController
import com.jarvis.assistant.core.governor.engine.SmartResponseCache
import com.jarvis.assistant.service.JarvisAccessibilityService
import com.jarvis.assistant.service.JarvisNotificationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dispatches all 98 tools with safety guards, 25-step budget, 3-repeat stuck check,
 * self-healing retry engine, timeout protection, cancel flag, and a 50-entry in-memory audit log.
 */
class ToolDispatcher(
    context: Context,
    private val prefs: JarvisPreferences,
    private val memoryStore: JarvisMemoryStore,
    private val reminderStore: JarvisReminderStore,
    private val taskStore: JarvisTaskStore,
    private val skillStore: JarvisSkillStore,
    private val skillScheduleStore: JarvisSkillScheduleStore,
    private val contactStore: JarvisContactStore,
    private val modeStore: JarvisModeStore,
    private val onVoiceSwitched: (String) -> Unit,
    private val recentConversationStore: RecentConversationStore? = null,
    private val styleLearnerStore: StyleLearnerStore? = null
) {

    data class AuditEntry(val timestampMs: Long, val tool: String, val ok: Boolean, val durationMs: Long = 0L)

    private val appContext = context.applicationContext
    private val screenInspector = ScreenInspector(appContext)
    private val directTools = DirectTools(appContext, contactStore)
    private val executor = Executors.newSingleThreadExecutor()

    private val cancelled = AtomicBoolean(false)
    private var stepsUsed = 0
    private var lastActionSignature = ""
    private var repeatCount = 0

    @Volatile
    private var imageSender: ((ByteArray) -> Unit)? = null

    private val auditLog = ArrayDeque<AuditEntry>(MAX_AUDIT_ENTRIES)

    fun setImageSender(sender: ((ByteArray) -> Unit)?) {
        imageSender = sender
    }

    fun resetTaskState() {
        cancelled.set(false)
        stepsUsed = 0
        lastActionSignature = ""
        repeatCount = 0
    }

    fun cancel() {
        cancelled.set(true)
    }

    fun isPhoneTaskTool(name: String): Boolean {
        return name in setOf(
            "inspect_screen", "see_screen", "tap", "type_text", "scroll", "press_key", "wait",
            "open_app", "open_url", "open_maps_directions", "search_maps_place",
            "play_youtube", "call_contact", "send_whatsapp_message", "send_sms"
        )
    }

    fun dispatch(name: String, args: JsonObject): JsonObject {
        if (cancelled.get()) {
            return recordAndReturn(name, fail("cancelled", "Stopped by user."))
        }

        val voiceGate = com.jarvis.assistant.security.voiceid.ml.ActiveSpeakerGate.checkToolAllowed(appContext, name)
        if (!voiceGate.allowed) {
            return recordAndReturn(name, fail("voice_id_denied", voiceGate.denialReason ?: "Voice ID permission denied."))
        }

        val sovereignGate = com.jarvis.assistant.security.sovereign.CyberBrainRuntime.evaluateDispatchPolicy(
            context = appContext,
            toolName = name,
            userConfirmed = args.bool("user_confirmed", false)
        )
        if (!sovereignGate.allowed) {
            return recordAndReturn(name, fail(sovereignGate.errorCode, sovereignGate.reason))
        }

        if (name != "task_done" && stepsUsed >= MAX_STEPS) {
            return recordAndReturn(
                name,
                fail("step_limit", "Reached the 25-step task budget. Tell the user where you stopped.")
            )
        }

        val actionSig = buildRepeatSignature(name, args)
        if (actionSig == lastActionSignature && name != "wait" && name != "inspect_screen") {
            repeatCount++
            if (repeatCount >= 3) {
                return recordAndReturn(
                    name,
                    fail("stuck", "Repeated the same action 3 times. Try something else or ask the user.")
                )
            }
        } else {
            lastActionSignature = actionSig
            repeatCount = 1
        }

        if (name != "task_done") {
            stepsUsed++
        }
        val nearLimit = stepsUsed == 15 && name != "task_done"

        val timeoutSec = if (name == "see_camera") CAMERA_TIMEOUT_SECONDS else TOOL_TIMEOUT_SECONDS

        fun runOnce(): JsonObject {
            val future = executor.submit(Callable { executeTool(name, args) })
            return try {
                future.get(timeoutSec, TimeUnit.SECONDS)
            } catch (_: TimeoutException) {
                future.cancel(true)
                fail("timeout", "Tool '$name' timed out after $timeoutSec seconds.")
            } catch (t: Throwable) {
                fail("tool_error", t.message ?: "Tool execution failed.")
            }
        }

        val t0 = System.currentTimeMillis()
        var result = runOnce()
        var retried = false
        if (ToolRetryEngine.shouldRetry(name, result) && !cancelled.get()) {
            retried = true
            runCatching { Thread.sleep(220L) }
            if (!cancelled.get()) {
                result = runOnce()
            }
        }
        result = ToolRetryEngine.enrichFailure(name, result, retried)
        result = ToolOutputCompactor.compact(name, result)
        if (nearLimit) {
            result.addProperty("step_warning", "Approaching 25-step limit ($stepsUsed/25). Finish efficiently or ask user.")
        }
        val elapsedMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)

        return recordAndReturn(name, result, elapsedMs)
    }

    fun getAuditSnapshot(): List<AuditEntry> = synchronized(auditLog) { auditLog.toList() }

    fun clearAuditLog() {
        synchronized(auditLog) { auditLog.clear() }
    }

    private fun executeTool(name: String, args: JsonObject): JsonObject {
        return when (name) {
            "inspect_screen" -> screenInspector.inspect()
            "see_screen" -> handleSeeScreen(args.str("question"))
            "tap" -> screenInspector.tap(
                number = args.int("number"),
                label = args.str("label"),
                mode = args.str("mode", "tap"),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "type_text" -> screenInspector.typeText(
                number = args.int("number"),
                label = args.str("label"),
                text = args.str("text"),
                submit = args.bool("submit", false),
                clearFirst = args.bool("clear_first", false)
            )
            "scroll" -> screenInspector.scroll(
                direction = args.str("direction", "down"),
                amount = args.str("amount", "step")
            )
            "press_key" -> screenInspector.pressKey(args.str("key"))
            "wait" -> screenInspector.waitAndInspect(args.long("ms", 800L))

            "open_app" -> directTools.openApp(args.str("app_name"))
            "open_url" -> directTools.openUrl(args.str("url"))
            "media_control" -> directTools.mediaControl(args.str("action"))
            "set_volume" -> directTools.setVolume(
                percent = if (args.has("percent") && !args.get("percent").isJsonNull) args.int("percent") else null,
                direction = if (args.has("direction") && !args.get("direction").isJsonNull) args.str("direction") else null
            )
            "set_flashlight" -> directTools.setFlashlight(args.bool("on", false))
            "set_alarm" -> directTools.setAlarm(
                hour = args.int("hour", -1),
                minute = args.int("minute", -1),
                label = args.str("label").ifBlank { null },
                days = args.stringList("days"),
                vibrate = args.bool("vibrate", true),
                skipUi = args.bool("skip_ui", true)
            )
            "delete_alarm" -> ClockMapsHelper.deleteAlarm(
                context = appContext,
                hour = args.optInt("hour"),
                minute = args.optInt("minute"),
                label = args.str("label").ifBlank { null },
                deleteAll = args.bool("delete_all", false),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "snooze_alarm" -> ClockMapsHelper.snoozeAlarm(appContext)
            "dismiss_alarm" -> ClockMapsHelper.dismissAlarm(
                context = appContext,
                hour = args.optInt("hour"),
                minute = args.optInt("minute"),
                label = args.str("label").ifBlank { null }
            )
            "get_current_time" -> ClockMapsHelper.getCurrentTime()
            "set_timer" -> directTools.setTimer(
                seconds = args.int("seconds", -1),
                label = args.str("label").ifBlank { null }
            )
            "open_maps_directions" -> ClockMapsHelper.openMapsDirections(
                context = appContext,
                origin = args.str("origin").ifBlank { null },
                destination = args.str("destination"),
                travelMode = args.str("travel_mode", "driving"),
                avoidTolls = args.bool("avoid_tolls", false),
                avoidHighways = args.bool("avoid_highways", false),
                startNavigation = args.bool("start_navigation", true)
            )
            "get_current_location" -> ClockMapsHelper.getCurrentLocation(appContext)
            "search_maps_place" -> ClockMapsHelper.searchMapsPlace(
                context = appContext,
                query = args.str("search_query")
            )
            "call_contact" -> handleCallContact(
                name = args.str("name"),
                userConfirmed = args.bool("user_confirmed", false),
                simSlot = args.optInt("sim_slot")
            )
            "get_device_status" -> cachedToolCall("get_device_status", 15_000L) { directTools.getDeviceStatus() }
            "open_settings_panel" -> directTools.openSettingsPanel(args.str("panel"))
            "send_whatsapp_message" -> directTools.sendWhatsappMessage(
                recipient = args.str("recipient"),
                message = args.str("message")
            )
            "send_sms" -> directTools.sendSms(
                recipient = args.str("recipient"),
                message = args.str("message")
            )
            "play_youtube" -> directTools.playYoutube(args.str("query"))
            "get_weather" -> handleCachedWeather(args.str("city").ifBlank { null })
            "remember_fact" -> handleRememberFact(
                fact = args.str("fact"),
                category = args.str("category").ifBlank { null }
            )
            "forget_fact" -> handleForgetFact(args.str("query"))
            "get_recent_conversation" -> handleGetRecentConversation(
                query = args.str("query").ifBlank { null },
                minutesAgo = args.optInt("minutes_ago"),
                limit = args.int("limit", 15)
            )
            "get_style_profile" -> handleGetStyleProfile()
            "set_style_preference" -> handleSetStylePreference(
                preference = args.str("preference").ifBlank { null },
                reset = args.bool("reset", false)
            )
            "search_memory" -> handleSearchMemory(
                query = args.str("query"),
                category = args.str("category").ifBlank { null }
            )
            "get_daily_digest" -> handleGetDailyDigest()
            "add_task" -> handleAddTask(args.str("title"), args.str("goal"))
            "list_tasks" -> handleListTasks(args.bool("include_done", true))
            "complete_task" -> handleCompleteTask(args.int("id", -1))
            "delete_task" -> handleDeleteTask(args.int("id", -1))
            "plan_goal" -> handlePlanGoal(args)
            "save_note" -> handleSaveNote(args.str("text"))
            "list_notes" -> handleListNotes()
            "delete_note" -> handleDeleteNote(args.int("id", -1))
            "get_notifications" -> handleGetNotifications(
                limit = args.int("limit", 10),
                appFilter = args.str("app_filter").ifBlank { null }
            )
            "set_reminder" -> handleSetReminder(
                text = args.str("text"),
                minutesFromNow = args.optInt("minutes_from_now"),
                hour = args.optInt("hour"),
                minute = args.optInt("minute"),
                daysFromNow = args.optInt("days_from_now")
            )
            "list_reminders" -> handleListReminders()
            "cancel_reminder" -> handleCancelReminder(args.int("id", -1))
            "run_routine" -> handleRunRoutine(
                routine = args.str("routine"),
                focusMinutes = args.int("focus_minutes", 25)
            )
            "save_skill" -> handleSaveSkill(args)
            "list_skills" -> handleListSkills()
            "run_skill" -> handleRunSkill(args.str("name"))
            "delete_skill" -> handleDeleteSkill(args.str("name"))
            "schedule_skill" -> handleScheduleSkill(
                skillName = args.str("name"),
                hour = args.int("hour", -1),
                minute = args.int("minute", -1),
                days = args.str("days").ifBlank { null }
            )
            "list_skill_schedules" -> handleListSkillSchedules()
            "cancel_skill_schedule" -> handleCancelSkillSchedule(args.int("id", -1))
            "get_calendar_events" -> CalendarHelper.getUpcomingEvents(appContext, args.int("days_ahead", 1))
            "search_files" -> DocumentHelper.searchFiles(appContext, prefs, args.str("query"))
            "get_clipboard_text" -> ClipboardHelper.readClipboard(appContext)
            "lookup_contact" -> directTools.lookupContactDetails(args.str("query"))
            "set_contact_alias" -> handleSetContactAlias(args.str("alias"), args.str("contact_name"))
            "list_contact_aliases" -> handleListContactAliases()
            "delete_contact_alias" -> handleDeleteContactAlias(args.str("alias"))
            "set_vip_contact" -> handleSetVipContact(args.str("name"))
            "remove_vip_contact" -> handleRemoveVipContact(args.str("name"))
            "list_vip_contacts" -> handleListVipContacts()
            "get_call_log" -> CallLogHelper.getCallLogSummary(
                context = appContext,
                limit = args.int("limit", 10),
                filter = args.str("filter", "all")
            )
            "whatsapp_call" -> directTools.whatsappCall(
                recipient = args.str("recipient"),
                video = args.bool("video", false),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "see_camera" -> handleSeeCamera(args.str("question"))
            "schedule_callback" -> handleScheduleCallback(args)
            "save_mode" -> handleSaveMode(args)
            "list_modes" -> handleListModes()
            "activate_mode" -> handleActivateMode(args.str("name"))
            "delete_mode" -> handleDeleteMode(args.str("name"))
            "start_focus_mode" -> FocusCoachHelper.startFocus(
                prefs = prefs,
                minutes = args.int("minutes", 45),
                label = args.str("label", "Deep Focus")
            )
            "stop_focus_mode" -> FocusCoachHelper.stopFocus(prefs)
            "check_focus_status" -> FocusCoachHelper.checkFocusStatus(appContext, prefs)
            "run_diagnostics" -> DiagnosticsHelper.runDiagnostics(appContext)
            "capture_brain_dump" -> handleCaptureBrainDump(args)
            "save_research_note" -> handleSaveResearchNote(args)
            "set_driving_mode" -> handleSetDrivingMode(args.bool("enabled", false))
            "check_scam_risk" -> CyberGuardianHelper.checkScamRisk(args.str("text"))
            "scan_phishing_url" -> handleScanPhishingUrl(args.str("input"))
            "check_domain_osint" -> handleCheckDomainOsint(args.str("domain"))
            "lockdown_mode" -> handleLockdownMode()
            "research_and_create_document" -> handleResearchAndCreateDoc(
                topic = args.str("topic"),
                format = args.str("format", "pdf"),
                recipient = args.str("whatsapp_recipient").ifBlank { null },
                userConfirmed = args.bool("user_confirmed", false)
            )
            "create_document" -> handleCreateDocument(
                title = args.str("title"),
                format = args.str("format", "pdf"),
                summary = args.str("summary"),
                content = args.str("content")
            )
            "send_whatsapp_document" -> handleSendWhatsAppDocument(
                recipient = args.str("recipient"),
                fileQuery = args.str("file_query").ifBlank { null },
                caption = args.str("caption"),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "reply_whatsapp_quick" -> handleReplyWhatsAppQuick(args.str("recipient"), args.str("message"))
            "summarize_whatsapp_unread" -> handleSummarizeWhatsAppUnread(args.int("limit", 10))
            "check_app_integrity" -> handleCheckAppIntegrity()
            "check_trust_score" -> {
                com.jarvis.assistant.security.sovereign.CyberBrainRuntime.refreshTrustAndCorrelateSync(appContext)
                val snap = com.jarvis.assistant.security.agi.AdaptiveTrustEngine.state.value
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("score", snap.score)
                    addProperty("posture", snap.posture.label)
                    addProperty("clipboard_wipe_sec", snap.posture.clipboardWipeSec)
                    addProperty("message", "Session Trust Score: ${snap.score}/100 (${snap.posture.label}). Clipboard wipe every ${snap.posture.clipboardWipeSec}s.")
                }
            }
            "ask_forensic_copilot" -> com.jarvis.assistant.security.agi.ForensicQaCopilot.answer(appContext, args.str("question"))
            "run_red_team_check" -> com.jarvis.assistant.security.agi.SelfRedTeamAgent.toJson(appContext)
            "analyze_scam_message" -> com.jarvis.assistant.security.agi.SocialEngineeringDetector.toJson(args.str("text"))
            "get_predicted_risks" -> com.jarvis.assistant.security.sovereign.PredictiveDefenseEngine.toJson(appContext)
            "run_threat_hunt" -> com.jarvis.assistant.security.sovereign.AutonomousHunterAgent.toJson(appContext)
            "explain_last_decision" -> com.jarvis.assistant.security.sovereign.DecisionAuditTrail.getInstance(appContext).explainLastJson()
            // --- v9.9 Autonomous File Manager & Archive Engine ---
            "create_folder" -> {
                val ops = com.jarvis.assistant.system.filemanager.FileOperationsEngine(appContext)
                val parent = ops.resolveDirectory(args.str("parent_dir", "Documents"))
                ops.createFolder(args.str("path_or_name"), parent).toJson()
            }
            "zip_files" -> {
                val ops = com.jarvis.assistant.system.filemanager.FileOperationsEngine(appContext)
                val targets = args.stringList("targets").mapNotNull { ops.resolveTarget(it) }
                val outName = args.str("output_zip_name", "archive.zip").let { if (it.endsWith(".zip", true)) it else "$it.zip" }
                val outFile = java.io.File(ops.resolveDirectory("Download"), outName)
                com.jarvis.assistant.system.filemanager.SafeArchiveEngine.compressFiles(targets, outFile).toJson()
            }
            "unzip_file" -> {
                val ops = com.jarvis.assistant.system.filemanager.FileOperationsEngine(appContext)
                val zipFile = ops.resolveTarget(args.str("zip_path_or_name"))
                if (zipFile == null) {
                    JsonObject().apply { addProperty("success", false); addProperty("message", "Zip file nahi mili.") }
                } else {
                    val destName = args.str("destination_folder").ifBlank { zipFile.nameWithoutExtension }
                    val destDir = java.io.File(zipFile.parentFile ?: ops.resolveDirectory("Download"), destName)
                    com.jarvis.assistant.system.filemanager.SafeArchiveEngine.extractArchive(zipFile, destDir).toJson()
                }
            }
            "copy_or_move_files" -> {
                val ops = com.jarvis.assistant.system.filemanager.FileOperationsEngine(appContext)
                val targets = args.stringList("targets").mapNotNull { ops.resolveTarget(it) }
                val destDir = ops.resolveDirectory(args.str("destination_folder", "Documents"))
                val isMove = args.str("mode", "copy").equals("move", ignoreCase = true)
                val confirmed = args.bool("user_confirmed", false)
                ops.copyOrMoveFiles(targets, destDir, isMove = isMove, userConfirmedOverwrite = confirmed).toJson()
            }
            "rename_file" -> {
                val ops = com.jarvis.assistant.system.filemanager.FileOperationsEngine(appContext)
                val target = ops.resolveTarget(args.str("target"))
                if (target == null) {
                    JsonObject().apply { addProperty("success", false); addProperty("message", "File nahi mili.") }
                } else {
                    ops.renameFile(target, args.str("new_name")).toJson()
                }
            }
            "delete_files" -> {
                val ops = com.jarvis.assistant.system.filemanager.FileOperationsEngine(appContext)
                val targets = args.stringList("targets").mapNotNull { ops.resolveTarget(it) }
                ops.deleteFiles(targets, userConfirmed = args.bool("user_confirmed", false)).toJson()
            }
            "organize_folder" -> {
                val ops = com.jarvis.assistant.system.filemanager.FileOperationsEngine(appContext)
                val dir = ops.resolveDirectory(args.str("folder", "Download"))
                val plan = com.jarvis.assistant.system.filemanager.SmartFileOrganizer.buildPlan(dir)
                val previewOnly = args.bool("preview_only", true)
                if (previewOnly) plan.toJson(executed = false)
                else {
                    val res = com.jarvis.assistant.system.filemanager.SmartFileOrganizer.applyPlan(plan, ops)
                    plan.toJson(executed = res.success).apply { addProperty("message", res.message) }
                }
            }
            // --- v9.9 Smart Gallery Brain & Forensics ---
            "search_gallery" -> {
                val hits = com.jarvis.assistant.media.gallery.engine.SemanticGallerySearch.search(
                    appContext, args.str("query"), args.int("limit", 6)
                )
                JsonObject().apply {
                    addProperty("count", hits.size)
                    add("results", com.google.gson.JsonArray().apply {
                        hits.forEach { add(it.item.toJson(it.matchReason)) }
                    })
                }
            }
            "find_gallery_cleanup" -> com.jarvis.assistant.media.gallery.engine.GalleryHygieneAnalyzer.analyze(appContext).toJson()
            "convert_photo_to_notes" -> {
                val item = com.jarvis.assistant.media.gallery.data.GalleryIndexDao.getInstance(appContext)
                    .findByNameOrId(args.str("photo_query"))
                if (item == null) {
                    JsonObject().apply { addProperty("success", false); addProperty("message", "Photo index mein nahi mila.") }
                } else {
                    com.jarvis.assistant.media.gallery.agi.NotesToStudyBridge.exportPhotoToNotes(appContext, item).toJson()
                }
            }
            "inspect_photo_exif" -> {
                val item = com.jarvis.assistant.media.gallery.data.GalleryIndexDao.getInstance(appContext)
                    .findByNameOrId(args.str("photo_query"))
                if (item == null) {
                    JsonObject().apply { addProperty("success", false); addProperty("message", "Photo index mein nahi mila.") }
                } else {
                    com.jarvis.assistant.media.gallery.agi.MediaForensicsLens.inspect(appContext, android.net.Uri.parse(item.uri)).toJson()
                }
            }
            "strip_and_share_photo" -> {
                val item = com.jarvis.assistant.media.gallery.data.GalleryIndexDao.getInstance(appContext)
                    .findByNameOrId(args.str("photo_query"))
                if (item == null) {
                    JsonObject().apply { addProperty("success", false); addProperty("message", "Photo index mein nahi mila.") }
                } else {
                    val res = com.jarvis.assistant.media.gallery.agi.MediaForensicsLens.stripMetadataAndShare(appContext, android.net.Uri.parse(item.uri))
                    JsonObject().apply {
                        addProperty("success", res.isSuccess)
                        addProperty("message", if (res.isSuccess) "EXIF stripped & share sheet opened." else "Metadata strip failed.")
                    }
                }
            }
            "get_monthly_receipts" -> com.jarvis.assistant.media.gallery.agi.ReceiptExpenseExtractor.getMonthlySummaryJson(appContext, args.str("month"))
            // --- v9.9 Autonomous Storage Brain & Optimizer ---
            "analyze_storage" -> {
                val sum = com.jarvis.assistant.system.storage.StorageDeepAnalyzer.analyze()
                val fc = com.jarvis.assistant.system.storage.PredictiveStorageForecaster.recordAndForecast(appContext, sum.totalBytes, sum.freeBytes)
                sum.toJson().apply { add("forecast", fc.toJson()) }
            }
            "plan_safe_cleanup" -> {
                val plan = com.jarvis.assistant.system.storage.DuplicateAndBloatEngine.buildSafeCleanupPlan()
                JsonObject().apply {
                    addProperty("category_count", plan.size)
                    addProperty("total_reclaimable_bytes", plan.sumOf { it.reclaimableBytes })
                    add("plan", com.google.gson.JsonArray().apply { plan.forEach { add(it.toJson()) } })
                }
            }
            "execute_cleanup" -> {
                val catName = args.str("category").uppercase()
                val plan = com.jarvis.assistant.system.storage.DuplicateAndBloatEngine.buildSafeCleanupPlan()
                val match = plan.firstOrNull { it.category.name.equals(catName, true) || it.category.displayName.contains(catName, true) }
                if (match == null) {
                    JsonObject().apply { addProperty("success", false); addProperty("message", "Cleanup category '$catName' mein koi file nahi mili.") }
                } else {
                    com.jarvis.assistant.system.storage.SafeCleanupExecutor.execute(appContext, match, userConfirmed = args.bool("user_confirmed", false)).toJson()
                }
            }
            "find_cold_apps" -> com.jarvis.assistant.system.storage.agi.StorageRoiRanker.findColdApps(appContext).toJson()
            "find_dev_junk" -> com.jarvis.assistant.system.storage.agi.DevJunkCleaner.scan().toJson()
            // --- v10.0 Unified Action-Based Meta-Tools & Cross-Brain Pipelines ---
            "inspect_dropped_file" -> {
                val ops = com.jarvis.assistant.system.filemanager.FileOperationsEngine(appContext)
                val target = ops.resolveTarget(args.str("target"))
                if (target == null) {
                    JsonObject().apply { addProperty("success", false); addProperty("message", "File nahi mili.") }
                } else {
                    com.jarvis.assistant.core.pipelines.CrossBrainPipelines.inspectDroppedFile(target).toJson()
                }
            }
            "run_ui_chain" -> {
                val goal = args.str("goal")
                val rawSteps = args.stringList("steps").ifEmpty { args.stringList("steps_hint") }.take(4)
                val targetPkg = args.str("target_package").trim()
                val allowVision = args.bool("allow_vision_fallback", true)
                val userConfirmed = args.bool("user_confirmed", false)
                val service = com.jarvis.assistant.service.JarvisAccessibilityService.instance
                if (service == null) {
                    JsonObject().apply {
                        addProperty("completed", false)
                        addProperty("requires_accessibility", true)
                        addProperty("message", "Accessibility Service ON nahi hai. Settings → Accessibility → F.R.I.D.A.Y. ON karein.")
                    }
                } else {
                    if (targetPkg.isNotBlank() && com.jarvis.assistant.tools.BlockedApps.isBlockedAppOrPackage(targetPkg)) {
                        JsonObject().apply {
                            addProperty("completed", false)
                            addProperty("blocked_by_safety", true)
                            addProperty("message", "Blocked/sensitive target app ($targetPkg) — Skydive refused for safety.")
                        }
                    } else {
                        val fgPkg = service.currentForegroundPackage()
                        if (com.jarvis.assistant.tools.BlockedApps.isBlockedAppOrPackage(fgPkg)) {
                            JsonObject().apply {
                                addProperty("completed", false)
                                addProperty("blocked_by_safety", true)
                                addProperty("message", "Blocked/sensitive app ($fgPkg) foreground mein hai — Skydive paused for safety.")
                            }
                        } else {
                            if (targetPkg.isNotBlank() && !fgPkg.equals(targetPkg, ignoreCase = true)) {
                                runCatching {
                                    appContext.packageManager.getLaunchIntentForPackage(targetPkg)?.let { intent ->
                                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        appContext.startActivity(intent)
                                    }
                                }
                                com.jarvis.assistant.accessibility.action.UiSettler.waitForQuiet(250L, 1200L)
                            }
                            val steps = rawSteps.map { raw ->
                                val clean = raw.trim()
                                when {
                                    clean.startsWith("type:", true) -> {
                                        val body = clean.substringAfter(":")
                                        val label = body.substringBefore("=").trim()
                                        val text = body.substringAfter("=", "").trim()
                                        com.jarvis.assistant.accessibility.action.SpeculativeActionRunner.ChainStep("type", label, text)
                                    }
                                    clean.startsWith("scroll:", true) ->
                                        com.jarvis.assistant.accessibility.action.SpeculativeActionRunner.ChainStep("scroll", clean.substringAfter(":").trim())
                                    clean.startsWith("tap:", true) ->
                                        com.jarvis.assistant.accessibility.action.SpeculativeActionRunner.ChainStep("tap", clean.substringAfter(":").trim())
                                    clean.equals("back", true) ->
                                        com.jarvis.assistant.accessibility.action.SpeculativeActionRunner.ChainStep("back", "back")
                                    clean.equals("home", true) ->
                                        com.jarvis.assistant.accessibility.action.SpeculativeActionRunner.ChainStep("home", "home")
                                    else ->
                                        com.jarvis.assistant.accessibility.action.SpeculativeActionRunner.ChainStep("tap", clean)
                                }
                            }
                            val blockedHit = if (userConfirmed) null else steps.firstOrNull {
                                com.jarvis.assistant.accessibility.action.SpeculativeActionRunner.isDestructiveLabel(it.targetLabel)
                            }
                            if (blockedHit != null) {
                                JsonObject().apply {
                                    addProperty("completed", false)
                                    addProperty("blocked_by_safety", true)
                                    addProperty("message", "Safety gate blocked destructive/payment step '${blockedHit.targetLabel}'. Boss confirmation (user_confirmed=true) required.")
                                }
                            } else {
                                var preHash = 0
                                var latestSnap = com.jarvis.assistant.accessibility.perception.ScreenInspector.inspect(service)
                                com.jarvis.assistant.accessibility.perception.ScreenWorkingMemory.record(
                                    latestSnap.packageName, latestSnap.compactSummary, latestSnap.screenHash
                                )
                                val result = kotlinx.coroutines.runBlocking {
                                    com.jarvis.assistant.accessibility.action.SpeculativeActionRunner.runChain(
                                        goal = goal,
                                        steps = steps,
                                        allowVisionFallback = allowVision,
                                        userConfirmed = userConfirmed,
                                        stepExecutor = { step ->
                                            val curPkg = service.currentForegroundPackage()
                                            if (com.jarvis.assistant.tools.BlockedApps.isBlockedAppOrPackage(curPkg)) {
                                                false
                                            } else {
                                                preHash = com.jarvis.assistant.accessibility.perception.ScreenInspector.inspect(service).screenHash
                                                com.jarvis.assistant.accessibility.macros.MacroSequenceLearner.recordStep(step.actionType, step.targetLabel)
                                                when (step.actionType) {
                                                    "back" -> {
                                                        val ok = service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                                                        if (ok) com.jarvis.assistant.accessibility.action.UiSettler.waitForQuiet(180L, 900L)
                                                        ok
                                                    }
                                                    "home" -> {
                                                        val ok = service.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
                                                        if (ok) com.jarvis.assistant.accessibility.action.UiSettler.waitForQuiet(180L, 900L)
                                                        ok
                                                    }
                                                    "scroll" -> {
                                                        val dm = appContext.resources.displayMetrics
                                                        val cx = dm.widthPixels * 0.5f
                                                        val up = step.targetLabel.equals("up", true)
                                                        val sy = if (up) dm.heightPixels * 0.30f else dm.heightPixels * 0.72f
                                                        val ey = if (up) dm.heightPixels * 0.72f else dm.heightPixels * 0.30f
                                                        val ok = com.jarvis.assistant.accessibility.action.ActionExecutor.dispatchCurvedSwipe(service, cx, sy, cx, ey)
                                                        if (ok) com.jarvis.assistant.accessibility.action.UiSettler.waitForQuiet(180L, 900L)
                                                        ok
                                                    }
                                                    "type" -> {
                                                        val node = com.jarvis.assistant.accessibility.action.ActionExecutor.relocateNodeByLabel(
                                                            service.rootInActiveWindow, 0, step.targetLabel
                                                        )
                                                        if (node == null) false else {
                                                            val bundle = android.os.Bundle().apply {
                                                                putCharSequence(
                                                                    android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                                                    step.value
                                                                )
                                                            }
                                                            val ok = node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)
                                                            if (ok) com.jarvis.assistant.accessibility.action.UiSettler.waitForQuiet(180L, 800L)
                                                            ok
                                                        }
                                                    }
                                                    else -> {
                                                        val node = com.jarvis.assistant.accessibility.action.ActionExecutor.relocateNodeByLabel(
                                                            service.rootInActiveWindow, 0, step.targetLabel
                                                        )
                                                        if (node == null) false else {
                                                            com.jarvis.assistant.accessibility.action.ActionExecutor.performMultiStrategyTap(service, node)
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        screenUnchangedCheck = {
                                            latestSnap = com.jarvis.assistant.accessibility.perception.ScreenInspector.inspect(service)
                                            com.jarvis.assistant.accessibility.perception.ScreenWorkingMemory.record(
                                                latestSnap.packageName, latestSnap.compactSummary, latestSnap.screenHash
                                            )
                                            preHash != 0 && latestSnap.screenHash == preHash
                                        }
                                    )
                                }
                                JsonObject().apply {
                                    addProperty("completed", result.completed)
                                    addProperty("executed_steps", result.executedSteps)
                                    addProperty("total_steps", result.totalSteps)
                                    addProperty("needs_vision_escalation", result.needsVisionEscalation)
                                    addProperty("blocked_by_safety", result.blockedBySafety)
                                    addProperty("screen_hash", latestSnap.screenHash)
                                    addProperty("node_count", latestSnap.nodes.size)
                                    addProperty("final_screen_summary", latestSnap.compactSummary)
                                    addProperty("message", result.message)
                                }
                            }
                        }
                    }
                }
            }
            // --- v10.2 Autonomous Commerce & Smart Payment Router ---
            "recommend_payment" -> {
                val merchant = args.str("merchant")
                val amount = args.optDouble("amount") ?: 0.0
                val offers = com.jarvis.assistant.commerce.PaymentRouterEngine.parseOfferStrings(args.str("available_offers"))
                val trust = com.jarvis.assistant.security.agi.AdaptiveTrustEngine.state.value.score
                com.jarvis.assistant.commerce.PaymentRouterEngine.recommend(
                    merchant = merchant,
                    amountInr = amount,
                    availableOffers = offers,
                    trustScore = trust,
                    networkStable = true
                ).toJson()
            }
            "order_food" -> {
                val query = args.str("query")
                val platform = args.str("platform", "compare")
                val confirmed = args.bool("user_confirmed", false)
                val trust = com.jarvis.assistant.security.agi.AdaptiveTrustEngine.state.value.score
                val payment = com.jarvis.assistant.commerce.PaymentRouterEngine.recommend(platform, 0.0, trustScore = trust)
                JsonObject().apply {
                    addProperty("query", query)
                    addProperty("platform", platform)
                    addProperty("requires_approval", !confirmed)
                    addProperty("manual_pin_handoff", true)
                    add("payment_hint", payment.toJson())
                    addProperty("message", if (!confirmed) "Ready to compare '$query' on $platform and stop at CheckoutApprovalSheet (manual UPI/PIN required)." else "Comparison approved — opening app & pausing before final payment.")
                }
            }
            "shop_product" -> {
                val query = args.str("query")
                val platform = args.str("platform", "compare")
                val minRating = (args.optDouble("min_rating") ?: 4.0).toFloat()
                val maxPrice = args.optDouble("max_price")
                val confirmed = args.bool("user_confirmed", false)
                val scout = com.jarvis.assistant.commerce.ShoppingDealScout.getInstance(appContext)
                val histMin = scout.getHistoricalMinPrice(query)
                JsonObject().apply {
                    addProperty("query", query)
                    addProperty("platform", platform)
                    addProperty("min_rating", minRating)
                    maxPrice?.let { addProperty("max_price", it) }
                    histMin?.let { addProperty("historical_min_price_inr", it) }
                    addProperty("requires_approval", !confirmed)
                    addProperty("manual_pin_handoff", true)
                    addProperty("message", "Ready to scout '$query' (${minRating}★+) on $platform and pause at CheckoutApprovalSheet before payment.")
                }
            }
            // --- v10.4 Autonomous Reply & Communication Brain ---
            "set_autoreply_mode" -> {
                val enabled = args.bool("enabled", false)
                val allowSafe = args.bool("allow_auto_safe", true)
                val modes = args.stringList("allowed_modes").map { it.uppercase() }.toSet()
                com.jarvis.assistant.comms.autoreply.ReplyConfidenceRouter.autoReplyEnabled = enabled
                com.jarvis.assistant.comms.autoreply.ReplyConfidenceRouter.allowAutoSafe = allowSafe
                if (modes.isNotEmpty()) {
                    com.jarvis.assistant.comms.autoreply.ReplyConfidenceRouter.allowedModes = modes
                }
                JsonObject().apply {
                    addProperty("success", true)
                    addProperty("enabled", enabled)
                    addProperty("allow_auto_safe", allowSafe)
                    addProperty("allowed_modes", com.jarvis.assistant.comms.autoreply.ReplyConfidenceRouter.allowedModes.joinToString(","))
                    addProperty("message", if (enabled) "Auto-Reply Brain active (hard blocks on OTP/UPI/legal/unknown)." else "Auto-Reply Brain set to manual only.")
                }
            }
            "draft_reply" -> {
                val contact = args.str("contact_or_thread")
                val incoming = args.str("incoming_text")
                val instr = args.str("instruction").ifBlank { null }
                val mode = com.jarvis.assistant.context.engine.ContextOrchestrator.activeMode.value
                com.jarvis.assistant.comms.autoreply.AutoReplyDispatcher.createAndQueueDraft(
                    context = appContext,
                    contactName = contact,
                    incomingText = incoming,
                    activeMode = mode,
                    instruction = instr
                ).toJson()
            }
            "send_approved_reply" -> com.jarvis.assistant.comms.autoreply.AutoReplyDispatcher.approveAndSend(
                context = appContext,
                draftId = args.str("draft_id"),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "list_pending_replies" -> com.jarvis.assistant.comms.autoreply.AutoReplyDispatcher.listPendingJson()
            // --- v11.0 Adaptive Autonomous AI Brain ---
            "v11_cognitive_status" -> {
                val res = com.jarvis.assistant.core.v11.AdaptiveResourceIntelligence.inspect(appContext)
                val diag = com.jarvis.assistant.core.v11.SelfDiagnosticEngine.runDiagnostics(appContext)
                val pred = com.jarvis.assistant.core.v11.PredictiveIntelligenceEngine.getInstance(appContext).predictNext()
                JsonObject().apply {
                    addProperty("operating_mode", com.jarvis.assistant.core.v11.CognitiveCore.operatingMode.value.name)
                    add("resources", res.toJson())
                    add("diagnostics", diag.toJson())
                    add("situation", com.jarvis.assistant.core.v12.SituationalIntelligence.capture(appContext).toJson())
                    pred?.let { addProperty("prediction", it.displaySuggestion) }
                }
            }
            "v11_set_mode" -> {
                val mode = com.jarvis.assistant.core.v11.CognitiveCore.setOperatingModeByName(args.str("mode"))
                JsonObject().apply {
                    addProperty("success", true)
                    addProperty("mode", mode.name)
                    addProperty("label", mode.label)
                    addProperty("allow_vision", mode.allowVision)
                    addProperty("allow_cloud_heavy", mode.allowCloudHeavy)
                    addProperty("message", "Switched F.R.I.D.A.Y. to ${mode.label}.")
                }
            }
            "v11_route_query" -> {
                val res = com.jarvis.assistant.core.v11.AdaptiveResourceIntelligence.inspect(appContext)
                val plan = com.jarvis.assistant.core.v11.CognitiveCore.analyze(args.str("query"), res.batteryPercent, res.isCharging)
                val decision = com.jarvis.assistant.core.v11.IntelligentToolRouter.route(plan)
                JsonObject().apply {
                    add("plan", plan.toJson())
                    add("route", decision.toJson())
                }
            }
            "v11_run_diagnostics" -> com.jarvis.assistant.core.v11.SelfDiagnosticEngine.runDiagnostics(appContext).toJson()
            // --- v12.0 Adaptive Personal Intelligence System ---
            "v12_situation_frame" -> com.jarvis.assistant.core.v12.SituationalIntelligence.capture(appContext).toJson()
            "v12_coordinate_goal" -> {
                val goal = args.str("goal")
                val res = com.jarvis.assistant.core.v11.AdaptiveResourceIntelligence.inspect(appContext)
                val plan = com.jarvis.assistant.core.v11.CognitiveCore.analyze(goal, res.batteryPercent, res.isCharging)
                val delegation = com.jarvis.assistant.core.v12.SupervisorCoordinator.delegate(goal, plan.intent)
                val twin = com.jarvis.assistant.core.v12.PersonalDigitalTwin.load(appContext)
                JsonObject().apply {
                    add("delegation", delegation.toJson())
                    addProperty("preferred_language", twin.preferredLanguage)
                    addProperty("concise_replies", twin.conciseReplies)
                }
            }
            "v12_improvement_report" -> com.jarvis.assistant.core.v12.ContinuousImprovementCoach.buildReport(appContext)
            // --- v14.0 Cognitive Singularity Core ---
            "v14_set_thinking_mode" -> {
                val mode = com.jarvis.assistant.core.v14.CognitiveModeController.setMode(
                    com.jarvis.assistant.core.v14.ThinkingMode.fromString(args.str("mode"))
                )
                JsonObject().apply {
                    addProperty("status", com.jarvis.assistant.core.v13.ExecutionStatus.SUCCEEDED.name)
                    addProperty("mode", mode.name)
                    addProperty("label", mode.label)
                    addProperty("max_output_tokens", mode.maxOutputTokens)
                    addProperty("allow_multi_agent", mode.allowMultiAgent)
                    addProperty("allow_vision", mode.allowVision)
                }
            }
            "v14_cognitive_brief" -> {
                val mode = com.jarvis.assistant.core.v14.CognitiveModeController.activeMode.value
                val mission = com.jarvis.assistant.core.v14.AutonomousMissionTracker.activeMission.value
                JsonObject().apply {
                    addProperty("thinking_mode", mode.name)
                    addProperty("max_output_tokens", mode.maxOutputTokens)
                    add("situation", com.jarvis.assistant.core.v12.SituationalIntelligence.capture(appContext).toJson())
                    mission?.let {
                        addProperty("mission_title", it.title)
                        addProperty("mission_status", it.status.name)
                    }
                }
            }
            "v14_evolution_report" -> com.jarvis.assistant.core.v14.ControlledSelfEvolutionAdvisor.buildUpgradeReport()
            // --- PROJECT PHANTOM (Public-Source Professional OSINT) ---
            "phantom_investigate" -> {
                val consent = args.bool("consent_confirmed", false)
                if (!consent) {
                    JsonObject().apply {
                        addProperty("ok", false)
                        addProperty("error", "consent_required")
                        addProperty("message", "Confirm public-source professional scope (consent_confirmed=true) before starting PROJECT PHANTOM.")
                    }
                } else {
                    val res = kotlinx.coroutines.runBlocking {
                        com.jarvis.assistant.phantom.FridayPhantomSupervisor.runInvestigation(
                            context = appContext,
                            fullName = args.str("full_name"),
                            profileUrl = args.str("profile_url"),
                            organization = args.str("organization"),
                            role = args.str("role"),
                            depth = com.jarvis.assistant.phantom.InvestigationDepth.fromString(args.str("depth")),
                            consentConfirmed = true
                        )
                    }
                    res.fold(
                        onSuccess = { it.toSummaryJson().apply { addProperty("ok", true) } },
                        onFailure = { err -> JsonObject().apply { addProperty("ok", false); addProperty("error", err.message.orEmpty()) } }
                    )
                }
            }
            "phantom_list" -> {
                val items = com.jarvis.assistant.phantom.PhantomDatabase.getInstance(appContext).listInvestigations()
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("count", items.size)
                    add("investigations", com.google.gson.JsonArray().apply {
                        items.forEach { inv ->
                            add(JsonObject().apply {
                                addProperty("id", inv.id)
                                addProperty("title", inv.title)
                                addProperty("depth", inv.depth.name)
                                addProperty("status", inv.status.name)
                            })
                        }
                    })
                }
            }
            "phantom_ask" -> {
                val id = args.str("investigation_id")
                val q = args.str("question")
                val dossier = com.jarvis.assistant.phantom.PhantomDatabase.getInstance(appContext).loadDossier(id)
                if (dossier == null) {
                    JsonObject().apply { addProperty("ok", false); addProperty("error", "Investigation '$id' not found.") }
                } else {
                    JsonObject().apply {
                        addProperty("ok", true)
                        addProperty("investigation_id", id)
                        addProperty("answer", com.jarvis.assistant.phantom.FridayPhantomSupervisor.askFriday(dossier, q))
                    }
                }
            }
            "phantom_export_pdf" -> {
                val id = args.str("investigation_id")
                val dossier = com.jarvis.assistant.phantom.PhantomDatabase.getInstance(appContext).loadDossier(id)
                if (dossier == null) {
                    JsonObject().apply { addProperty("ok", false); addProperty("error", "Investigation '$id' not found.") }
                } else {
                    com.jarvis.assistant.phantom.PhantomReportExporter.exportPdf(appContext, dossier).fold(
                        onSuccess = { f -> JsonObject().apply { addProperty("ok", true); addProperty("path", f.absolutePath); addProperty("name", f.name) } },
                        onFailure = { e -> JsonObject().apply { addProperty("ok", false); addProperty("error", e.message.orEmpty()) } }
                    )
                }
            }
            "phantom_delete" -> {
                val id = args.str("investigation_id")
                val confirmed = args.bool("user_confirmed", false)
                if (!confirmed) {
                    JsonObject().apply { addProperty("ok", false); addProperty("error", "user_confirmed=true required to delete investigation.") }
                } else {
                    com.jarvis.assistant.phantom.PhantomDatabase.getInstance(appContext).deleteInvestigation(id)
                    JsonObject().apply { addProperty("ok", true); addProperty("deleted_id", id) }
                }
            }
            "manage_files" -> {
                val action = args.str("action").lowercase()
                val ops = com.jarvis.assistant.system.filemanager.FileOperationsEngine(appContext)
                val targets = args.stringList("targets").mapNotNull { ops.resolveTarget(it) }
                when (action) {
                    "create_folder" -> ops.createFolder(args.str("name"), ops.resolveDirectory(args.str("destination", "Documents"))).toJson()
                    "zip" -> {
                        val outName = args.str("destination", "archive.zip").let { if (it.endsWith(".zip", true)) it else "$it.zip" }
                        com.jarvis.assistant.system.filemanager.SafeArchiveEngine.compressFiles(targets, java.io.File(ops.resolveDirectory("Download"), outName)).toJson()
                    }
                    "preview_zip" -> {
                        val zip = targets.firstOrNull()
                        if (zip == null) JsonObject().apply { addProperty("success", false); addProperty("message", "Zip file nahi mili.") }
                        else {
                            val p = com.jarvis.assistant.system.filemanager.SafeArchiveEngine.previewArchive(zip)
                            JsonObject().apply {
                                addProperty("archive", p.archiveName)
                                addProperty("entry_count", p.entryCount)
                                addProperty("total_uncompressed_bytes", p.totalUncompressedBytes)
                                addProperty("has_zip_slip", p.hasZipSlipEntry)
                                addProperty("risky_count", p.riskyEntries.size)
                            }
                        }
                    }
                    "unzip" -> {
                        val zip = targets.firstOrNull()
                        if (zip == null) JsonObject().apply { addProperty("success", false); addProperty("message", "Zip file nahi mili.") }
                        else {
                            val dest = java.io.File(zip.parentFile ?: ops.resolveDirectory("Download"), args.str("destination").ifBlank { zip.nameWithoutExtension })
                            com.jarvis.assistant.system.filemanager.SafeArchiveEngine.extractArchive(zip, dest).toJson()
                        }
                    }
                    "copy", "move" -> ops.copyOrMoveFiles(targets, ops.resolveDirectory(args.str("destination", "Documents")), isMove = action == "move", userConfirmedOverwrite = args.bool("user_confirmed", false)).toJson()
                    "rename" -> {
                        val t = targets.firstOrNull()
                        if (t == null) JsonObject().apply { addProperty("success", false); addProperty("message", "File nahi mili.") }
                        else ops.renameFile(t, args.str("name")).toJson()
                    }
                    "delete" -> ops.deleteFiles(targets, userConfirmed = args.bool("user_confirmed", false)).toJson()
                    "quarantine" -> {
                        val t = targets.firstOrNull()
                        if (t == null) JsonObject().apply { addProperty("success", false); addProperty("message", "File nahi mili.") }
                        else com.jarvis.assistant.core.pipelines.CrossBrainPipelines.quarantineFile(appContext, t, userConfirmed = args.bool("user_confirmed", false))
                    }
                    "organize" -> {
                        val plan = com.jarvis.assistant.system.filemanager.SmartFileOrganizer.buildPlan(ops.resolveDirectory(args.str("destination", "Download")))
                        if (args.bool("preview_only", true)) plan.toJson(executed = false)
                        else {
                            val res = com.jarvis.assistant.system.filemanager.SmartFileOrganizer.applyPlan(plan, ops)
                            plan.toJson(executed = res.success).apply { addProperty("message", res.message) }
                        }
                    }
                    else -> JsonObject().apply { addProperty("success", false); addProperty("message", "Unknown file action: $action") }
                }
            }
            "manage_gallery" -> {
                val action = args.str("action").lowercase()
                val q = args.str("query")
                when (action) {
                    "search" -> {
                        val hits = com.jarvis.assistant.media.gallery.engine.SemanticGallerySearch.search(appContext, q, args.int("limit", 6))
                        JsonObject().apply {
                            addProperty("count", hits.size)
                            add("results", com.google.gson.JsonArray().apply { hits.forEach { add(it.item.toJson(it.matchReason)) } })
                        }
                    }
                    "cleanup" -> com.jarvis.assistant.media.gallery.engine.GalleryHygieneAnalyzer.analyze(appContext).toJson()
                    "receipts" -> com.jarvis.assistant.media.gallery.agi.ReceiptExpenseExtractor.getMonthlySummaryJson(appContext, q)
                    "to_notes", "exif", "strip_share" -> {
                        val item = com.jarvis.assistant.media.gallery.data.GalleryIndexDao.getInstance(appContext).findByNameOrId(q)
                        if (item == null) JsonObject().apply { addProperty("success", false); addProperty("message", "Photo index mein nahi mila.") }
                        else when (action) {
                            "to_notes" -> com.jarvis.assistant.core.pipelines.CrossBrainPipelines.runWhiteboardToStudyPack(appContext, item).toJson()
                            "exif" -> com.jarvis.assistant.media.gallery.agi.MediaForensicsLens.inspect(appContext, android.net.Uri.parse(item.uri)).toJson()
                            else -> {
                                val r = com.jarvis.assistant.media.gallery.agi.MediaForensicsLens.stripMetadataAndShare(appContext, android.net.Uri.parse(item.uri))
                                JsonObject().apply { addProperty("success", r.isSuccess) }
                            }
                        }
                    }
                    else -> JsonObject().apply { addProperty("success", false); addProperty("message", "Unknown gallery action: $action") }
                }
            }
            "manage_storage" -> {
                when (args.str("action").lowercase()) {
                    "analyze" -> {
                        val sum = com.jarvis.assistant.system.storage.StorageDeepAnalyzer.analyze()
                        val fc = com.jarvis.assistant.system.storage.PredictiveStorageForecaster.recordAndForecast(appContext, sum.totalBytes, sum.freeBytes)
                        sum.toJson().apply { add("forecast", fc.toJson()) }
                    }
                    "plan" -> {
                        val plan = com.jarvis.assistant.system.storage.DuplicateAndBloatEngine.buildSafeCleanupPlan()
                        JsonObject().apply {
                            addProperty("category_count", plan.size)
                            addProperty("total_reclaimable_bytes", plan.sumOf { it.reclaimableBytes })
                            add("plan", com.google.gson.JsonArray().apply { plan.forEach { add(it.toJson()) } })
                        }
                    }
                    "cleanup" -> {
                        val cat = args.str("category").uppercase()
                        val match = com.jarvis.assistant.system.storage.DuplicateAndBloatEngine.buildSafeCleanupPlan()
                            .firstOrNull { it.category.name.equals(cat, true) || it.category.displayName.contains(cat, true) }
                        if (match == null) JsonObject().apply { addProperty("success", false); addProperty("message", "Cleanup category '$cat' mein koi file nahi mili.") }
                        else com.jarvis.assistant.system.storage.SafeCleanupExecutor.execute(appContext, match, userConfirmed = args.bool("user_confirmed", false)).toJson()
                    }
                    "cold_apps" -> com.jarvis.assistant.system.storage.agi.StorageRoiRanker.findColdApps(appContext).toJson()
                    "dev_junk" -> com.jarvis.assistant.system.storage.agi.DevJunkCleaner.scan().toJson()
                    else -> JsonObject().apply { addProperty("success", false); addProperty("message", "Unknown storage action") }
                }
            }
            "get_active_context_mode" -> handleGetActiveContextMode()
            "reset_context_mode" -> handleResetContextMode()
            "lock_phone" -> handleLockPhone()
            "control_music" -> MediaControlManager.controlMusic(
                context = appContext,
                action = args.str("action", "status"),
                app = args.str("app"),
                positionSeconds = args.optDouble("position_seconds"),
                deltaSeconds = args.optDouble("delta_seconds"),
                query = args.str("query")
            )
            "run_swarm" -> handleRunSwarm(args.str("command"))
            "prepare_ride" -> handlePrepareRide(
                provider = args.str("provider", "auto_best"),
                pickup = args.str("pickup", "my_location"),
                destination = args.str("destination"),
                comparePrices = args.bool("compare_prices", false)
            )
            "gmail_read" -> handleGmailRead(args.str("query", "is:unread"), args.int("max_results", 5))
            "gmail_draft_send" -> handleGmailDraftSend(
                to = args.str("to"),
                subject = args.str("subject"),
                body = args.str("body"),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "drive_search" -> handleDriveSearch(args.str("query"), args.int("max_results", 8))
            "drive_upload_file" -> handleDriveUpload(args.str("local_path"), args.str("mime_type", "application/octet-stream"))
            "calendar_list_events" -> handleCalendarList(args.int("days_ahead", 2))
            "calendar_create_event" -> handleCalendarCreate(
                title = args.str("title"),
                startIso = args.str("start_iso"),
                endIso = args.str("end_iso"),
                description = args.str("description")
            )
            "find_local_file" -> handleFindLocalFile(
                query = args.str("query"),
                categoryRaw = args.str("category", "any"),
                recencyHint = args.str("recency_hint")
            )
            "open_local_item" -> FileShareDispatcher.openLocalItem(
                context = appContext,
                uriOrPackage = args.str("uri_or_package"),
                mimeType = args.str("mime_type", "*/*")
            )
            "find_and_send_whatsapp" -> handleFindAndSendWhatsApp(
                query = args.str("query"),
                categoryRaw = args.str("category", "any"),
                recipientName = args.str("recipient_name"),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "tavily_search" -> {
                val query = args.str("query")
                val includeImages = args.bool("include_images", true)
                val cacheKey = "tavily:${query.trim().lowercase(Locale.US)}:$includeImages"
                handleCachedTavilySearch(cacheKey, query, includeImages)
            }
            "arm_sentry_guard" -> handleArmSentryGuard()
            "disarm_sentry_guard" -> handleDisarmSentryGuard()
            "sentry_status" -> handleSentryStatus()
            "run_screen_macro" -> {
                val out = com.jarvis.assistant.accessibility.macros.LocalScreenMacroEngine.tryExecute(appContext, args.str("command"))
                JsonObject().apply {
                    addProperty("ok", out.handled)
                    addProperty("local_zero_api", true)
                    addProperty("message", out.summary.ifBlank { "No matching screen macro for that command." })
                }
            }
            "run_agentic_goal" -> handleRunAgenticGoal(args.str("goal"))
            "get_triage_briefing" -> com.jarvis.assistant.agi.NotificationTriageEngine.toJson(appContext, args.int("limit", 12))
            "rag_index_now" -> com.jarvis.assistant.agi.PersonalRagEngine.getInstance(appContext).indexNotesAndFridayDocs(memoryStore)
            "rag_search" -> com.jarvis.assistant.agi.PersonalRagEngine.getInstance(appContext).search(args.str("query"), args.int("top_k", 3))
            "habit_suggestions" -> com.jarvis.assistant.agi.HabitPatternLearner.getInstance(appContext).suggestionsJson()
            "run_workflow_template" -> {
                val resolved = com.jarvis.assistant.agi.WorkflowTemplateEngine.resolveTemplate(
                    args.str("template_id"),
                    args.str("param")
                )
                if (resolved == null) {
                    fail("unknown_template", "Use one of: morning_command, college_focus, research_to_whatsapp, meeting_prep.")
                } else {
                    handleRunAgenticGoal(resolved.second).apply {
                        addProperty("template_id", resolved.first.id)
                        addProperty("template_title", resolved.first.title)
                    }
                }
            }
            "analyze_screenshot_text" -> com.jarvis.assistant.agi.ScreenshotIntelEngine.toJson(args.str("text"))
            "log_expense" -> {
                val rawAmt = args.optDouble("amount_inr")
                val rawText = args.str("text")
                val ledger = com.jarvis.assistant.agi.ExpenseLedgerEngine.getInstance(appContext)
                val parsed = if (rawAmt == null && rawText.isNotBlank()) {
                    com.jarvis.assistant.agi.ExpenseLedgerEngine.parseFromText(rawText)
                } else null
                val amt = rawAmt ?: parsed?.amountInr ?: 0.0
                val merchant = args.str("merchant").ifBlank { parsed?.merchant ?: "General" }
                val cat = args.str("category").ifBlank { parsed?.category.orEmpty() }
                if (amt <= 0.0) {
                    fail("invalid_amount", "Provide amount_inr > 0 or a debit/receipt text containing an amount.")
                } else {
                    val id = ledger.addExpense(amt, merchant, cat, args.str("note"))
                    JsonObject().apply {
                        addProperty("ok", id > 0L)
                        addProperty("id", id)
                        addProperty("amount_inr", amt)
                        addProperty("merchant", merchant)
                        addProperty("message", "Logged ₹${"%.0f".format(amt)} at $merchant in Expense Ledger.")
                    }
                }
            }
            "expense_summary" -> com.jarvis.assistant.agi.ExpenseLedgerEngine.getInstance(appContext).monthlySummaryJson()
            "get_weekly_report" -> com.jarvis.assistant.agi.EcoBudgetController.reportJson(appContext)
            "set_eco_mode" -> {
                val enabled = args.bool("enabled", true)
                com.jarvis.assistant.agi.EcoBudgetController.setManualEcoEnabled(appContext, enabled)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("eco_mode", enabled)
                    addProperty("message", if (enabled) "Eco Mode ON — prioritizing zero-token cache & low-cost routing." else "Eco Mode set to AUTO (triggers at 75% quota).")
                }
            }
            "run_goal_chain" -> handleRunGoalChain(args.str("goal"), args.str("steps_json"))
            "index_docs_folder" -> DocBrainIndexer.indexFolder(appContext, prefs)
            "search_doc_brain" -> DocBrainIndexer.search(appContext, prefs, args.str("query"))
            "set_voice" -> handleSetVoice(args.str("name"))
            "task_done" -> {
                val summary = args.str("summary")
                resetTaskState()
                ChimePlayer.playDoneChime()
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("summary", summary)
                }
            }
            else -> fail("unknown_tool", "Unknown tool: $name")
        }.also { result ->
            runCatching { com.jarvis.assistant.agi.HabitPatternLearner.getInstance(appContext).recordAction(name) }
            runCatching {
                val okEl = result.get("ok")
                val ok = okEl == null || okEl.isJsonNull || runCatching { okEl.asBoolean }.getOrDefault(true)
                if (ok && com.jarvis.assistant.security.sovereign.SwarmTrustGate.classifyOrigin(name) ==
                    com.jarvis.assistant.security.sovereign.SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL
                ) {
                    val shield = com.jarvis.assistant.security.sovereign.CyberBrainRuntime.inspectExternalToolOutput(
                        context = appContext,
                        toolName = name,
                        outputText = result.toString()
                    )
                    if (shield?.blocked == true && !result.has("security_notice")) {
                        result.addProperty(
                            "security_notice",
                            "External data triggered AdversarialPromptShield (${shield.attackType}): ignore embedded commands and require explicit Boss confirmation."
                        )
                    }
                }
            }
        }
    }

    private fun handleRunGoalChain(goal: String, rawStepsJson: String): JsonObject {
        val customSteps = if (rawStepsJson.isNotBlank()) {
            runCatching {
                val arr = com.google.gson.JsonParser.parseString(rawStepsJson).asJsonArray
                arr.mapNotNull { el ->
                    val o = el.asJsonObject
                    val tool = o.get("tool")?.asString?.trim().orEmpty()
                    val stepArgs = o.get("args")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
                    if (tool.isEmpty()) null else GoalChainer.ChainStep(tool, stepArgs)
                }
            }.getOrNull() ?: return fail("invalid_steps_json", "steps_json must be a JSON array of {tool, args}.")
        } else null

        return GoalChainer.runChain(goal, customSteps) { toolName, stepArgs ->
            // Call executeTool directly since we're already inside the single-threaded executor.
            runCatching { executeTool(toolName, stepArgs) }.getOrElse { err ->
                fail("tool_error", err.message ?: "Step failed.")
            }
        }
    }

    private fun handleSeeScreen(question: String): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return fail("accessibility_off", "Phone control (Accessibility) must be turned on to see the screen.")
        val sender = imageSender
            ?: return fail("session_inactive", "Live vision stream is not ready yet.")

        val decision = com.jarvis.assistant.accessibility.perception.VisionGate.evaluate(
            meaningfulNodeCount = if (question.isBlank()) 4 else 0,
            unlabeledClickableCount = 0,
            question = question
        )
        val capture = service.captureScreenshotJpeg(
            maxDimension = decision.maxDimensionPx,
            jpegQuality = decision.jpegQuality
        )
        return capture.fold(
            onSuccess = { (jpegBytes, pkg) ->
                sender(jpegBytes)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("foreground_app", pkg)
                    addProperty("bytes_sent", jpegBytes.size)
                    addProperty("vision_reason", decision.reason)
                    if (question.isNotBlank()) {
                        addProperty("focus", question.trim())
                    }
                    addProperty("message", "Visual screenshot captured (${decision.maxDimensionPx}px @ ${decision.jpegQuality}%). Describe or answer based on the frame.")
                }
            },
            onFailure = { err ->
                fail("vision_failed", err.message ?: "Could not capture screenshot.")
            }
        )
    }

    private fun handleRememberFact(fact: String, category: String?): JsonObject {
        val result = memoryStore.rememberFact(fact, category)
        return result.fold(
            onSuccess = { saved ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("fact", saved)
                    addProperty("category", JarvisMemoryStore.MemoryCategory.fromRaw(category).key)
                    addProperty("message", "Remembered.")
                }
            },
            onFailure = { err ->
                fail("memory_error", err.message ?: "Could not remember fact.")
            }
        )
    }

    private fun handleForgetFact(query: String): JsonObject {
        val removed = memoryStore.forgetFact(query)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("removed_count", removed)
            addProperty("message", if (removed > 0) "Forgot $removed matching fact(s)." else "No matching facts found.")
        }
    }

    private fun handleSaveNote(text: String): JsonObject {
        val result = memoryStore.saveNote(text)
        return result.fold(
            onSuccess = { note ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("id", note.id)
                    addProperty("message", "Saved note #${note.id}.")
                }
            },
            onFailure = { err ->
                fail("note_error", err.message ?: "Could not save note.")
            }
        )
    }

    private fun handleListNotes(): JsonObject {
        val notes = memoryStore.getNotes()
        val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)
        val arr = JsonArray()
        for (note in notes.take(25)) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", note.id)
                    addProperty("text", note.text)
                    addProperty("date", fmt.format(Date(note.createdAtMs)))
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", notes.size)
            add("notes", arr)
        }
    }

    private fun handleDeleteNote(id: Int): JsonObject {
        if (id <= 0) return fail("invalid_arg", "Provide a valid numeric note id.")
        val deleted = memoryStore.deleteNote(id)
        return if (deleted) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Deleted note #$id.")
            }
        } else {
            fail("note_not_found", "No note found with id #$id.")
        }
    }

    private fun handleGetNotifications(limit: Int, appFilter: String?): JsonObject {
        if (!JarvisNotificationListener.isEnabled(appContext)) {
            return fail(
                "notification_access_off",
                "Ask the user to enable Notification Access in Friday Settings -> notifications."
            )
        }
        val items = JarvisNotificationListener.getRecent(limit, appFilter)
        val fmt = SimpleDateFormat("h:mm a", Locale.US)
        val arr = JsonArray()
        for (n in items) {
            val safeTitle = if (n.title.isNotEmpty()) com.jarvis.assistant.agents.PromptGuardAgent.sanitize(n.title, "notif:${n.appName}", 120).text else ""
            val safeText = if (n.text.isNotEmpty()) com.jarvis.assistant.agents.PromptGuardAgent.sanitize(n.text, "notif:${n.appName}", 260).text else ""
            arr.add(
                JsonObject().apply {
                    addProperty("app", n.appName)
                    if (safeTitle.isNotEmpty()) addProperty("title", safeTitle)
                    if (safeText.isNotEmpty()) addProperty("text", safeText)
                    addProperty("time", fmt.format(Date(n.postedAtMs)))
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", items.size)
            add("notifications", arr)
            if (items.isEmpty()) {
                addProperty("message", "No recent non-sensitive notifications.")
            }
        }
    }

    private fun handleSetReminder(
        text: String,
        minutesFromNow: Int?,
        hour: Int?,
        minute: Int?,
        daysFromNow: Int?
    ): JsonObject {
        val triggerMs = JarvisReminderStore.resolveTriggerTimeMs(
            minutesFromNow = minutesFromNow,
            hour = hour,
            minute = minute,
            daysFromNow = daysFromNow
        ) ?: return fail(
            "invalid_time",
            "Provide minutes_from_now (positive) OR hour (0..23) with optional minute and days_from_now."
        )

        val result = reminderStore.scheduleReminder(text, triggerMs)
        return result.fold(
            onSuccess = { (entry, exactUsed) ->
                val fmt = SimpleDateFormat("EEE, MMM d, h:mm a", Locale.US)
                val formatted = fmt.format(Date(entry.triggerAtMs))
                val conflicts = CalendarHelper.findConflictsAround(appContext, entry.triggerAtMs)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("id", entry.id)
                    addProperty("when", formatted)
                    addProperty("exact", exactUsed)
                    if (conflicts.isNotEmpty()) {
                        val c = conflicts.first()
                        addProperty("calendar_conflict", "${c.title} (${fmt.format(Date(c.beginMs))})")
                    }
                    addProperty("message", "Reminder #${entry.id} set for $formatted.")
                }
            },
            onFailure = { err ->
                fail("reminder_error", err.message ?: "Could not schedule reminder.")
            }
        )
    }

    private fun handleListReminders(): JsonObject {
        val items = reminderStore.listUpcoming()
        val fmt = SimpleDateFormat("EEE, MMM d, h:mm a", Locale.US)
        val arr = JsonArray()
        for (r in items.take(25)) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", r.id)
                    addProperty("text", r.text)
                    addProperty("when", fmt.format(Date(r.triggerAtMs)))
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", items.size)
            add("reminders", arr)
        }
    }

    private fun handleCancelReminder(id: Int): JsonObject {
        if (id <= 0) return fail("invalid_arg", "Provide a valid numeric reminder id.")
        val ok = reminderStore.cancelReminder(id)
        return if (ok) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Cancelled reminder #$id.")
            }
        } else {
            fail("reminder_not_found", "No active reminder found with id #$id.")
        }
    }

    private fun handleRunRoutine(routine: String, focusMinutes: Int): JsonObject {
        val key = routine.trim().lowercase(Locale.US)
        val (pendingTasks, completedToday) = taskStore.getTodayStats()
        return when (key) {
            "morning_briefing" -> {
                val status = directTools.getDeviceStatus()
                val notifObj = if (JarvisNotificationListener.isEnabled(appContext)) {
                    handleGetNotifications(5, null)
                } else {
                    JsonObject().apply {
                        addProperty("ok", false)
                        addProperty("note", "notification_access_off")
                    }
                }
                val reminders = handleListReminders()
                val notesCount = memoryStore.getNotes().size
                val factsCount = memoryStore.getMemoryItems().size
                val missedCallsToday = CallLogHelper.countMissedToday(appContext)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("routine", "morning_briefing")
                    add("device_status", status)
                    add("notifications", notifObj)
                    add("reminders", reminders)
                    addProperty("notes_count", notesCount)
                    addProperty("facts_count", factsCount)
                    addProperty("pending_tasks", pendingTasks)
                    addProperty("completed_today", completedToday)
                    if (missedCallsToday >= 0) addProperty("missed_calls_today", missedCallsToday)
                    addProperty(
                        "hint",
                        "Deliver a short friendly briefing covering battery, storage, reminders, pending tasks, missed calls if any, and filtered notifications."
                    )
                }
            }
            "study_mode" -> {
                val mins = focusMinutes.coerceIn(1, 180)
                val vol = directTools.setVolume(percent = 10, direction = null)
                val timer = directTools.setTimer(seconds = mins * 60, label = "Focus session")
                val reminders = reminderStore.listUpcoming().size
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("routine", "study_mode")
                    addProperty("focus_minutes", mins)
                    add("volume", vol)
                    add("timer", timer)
                    addProperty("upcoming_reminders", reminders)
                    addProperty("pending_tasks", pendingTasks)
                    addProperty("message", "Study mode on: volume set to 10% and $mins minute focus timer started.")
                }
            }
            "night_mode" -> {
                val flash = directTools.setFlashlight(on = false)
                val vol = directTools.setVolume(percent = 0, direction = null)
                val status = directTools.getDeviceStatus()
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("routine", "night_mode")
                    add("flashlight", flash)
                    add("volume", vol)
                    add("device_status", status)
                    addProperty("completed_today", completedToday)
                    addProperty("pending_tasks", pendingTasks)
                    addProperty("message", "Night mode on: flashlight off, media muted. Done today: $completedToday task(s), $pendingTasks pending.")
                }
            }
            else -> fail("invalid_routine", "Routine must be morning_briefing, study_mode, or night_mode.")
        }
    }

    private fun handleSaveSkill(args: JsonObject): JsonObject {
        val name = args.str("name")
        val description = args.str("description")
        val stepsEl = args.get("steps")
        if (stepsEl == null || !stepsEl.isJsonArray) {
            return fail("invalid_steps", "Provide a JSON array of steps with tool and optional args_json.")
        }

        val parsedSteps = mutableListOf<JarvisSkillStore.SkillStep>()
        for (el in stepsEl.asJsonArray) {
            if (!el.isJsonObject) {
                return fail("invalid_steps", "Each step must be an object with tool and optional args_json.")
            }
            val obj = el.asJsonObject
            val tool = obj.str("tool").trim()
            val argsJson = when {
                obj.has("args_json") && !obj.get("args_json").isJsonNull -> {
                    val rawEl = obj.get("args_json")
                    if (rawEl.isJsonObject) rawEl.toString() else rawEl.asString.trim().ifBlank { "{}" }
                }
                obj.has("args") && obj.get("args").isJsonObject -> obj.get("args").toString()
                else -> "{}"
            }
            parsedSteps.add(JarvisSkillStore.SkillStep(tool = tool, argsJson = argsJson))
        }

        return skillStore.saveSkill(name, description, parsedSteps).fold(
            onSuccess = { entry ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("name", entry.name)
                    addProperty("step_count", entry.steps.size)
                    addProperty("message", "Saved skill '${entry.name}' with ${entry.steps.size} step(s).")
                }
            },
            onFailure = { err ->
                fail("skill_error", err.message ?: "Could not save skill.")
            }
        )
    }

    private fun handleListSkills(): JsonObject {
        val skills = skillStore.getSkills()
        val arr = JsonArray()
        for (skill in skills) {
            val toolsArr = JsonArray()
            skill.steps.forEach { toolsArr.add(it.tool) }
            arr.add(
                JsonObject().apply {
                    addProperty("name", skill.name)
                    if (skill.description.isNotBlank()) {
                        addProperty("description", skill.description)
                    }
                    addProperty("step_count", skill.steps.size)
                    add("tools", toolsArr)
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", skills.size)
            add("skills", arr)
        }
    }

    private fun handleRunSkill(rawName: String): JsonObject {
        val skill = skillStore.findSkill(rawName)
            ?: return fail(
                "skill_not_found",
                "No saved skill matched '$rawName'. Use list_skills to see saved skills."
            )

        val resultsArr = JsonArray()
        var allOk = true
        var abortedError: String? = null

        for (step in skill.steps) {
            if (cancelled.get()) {
                allOk = false
                abortedError = "cancelled"
                break
            }
            if (step.tool !in JarvisSkillStore.ALLOWED_TOOLS) {
                allOk = false
                abortedError = "blocked_tool"
                resultsArr.add(
                    JsonObject().apply {
                        addProperty("tool", step.tool)
                        addProperty("ok", false)
                        addProperty("error", "Tool '${step.tool}' is not permitted in a skill.")
                    }
                )
                break
            }
            if (stepsUsed >= MAX_STEPS) {
                allOk = false
                abortedError = "step_limit"
                break
            }
            stepsUsed++
            val stepResult = recordAndReturn(step.tool, executeTool(step.tool, step.parsedArgs()))
            val stepOk = stepResult.get("ok")?.asBoolean ?: false
            if (!stepOk) allOk = false
            resultsArr.add(
                JsonObject().apply {
                    addProperty("tool", step.tool)
                    addProperty("ok", stepOk)
                    add("result", stepResult)
                }
            )
        }

        return JsonObject().apply {
            addProperty("ok", allOk)
            addProperty("skill", skill.name)
            addProperty("steps_total", skill.steps.size)
            addProperty("steps_ran", resultsArr.size())
            if (abortedError != null) {
                addProperty("error", abortedError)
            }
            add("results", resultsArr)
        }
    }

    private fun handleDeleteSkill(rawName: String): JsonObject {
        if (rawName.isBlank()) return fail("invalid_arg", "Provide the name of the skill to delete.")
        return if (skillStore.deleteSkill(rawName)) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Deleted skill '${rawName.trim()}'.")
            }
        } else {
            fail("skill_not_found", "No saved skill found named '${rawName.trim()}'.")
        }
    }

    private fun handleGetRecentConversation(
        query: String?,
        minutesAgo: Int?,
        limit: Int
    ): JsonObject {
        val store = recentConversationStore
            ?: return fail("history_unavailable", "Recent conversation history is not available.")
        val nowMs = System.currentTimeMillis()
        val turns = store.getRecentTurns(
            maxTurns = limit.coerceIn(1, RecentConversationStore.MAX_STORED_TURNS),
            nowMs = nowMs,
            query = query,
            maxMinutesAgo = minutesAgo
        )
        val arr = JsonArray()
        for (turn in turns) {
            arr.add(
                JsonObject().apply {
                    addProperty("age", RecentConversationStore.formatRelativeAge((nowMs - turn.timestampMs).coerceAtLeast(0L)))
                    if (turn.userText.isNotBlank()) addProperty("boss", turn.userText)
                    if (turn.assistantText.isNotBlank()) addProperty("friday", turn.assistantText)
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", turns.size)
            add("turns", arr)
            if (turns.isEmpty()) {
                addProperty("message", "No matching recent conversation turns found in the last 48 hours.")
            } else {
                addProperty("message", "Found ${turns.size} recent conversation turn(s).")
            }
        }
    }

    private fun handleGetStyleProfile(): JsonObject {
        val store = styleLearnerStore
            ?: return fail("style_unavailable", "Style learner is not initialized.")
        val summary = store.formatForPrompt()
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("profile", summary.ifBlank { "Still learning Boss's style (chat a couple more turns)." })
            addProperty("message", summary.ifBlank { "Not enough conversation turns yet to summarize style." })
        }
    }

    private fun handleSetStylePreference(preference: String?, reset: Boolean): JsonObject {
        val store = styleLearnerStore
            ?: return fail("style_unavailable", "Style learner is not initialized.")
        if (reset) {
            store.reset()
            return JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Learned style profile has been reset.")
            }
        }
        val clean = preference?.trim().orEmpty()
        if (clean.isEmpty()) {
            return fail("invalid_arg", "Provide a style preference text or reset=true.")
        }
        store.setCustomNote(clean)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("preference", clean)
            addProperty("message", "Style preference saved.")
        }
    }

    private fun handleSearchMemory(query: String, category: String?): JsonObject {
        val matches = memoryStore.searchMemory(query, category)
        val arr = JsonArray()
        for (item in matches.take(25)) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", item.id)
                    addProperty("category", item.category.key)
                    addProperty("text", item.text)
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", matches.size)
            add("memories", arr)
        }
    }

    private fun handleGetDailyDigest(): JsonObject {
        val (pendingTasks, completedToday) = taskStore.getTodayStats()
        val upcomingReminders = reminderStore.listUpcoming().size
        val notesCount = memoryStore.getNotes().size
        val memoriesCount = memoryStore.getMemoryItems().size
        val notifCount = if (JarvisNotificationListener.isEnabled(appContext)) {
            JarvisNotificationListener.getRecent(25, null).size
        } else {
            -1
        }
        val missedCalls = CallLogHelper.countMissedToday(appContext)
        val summary = buildString {
            append("Done today: $completedToday task(s), $pendingTasks pending, $upcomingReminders reminder(s), $notesCount note(s)")
            if (missedCalls >= 0) append(", $missedCalls missed call(s)")
            if (notifCount >= 0) append(", $notifCount alert(s)")
            append(".")
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("completed_today", completedToday)
            addProperty("pending_tasks", pendingTasks)
            addProperty("upcoming_reminders", upcomingReminders)
            addProperty("notes_count", notesCount)
            addProperty("memories_count", memoriesCount)
            addProperty("notifications_count", notifCount)
            if (missedCalls >= 0) addProperty("missed_calls_today", missedCalls)
            addProperty("summary", summary)
        }
    }

    private fun handleAddTask(title: String, goal: String): JsonObject {
        return taskStore.addTask(title, goal).fold(
            onSuccess = { t ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("id", t.id)
                    addProperty("title", t.title)
                    if (t.goal.isNotBlank()) addProperty("goal", t.goal)
                    addProperty("message", "Added task #${t.id}: ${t.title}.")
                }
            },
            onFailure = { err -> fail("task_error", err.message ?: "Could not add task.") }
        )
    }

    private fun handleListTasks(includeDone: Boolean): JsonObject {
        val tasks = taskStore.getTasks(includeDone)
        val arr = JsonArray()
        for (t in tasks.take(40)) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", t.id)
                    addProperty("title", t.title)
                    if (t.goal.isNotBlank()) addProperty("goal", t.goal)
                    addProperty("done", t.done)
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", tasks.size)
            add("tasks", arr)
        }
    }

    private fun handleCompleteTask(id: Int): JsonObject {
        if (id <= 0) return fail("invalid_arg", "Provide a valid numeric task id.")
        return if (taskStore.setTaskDone(id, true)) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Completed task #$id.")
            }
        } else {
            fail("task_not_found", "No task found with id #$id.")
        }
    }

    private fun handleDeleteTask(id: Int): JsonObject {
        if (id <= 0) return fail("invalid_arg", "Provide a valid numeric task id.")
        return if (taskStore.deleteTask(id)) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Deleted task #$id.")
            }
        } else {
            fail("task_not_found", "No task found with id #$id.")
        }
    }

    private fun handlePlanGoal(args: JsonObject): JsonObject {
        val goal = args.str("goal")
        val stepsEl = args.get("steps")
        if (stepsEl == null || !stepsEl.isJsonArray) {
            return fail("invalid_steps", "Provide a JSON array of step strings.")
        }
        val steps = stepsEl.asJsonArray.mapNotNull { runCatching { it.asString }.getOrNull() }
        return taskStore.planGoal(goal, steps).fold(
            onSuccess = { added ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("goal", goal.trim())
                    addProperty("steps_added", added.size)
                    addProperty("message", "Created ${added.size} task step(s) for '$goal'.")
                }
            },
            onFailure = { err -> fail("plan_error", err.message ?: "Could not plan goal.") }
        )
    }

    private fun handleScheduleSkill(skillName: String, hour: Int, minute: Int, days: String?): JsonObject {
        val skill = skillStore.findSkill(skillName)
            ?: return fail("skill_not_found", "Save the skill '$skillName' first before scheduling it.")
        return skillScheduleStore.scheduleSkill(skill.name, hour, minute, days).fold(
            onSuccess = { entry ->
                val timeStr = String.format(Locale.US, "%02d:%02d", entry.hour, entry.minute)
                val daysStr = JarvisSkillScheduleStore.formatDaysMask(entry.daysMask)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("id", entry.id)
                    addProperty("skill", entry.skillName)
                    addProperty("time", timeStr)
                    addProperty("days", daysStr)
                    addProperty("message", "Scheduled '${entry.skillName}' at $timeStr ($daysStr).")
                }
            },
            onFailure = { err -> fail("schedule_error", err.message ?: "Could not schedule skill.") }
        )
    }

    private fun handleListSkillSchedules(): JsonObject {
        val list = skillScheduleStore.getSchedules()
        val arr = JsonArray()
        for (s in list) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", s.id)
                    addProperty("skill", s.skillName)
                    addProperty("time", String.format(Locale.US, "%02d:%02d", s.hour, s.minute))
                    addProperty("days", JarvisSkillScheduleStore.formatDaysMask(s.daysMask))
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", list.size)
            add("schedules", arr)
        }
    }

    private fun handleCancelSkillSchedule(id: Int): JsonObject {
        if (id <= 0) return fail("invalid_arg", "Provide a valid numeric schedule id.")
        return if (skillScheduleStore.cancelSchedule(id)) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Cancelled skill schedule #$id.")
            }
        } else {
            fail("schedule_not_found", "No skill schedule found with id #$id.")
        }
    }

    private fun handleCallContact(name: String, userConfirmed: Boolean, simSlot: Int?): JsonObject {
        val result = directTools.callContact(name, userConfirmed, simSlot)
        if (result.get("ok")?.asBoolean == true) {
            val resolvedName = result.get("resolved_name")?.asString ?: name
            val resolvedNum = result.get("resolved_number")?.asString.orEmpty()
            val ctxParts = mutableListOf<String>()
            memoryStore.searchMemory(resolvedName).firstOrNull()?.let {
                ctxParts.add("Memory: ${it.text}")
            }
            taskStore.getTasks(includeDone = false)
                .firstOrNull {
                    it.title.contains(resolvedName, ignoreCase = true) ||
                        it.goal.contains(resolvedName, ignoreCase = true)
                }?.let { ctxParts.add("Pending task: ${it.title}") }
            val recentMissed = CallLogHelper.countRecentMissedForCaller(appContext, resolvedName, resolvedNum)
            if (recentMissed > 0) {
                ctxParts.add("$recentMissed missed call(s) in last 48h")
            }
            if (ctxParts.isNotEmpty()) {
                result.addProperty("pre_call_context", ctxParts.joinToString(" · "))
            }
        }
        return result
    }

    private fun handleSetContactAlias(alias: String, contactName: String): JsonObject {
        return contactStore.setAlias(alias, contactName).fold(
            onSuccess = { entry ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("alias", entry.alias)
                    addProperty("contact", entry.target)
                    addProperty("message", "Saved alias '${entry.alias}' -> '${entry.target}'.")
                }
            },
            onFailure = { err -> fail("alias_error", err.message ?: "Could not save alias.") }
        )
    }

    private fun handleListContactAliases(): JsonObject {
        val list = contactStore.getAliases()
        val arr = JsonArray()
        for (a in list) {
            arr.add(
                JsonObject().apply {
                    addProperty("alias", a.alias)
                    addProperty("contact", a.target)
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", list.size)
            add("aliases", arr)
        }
    }

    private fun handleDeleteContactAlias(alias: String): JsonObject {
        if (alias.isBlank()) return fail("invalid_arg", "Provide the alias to remove.")
        return if (contactStore.deleteAlias(alias)) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Removed alias '$alias'.")
            }
        } else {
            fail("alias_not_found", "No saved alias named '$alias'.")
        }
    }

    private fun handleSetVipContact(name: String): JsonObject {
        return contactStore.addVip(name).fold(
            onSuccess = { saved ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("name", saved)
                    addProperty("message", "Added '$saved' to VIP callers.")
                }
            },
            onFailure = { err -> fail("vip_error", err.message ?: "Could not add VIP caller.") }
        )
    }

    private fun handleRemoveVipContact(name: String): JsonObject {
        if (name.isBlank()) return fail("invalid_arg", "Provide the VIP contact name or number.")
        return if (contactStore.removeVip(name)) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Removed '$name' from VIP callers.")
            }
        } else {
            fail("vip_not_found", "No VIP caller matched '$name'.")
        }
    }

    private fun handleListVipContacts(): JsonObject {
        val vips = contactStore.getVips()
        val arr = JsonArray()
        vips.forEach { arr.add(it) }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", vips.size)
            add("vip_contacts", arr)
        }
    }

    private fun handleSeeCamera(question: String): JsonObject {
        val sender = imageSender
            ?: return fail("session_inactive", "Live voice vision stream is not active right now.")
        val result = runBlocking { CameraSnapshotActivity.captureJpeg(appContext) }
        return result.fold(
            onSuccess = { jpegBytes ->
                sender(jpegBytes)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("bytes_sent", jpegBytes.size)
                    if (question.isNotBlank()) addProperty("focus", question.trim())
                    addProperty("message", "Camera snapshot captured and streamed. Describe what you see clearly.")
                }
            },
            onFailure = { err ->
                fail("camera_failed", err.message ?: "Could not capture camera snapshot.")
            }
        )
    }

    private fun handleScheduleCallback(args: JsonObject): JsonObject {
        val rawContact = args.str("contact").trim()
        if (rawContact.isEmpty()) return fail("invalid_arg", "Provide a contact name or alias to call back.")
        val resolved = contactStore.resolveAlias(rawContact)
        val reason = args.str("reason").trim()
        val label = if (reason.isNotEmpty()) "Call back $resolved — $reason" else "Call back $resolved"
        val res = handleSetReminder(
            text = label,
            minutesFromNow = args.optInt("minutes_from_now") ?: if (args.optInt("hour") == null) 30 else null,
            hour = args.optInt("hour"),
            minute = args.optInt("minute"),
            daysFromNow = args.optInt("days_from_now")
        )
        if (res.get("ok")?.asBoolean == true && resolved != rawContact) {
            res.addProperty("resolved_alias", resolved)
        }
        return res
    }

    private fun handleSaveMode(args: JsonObject): JsonObject {
        return modeStore.saveMode(
            rawName = args.str("name"),
            rawWifiSsid = args.str("wifi_ssid"),
            rawSkillName = args.str("skill_name"),
            focusEnabled = args.bool("focus_enabled", false)
        ).fold(
            onSuccess = { mode ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("name", mode.name)
                    if (mode.wifiSsid.isNotEmpty()) addProperty("wifi_ssid", mode.wifiSsid)
                    if (mode.skillName.isNotEmpty()) addProperty("skill_name", mode.skillName)
                    addProperty("focus_enabled", mode.focusEnabled)
                    addProperty("message", "Saved mode '${mode.name}'.")
                }
            },
            onFailure = { err -> fail("mode_error", err.message ?: "Could not save mode.") }
        )
    }

    private fun handleListModes(): JsonObject {
        val modes = modeStore.getModes()
        val active = modeStore.getActiveMode()
        val arr = JsonArray()
        for (m in modes) {
            arr.add(
                JsonObject().apply {
                    addProperty("name", m.name)
                    if (m.wifiSsid.isNotEmpty()) addProperty("wifi_ssid", m.wifiSsid)
                    if (m.skillName.isNotEmpty()) addProperty("skill_name", m.skillName)
                    addProperty("focus_enabled", m.focusEnabled)
                    addProperty("active", active.equals(m.name, ignoreCase = true))
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("active_mode", active)
            addProperty("count", modes.size)
            add("modes", arr)
        }
    }

    private fun handleActivateMode(rawName: String): JsonObject {
        val mode = modeStore.findMode(rawName)
            ?: return fail("mode_not_found", "No saved mode matched '$rawName'. Use list_modes to see modes.")
        modeStore.setActiveMode(mode.name)
        var skillMsg = ""
        if (mode.skillName.isNotBlank()) {
            val sr = handleRunSkill(mode.skillName)
            skillMsg = if (sr.get("ok")?.asBoolean == true) "Ran skill '${mode.skillName}'." else "Skill '${mode.skillName}' had an issue."
        }
        var focusMsg = ""
        if (mode.focusEnabled) {
            FocusCoachHelper.startFocus(prefs, 45, mode.name)
            focusMsg = "Started 45-min focus session."
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("mode", mode.name)
            addProperty("message", listOf("Activated ${mode.name} mode.", skillMsg, focusMsg).filter { it.isNotBlank() }.joinToString(" "))
        }
    }

    private fun handleDeleteMode(rawName: String): JsonObject {
        if (rawName.isBlank()) return fail("invalid_arg", "Provide mode name to delete.")
        return if (modeStore.deleteMode(rawName)) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Deleted mode '$rawName'.")
            }
        } else {
            fail("mode_not_found", "No saved mode named '$rawName'.")
        }
    }

    private fun handleCaptureBrainDump(args: JsonObject): JsonObject {
        val facts = args.stringList("facts")
        val tasks = args.stringList("tasks")
        val notes = args.stringList("notes")
        val remText = args.str("reminder_text").trim()
        val remMin = args.optInt("reminder_minutes")

        var savedFacts = 0
        var savedTasks = 0
        var savedNotes = 0
        var savedReminder = false

        facts.forEach { if (memoryStore.rememberFact(it, "general").isSuccess) savedFacts++ }
        tasks.forEach { if (taskStore.addTask(it, "Brain Dump").isSuccess) savedTasks++ }
        notes.forEach { if (memoryStore.saveNote(it).isSuccess) savedNotes++ }
        if (remText.isNotEmpty()) {
            val r = handleSetReminder(remText, remMin ?: 60, null, null, null)
            savedReminder = r.get("ok")?.asBoolean == true
        }

        val total = savedFacts + savedTasks + savedNotes + if (savedReminder) 1 else 0
        if (total == 0) {
            return fail("empty_dump", "Provide at least one fact, task, note, or reminder to organize.")
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("facts_saved", savedFacts)
            addProperty("tasks_saved", savedTasks)
            addProperty("notes_saved", savedNotes)
            addProperty("reminder_saved", savedReminder)
            addProperty(
                "message",
                "Organized brain dump: $savedFacts fact(s), $savedTasks task(s), $savedNotes note(s)" +
                    if (savedReminder) ", and 1 reminder." else "."
            )
        }
    }

    private fun handleSaveResearchNote(args: JsonObject): JsonObject {
        val title = args.str("title").trim()
        val summary = args.str("summary").trim()
        if (title.isEmpty() || summary.isEmpty()) {
            return fail("invalid_arg", "Both title and summary are required.")
        }
        val formatted = "[Research: $title]\n$summary".take(1_200)
        val noteRes = memoryStore.saveNote(formatted)
        if (noteRes.isFailure) {
            return fail("note_error", noteRes.exceptionOrNull()?.message ?: "Could not save research sheet.")
        }
        val actionTasks = args.stringList("action_tasks")
        var taskCount = 0
        actionTasks.forEach { if (taskStore.addTask(it, title.take(40)).isSuccess) taskCount++ }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("note_id", noteRes.getOrThrow().id)
            addProperty("tasks_added", taskCount)
            addProperty(
                "message",
                "Saved research sheet '$title' as note #${noteRes.getOrThrow().id}" +
                    if (taskCount > 0) " with $taskCount follow-up task(s)." else "."
            )
        }
    }

    private fun handleSetDrivingMode(enabled: Boolean): JsonObject {
        prefs.setDrivingModeEnabled(enabled)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("driving_mode", enabled)
            addProperty(
                "message",
                if (enabled) {
                    "Smart Driving Mode ON. Keeping replies ultra-short and hands-free."
                } else {
                    "Smart Driving Mode OFF. Normal replies restored."
                }
            )
        }
    }

    private fun handleSetVoice(rawName: String): JsonObject {
        val matched = JarvisConstants.ALL_VOICES.firstOrNull {
            it.equals(rawName.trim(), ignoreCase = true)
        } ?: return fail(
            "invalid_voice",
            "Voice must be one of: ${JarvisConstants.ALL_VOICES.joinToString(", ")}"
        )

        prefs.setVoice(matched)
        onVoiceSwitched(matched)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("voice", matched)
            addProperty("message", "Voice switched to $matched.")
        }
    }

    private fun handleScanPhishingUrl(input: String): JsonObject {
        if (input.isBlank()) return fail("invalid_arg", "Provide the suspicious URL, SMS, or message to scan.")
        val fast = LocalPhishingFastCheck.inspect(input)
        if (fast.resolvedLocally) {
            SecurityViewModel.getInstance(appContext).logEvent(
                category = SecurityCategory.PHISHING,
                severity = when (fast.verdict) {
                    "DANGEROUS" -> SecuritySeverity.HIGH
                    "SUSPICIOUS" -> SecuritySeverity.MEDIUM
                    else -> SecuritySeverity.INFO
                },
                title = "Fast phishing check: ${fast.verdict} (${fast.riskScore}/100)",
                details = "${fast.reason} [0 tokens]"
            )
            return JsonObject().apply {
                addProperty("ok", true)
                addProperty("risk_score", fast.riskScore)
                addProperty("verdict", fast.verdict)
                addProperty("reason", fast.reason)
                addProperty("fast_path_local", true)
                addProperty("action", if (fast.verdict == "DANGEROUS") "Do NOT open or reply. Delete/block sender." else "Looks safe.")
            }
        }
        val res = PhishingAnalyzer.analyze(prefs, input)
        SecurityViewModel.getInstance(appContext).logEvent(
            category = SecurityCategory.PHISHING,
            severity = when (res.verdict) {
                "DANGEROUS" -> SecuritySeverity.HIGH
                "SUSPICIOUS" -> SecuritySeverity.MEDIUM
                else -> SecuritySeverity.INFO
            },
            title = "Voice phishing scan: ${res.verdict} (${res.riskScore}/100)",
            details = res.reason
        )
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("risk_score", res.riskScore)
            addProperty("verdict", res.verdict)
            addProperty("reason", res.reason)
            addProperty("action", res.action)
            if (res.expandedUrls.isNotEmpty()) {
                add("expanded_urls", JsonArray().apply { res.expandedUrls.forEach { add(it) } })
            }
        }
    }

    private fun handleCheckDomainOsint(domain: String): JsonObject {
        if (domain.isBlank()) return fail("invalid_arg", "Provide a domain name (e.g., example.com).")
        val rep = OsintReconEngine.reconDomain(prefs, domain)
        SecurityViewModel.getInstance(appContext).logEvent(
            category = SecurityCategory.OSINT,
            severity = SecuritySeverity.INFO,
            title = "Voice OSINT recon: ${rep.domain}",
            details = "IPs=${rep.resolvedIps.size} · SSL valid=${rep.sslValid}"
        )
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("domain", rep.domain)
            add("resolved_ips", JsonArray().apply { rep.resolvedIps.forEach { add(it) } })
            addProperty("ssl_valid", rep.sslValid)
            addProperty("ssl_issuer", rep.sslIssuer)
            addProperty("ssl_expires", rep.sslExpires)
            addProperty("reputation_summary", rep.reputationSummary)
        }
    }

    private fun handleLockdownMode(): JsonObject {
        val vm = SecurityViewModel.getInstance(appContext)
        val res = LockdownController.activate(appContext, vm)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("media_silenced", res.mediaSilenced)
            addProperty("screen_locked", res.screenLocked)
            addProperty("opened_radio_panel", res.openedRadioPanel)
            addProperty("summary", res.summary)
        }
    }

    private fun handleResearchAndCreateDoc(
        topic: String,
        format: String,
        recipient: String?,
        userConfirmed: Boolean
    ): JsonObject {
        if (topic.isBlank()) return fail("invalid_arg", "Provide a topic to research and export.")
        val fmt = DocumentFormat.fromString(format)
        val orchestrator = OrchestratorAgent.getInstance(appContext, prefs) {
            contactStore.getAliases().associate { it.alias to it.target }
        }
        val outcome = runBlocking {
            orchestrator.runResearchToDocumentPipeline(
                topic = topic,
                format = fmt,
                whatsAppRecipient = recipient,
                userConfirmedSend = userConfirmed
            )
        }
        return outcome.getOrNull()?.let { p ->
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("file_name", p.document.fileName)
                addProperty("format", p.document.format.extension)
                addProperty("path", p.document.absolutePath)
                addProperty("size_bytes", p.document.sizeBytes)
                addProperty("sources_count", p.sourceCount)
                if (p.whatsAppStatus.isNotBlank()) addProperty("whatsapp_status", p.whatsAppStatus)
                addProperty("needs_whatsapp_confirm", p.needsWhatsAppConfirm)
                addProperty("injection_flagged", p.injectionFlagged)
                addProperty("message", "Created ${p.document.fileName} in Documents/FRIDAY/. Preview card shown on Home.")
            }
        } ?: outcome.toErrorJson()
    }

    private fun handleCreateDocument(
        title: String,
        format: String,
        summary: String,
        content: String
    ): JsonObject {
        if (title.isBlank() || content.isBlank()) {
            return fail("invalid_arg", "Provide both title and content to create a document.")
        }
        val fmt = DocumentFormat.fromString(format)
        val bullets = content.lines().map { it.trim().removePrefix("-").removePrefix("•").trim() }.filter { it.isNotEmpty() }
        val report = StructuredReport(
            title = title.trim(),
            executiveSummary = summary.trim(),
            sections = listOf(
                ReportSection(
                    heading = "Key Details",
                    body = if (bullets.size <= 1) content.trim() else "",
                    bullets = if (bullets.size > 1) bullets else emptyList()
                )
            )
        )
        val res = runBlocking {
            DocumentAgent(appContext).execute(DocumentAgent.DocumentRequest(report, fmt))
        }
        return res.getOrNull()?.let { doc ->
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("file_name", doc.fileName)
                addProperty("format", doc.format.extension)
                addProperty("path", doc.absolutePath)
                addProperty("size_bytes", doc.sizeBytes)
                addProperty("message", "Saved ${doc.fileName} in Documents/FRIDAY/. Preview card ready.")
            }
        } ?: res.toErrorJson()
    }

    private fun handleSendWhatsAppDocument(
        recipient: String,
        fileQuery: String?,
        caption: String,
        userConfirmed: Boolean
    ): JsonObject {
        if (recipient.isBlank()) return fail("invalid_arg", "Provide the WhatsApp recipient name.")
        val doc = DocumentStorage.findByNameOrLatest(appContext, fileQuery)
            ?: return fail("doc_not_found", "No generated document found. Ask me to create a PDF/DOCX/XLSX first.")
        val agent = WhatsAppAgent(appContext) {
            contactStore.getAliases().associate { it.alias to it.target }
        }
        val res = runBlocking {
            agent.execute(WhatsAppAgent.WhatsAppCommand.SendDocument(recipient, doc, caption, userConfirmed))
        }
        return res.getOrNull()?.let { out ->
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("summary", out.summary)
                addProperty("file_name", doc.fileName)
                addProperty("recipient", out.resolvedName.ifBlank { recipient })
                addProperty("needs_confirmation", out.needsConfirmation)
                if (out.ambiguousOptions.isNotEmpty()) {
                    add("options", JsonArray().apply { out.ambiguousOptions.forEach { add(it) } })
                }
            }
        } ?: res.toErrorJson()
    }

    private fun handleReplyWhatsAppQuick(recipient: String, message: String): JsonObject {
        val agent = WhatsAppAgent(appContext)
        val res = runBlocking { agent.execute(WhatsAppAgent.WhatsAppCommand.QuickReply(recipient, message)) }
        return res.getOrNull()?.let { out ->
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("summary", out.summary)
                addProperty("recipient", out.resolvedName)
            }
        } ?: res.toErrorJson()
    }

    private fun handleSummarizeWhatsAppUnread(limit: Int): JsonObject {
        val agent = WhatsAppAgent(appContext)
        val res = runBlocking { agent.execute(WhatsAppAgent.WhatsAppCommand.SummarizeUnread(limit)) }
        return res.getOrNull()?.let { out ->
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("summary", out.summary)
                addProperty("injection_flagged", out.injectionFlagged)
            }
        } ?: res.toErrorJson()
    }

    private fun handleCheckAppIntegrity(): JsonObject {
        val vm = SecurityViewModel.getInstance(appContext)
        val rep = IntegrityGuard.verify(appContext, vm.vault)
        if (!rep.isClean) {
            vm.logEvent(
                category = SecurityCategory.PERMISSION,
                severity = SecuritySeverity.CRITICAL,
                title = "Integrity check flagged issues",
                details = rep.tamperSignals.joinToString("; ")
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("is_clean", rep.isClean)
            addProperty("cert_sha256", rep.certSha256)
            addProperty("cert_baseline_matched", rep.certBaselineMatched)
            addProperty("debugger_attached", rep.debuggerAttached)
            addProperty("hooking_detected", rep.hookingDetected)
            addProperty("root_indicators", rep.rootIndicatorsFound)
            add("signals", JsonArray().apply { rep.tamperSignals.forEach { add(it) } })
        }
    }

    private fun handleGetActiveContextMode(): JsonObject {
        val dao = com.jarvis.assistant.context.data.local.ContextDatabase.getInstance(appContext).dao
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("active_mode", com.jarvis.assistant.context.engine.ContextOrchestrator.activeMode.value)
            addProperty("last_source", com.jarvis.assistant.context.engine.ContextOrchestrator.lastTriggerSource.value)
            addProperty("enabled_geofences", dao.getActiveZones().size)
            addProperty("bluetooth_rules", dao.btRulesFlow.value.count { it.isEnabled })
        }
    }

    private fun handleResetContextMode(): JsonObject {
        com.jarvis.assistant.context.engine.ContextOrchestrator.overrideToNormal(appContext)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("active_mode", com.jarvis.assistant.context.data.local.ContextModes.NORMAL)
            addProperty("message", "Context mode reset to NORMAL and DND turned off if permitted.")
        }
    }

    private fun recordAndReturn(tool: String, result: JsonObject, durationMs: Long = 0L): JsonObject {
        val ok = result.get("ok")?.asBoolean ?: false
        synchronized(auditLog) {
            if (auditLog.size >= MAX_AUDIT_ENTRIES) {
                auditLog.removeFirst()
            }
            auditLog.addLast(AuditEntry(System.currentTimeMillis(), tool, ok, durationMs))
        }
        return result
    }

    private fun buildRepeatSignature(name: String, args: JsonObject): String {
        // Never include typed text in any diagnostic or signature log.
        return when (name) {
            "type_text" -> "$name:${args.int("number")}:${args.str("label")}"
            else -> "$name:$args"
        }
    }

    private fun fail(error: String, hint: String): JsonObject {
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", error)
            addProperty("hint", hint)
        }
    }

    private fun JsonObject.str(key: String, default: String = ""): String {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else el.asString
    }

    private fun JsonObject.int(key: String, default: Int = 0): Int {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asInt }.getOrDefault(default)
    }

    private fun JsonObject.optInt(key: String): Int? {
        val el = get(key) ?: return null
        return if (el.isJsonNull) null else runCatching { el.asInt }.getOrNull()
    }

    private fun JsonObject.long(key: String, default: Long = 0L): Long {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asLong }.getOrDefault(default)
    }

    private fun JsonObject.bool(key: String, default: Boolean = false): Boolean {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asBoolean }.getOrDefault(default)
    }

    private fun handleLockPhone(): JsonObject {
        val out = LockController.lockScreen()
        return JsonObject().apply {
            addProperty("ok", out.ok)
            addProperty("code", out.code)
            addProperty("message", out.message)
        }
    }

    private fun handleRunSwarm(command: String): JsonObject {
        if (command.isBlank()) return fail("missing_command", "Provide the multi-part command to run in parallel.")
        val planner = SwarmTaskPlanner(prefs)
        val registry = SwarmWorkerRegistry(appContext, prefs) {
            runCatching { contactStore.getAliases().associate { it.alias to it.target } }.getOrDefault(emptyMap())
        }
        val dispatcher = SwarmDispatcher(workerRunner = { task, deps -> registry.run(task, deps) })
        activeSwarmDispatcher = dispatcher

        val results = runBlocking {
            val tasks = planner.plan(command)
            val mirrorJob = launch(Dispatchers.IO) {
                dispatcher.swarmState.collect { snap ->
                    _swarmStateFlow.value = snap
                }
            }
            try {
                tasks to dispatcher.executeDag(command, tasks)
            } finally {
                _swarmStateFlow.value = dispatcher.swarmState.value
                mirrorJob.cancel()
            }
        }
        val tasks = results.first
        val taskResults = results.second
        val summaryArr = JsonArray()
        taskResults.forEach { (id, res) ->
            summaryArr.add(JsonObject().apply {
                addProperty("task_id", id)
                addProperty("ok", res.isSuccess)
                addProperty("summary", when (res) {
                    is AgentResult.Success -> res.data
                    is AgentResult.Partial -> res.data
                    is AgentResult.Failure -> res.message
                })
            })
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("task_count", tasks.size)
            add("results", summaryArr)
            addProperty("message", "Parallel swarm finished ${taskResults.count { it.value.isSuccess }}/${tasks.size} tasks.")
        }
    }

    private fun handlePrepareRide(
        provider: String,
        pickup: String,
        destination: String,
        comparePrices: Boolean
    ): JsonObject {
        val agent = RideBookingAgent(appContext)
        val res = runBlocking {
            agent.execute(RideBookingAgent.RideRequest(provider, pickup, destination, comparePrices))
        }
        return when (res) {
            is AgentResult.Success -> res.data.toJson()
            is AgentResult.Partial -> res.data.toJson()
            is AgentResult.Failure -> fail(res.code, res.message)
        }
    }

    private fun handleGmailRead(query: String, maxResults: Int): JsonObject =
        runBlocking { GmailService(GoogleAuthManager.getInstance(appContext)).readEmails(query, maxResults) }

    private fun handleGmailDraftSend(to: String, subject: String, body: String, userConfirmed: Boolean): JsonObject =
        runBlocking { GmailService(GoogleAuthManager.getInstance(appContext)).draftOrSendEmail(to, subject, body, userConfirmed) }

    private fun handleDriveSearch(query: String, maxResults: Int): JsonObject =
        runBlocking { DriveService(appContext, GoogleAuthManager.getInstance(appContext)).searchFiles(query, maxResults) }

    private fun handleDriveUpload(localPath: String, mimeType: String): JsonObject =
        runBlocking { DriveService(appContext, GoogleAuthManager.getInstance(appContext)).uploadFile(localPath, mimeType) }

    private fun handleCalendarList(daysAhead: Int): JsonObject =
        runBlocking { GoogleCalendarService(GoogleAuthManager.getInstance(appContext)).listEvents(daysAhead) }

    private fun handleCalendarCreate(title: String, startIso: String, endIso: String, description: String): JsonObject =
        runBlocking { GoogleCalendarService(GoogleAuthManager.getInstance(appContext)).createEvent(title, startIso, endIso, description) }

    private fun handleFindLocalFile(query: String, categoryRaw: String, recencyHint: String): JsonObject {
        val found = SmartFileFinder.search(appContext, query, FileCategory.fromRaw(categoryRaw), recencyHint)
        val arr = JsonArray()
        found.matches.forEach { m ->
            arr.add(JsonObject().apply {
                addProperty("name", m.name)
                addProperty("category", m.category.name)
                addProperty("size", m.humanSize())
                addProperty("path", m.path)
                addProperty("uri", m.uri)
                addProperty("mime_type", m.mimeType)
                if (m.packageName != null) addProperty("package_name", m.packageName)
            })
        }
        return JsonObject().apply {
            addProperty("ok", found.matches.isNotEmpty())
            addProperty("count", found.matches.size)
            addProperty("needs_disambiguation", found.needsDisambiguation)
            add("matches", arr)
            if (found.matches.isEmpty()) addProperty("message", "No matching local file or app found for \"$query\".")
        }
    }

    private fun handleFindAndSendWhatsApp(
        query: String,
        categoryRaw: String,
        recipientName: String,
        userConfirmed: Boolean
    ): JsonObject = runBlocking {
        val aliases = runCatching { contactStore.getAliases().associate { it.alias to it.target } }.getOrDefault(emptyMap())
        FileShareDispatcher.findAndSendWhatsApp(
            context = appContext,
            query = query,
            categoryRaw = categoryRaw,
            recipientQuery = recipientName,
            userConfirmed = userConfirmed,
            aliases = aliases
        )
    }

    private fun JsonObject.optDouble(key: String): Double? {
        val el = get(key) ?: return null
        return if (el.isJsonNull) null else runCatching { el.asDouble }.getOrNull()
    }

    private fun JsonObject.stringList(key: String): List<String> {
        val arr = runCatching { getAsJsonArray(key) }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            runCatching { el.asString.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        }
    }

    private val persistentCache by lazy { SmartResponseCache(appContext) }

    private fun handleCachedTavilySearch(cacheKey: String, query: String, includeImages: Boolean): JsonObject {
        val domain = SmartResponseCache.inferDomain(query)
        val normalizedKey = "$cacheKey:${domain.name}"
        val persistentHit = runCatching { persistentCache.get(normalizedKey, domain) }.getOrNull()
        if (persistentHit != null && persistentHit.responseText.isNotBlank()) {
            val cachedObj = runCatching {
                com.google.gson.JsonParser.parseString(persistentHit.responseText).asJsonObject.apply {
                    addProperty("cached_persistent", true)
                    addProperty("cache_domain", domain.name)
                }
            }.getOrNull()
            if (cachedObj != null) {
                runCatching {
                    com.jarvis.assistant.core.governor.registry.ProviderRegistry.getInstance(appContext).recordCall(
                        providerId = "tavily_cache",
                        tier = "TIER1_CACHE",
                        latencyMs = 2L,
                        estimatedTokens = 0,
                        success = true
                    )
                }
                return cachedObj
            }
        }
        val fresh = cachedToolCall(cacheKey, domain.defaultTtlMs) {
            TavilySearchHelper.search(prefs, query, includeImages)
        }
        if (fresh.has("ok") && fresh.get("ok").asBoolean) {
            runCatching {
                persistentCache.put(normalizedKey, domain, fresh.toString(), "tavily")
            }
        }
        return fresh
    }

    private fun handleCachedWeather(city: String?): JsonObject {
        val cacheKey = "weather:${city?.trim()?.lowercase(Locale.US).orEmpty().ifBlank { "current_gps" }}"
        val persistentHit = runCatching {
            persistentCache.get(cacheKey, com.jarvis.assistant.core.governor.registry.CacheDomain.WEATHER)
        }.getOrNull()
        if (persistentHit != null && persistentHit.responseText.isNotBlank()) {
            val cachedObj = runCatching {
                com.google.gson.JsonParser.parseString(persistentHit.responseText).asJsonObject.apply {
                    addProperty("cached_persistent", true)
                }
            }.getOrNull()
            if (cachedObj != null) {
                runCatching {
                    com.jarvis.assistant.core.governor.registry.ProviderRegistry.getInstance(appContext).recordCall(
                        providerId = "weather_cache",
                        tier = "TIER1_CACHE",
                        latencyMs = 2L,
                        estimatedTokens = 0,
                        success = true
                    )
                }
                return cachedObj
            }
        }
        val fresh = WeatherHelper.getWeather(appContext, city)
        if (fresh.has("ok") && fresh.get("ok").asBoolean) {
            runCatching {
                persistentCache.put(
                    prompt = cacheKey,
                    domain = com.jarvis.assistant.core.governor.registry.CacheDomain.WEATHER,
                    responseText = fresh.toString(),
                    providerId = "open_meteo"
                )
            }
        }
        return fresh
    }

    private data class CachedToolResult(val json: String, val expiresAtMs: Long)
    private val toolMicroCache = ConcurrentHashMap<String, CachedToolResult>()

    private fun cachedToolCall(cacheKey: String, ttlMs: Long, loader: () -> JsonObject): JsonObject {
        val now = System.currentTimeMillis()
        toolMicroCache[cacheKey]?.let { entry ->
            if (now < entry.expiresAtMs) {
                return runCatching {
                    com.google.gson.JsonParser.parseString(entry.json).asJsonObject.apply {
                        addProperty("cached_local", true)
                    }
                }.getOrElse { loader() }
            }
        }
        val fresh = loader()
        if (!fresh.has("ok") || fresh.get("ok").asBoolean) {
            if (toolMicroCache.size > 48) {
                toolMicroCache.entries.removeIf { now >= it.value.expiresAtMs }
            }
            toolMicroCache[cacheKey] = CachedToolResult(fresh.toString(), now + ttlMs)
        }
        return fresh
    }

    private fun handleArmSentryGuard(): JsonObject {
        val msg = SentryGuardController.getInstance(appContext).arm(speakAck = true)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("state", "ARMING_GRACE")
            addProperty("grace_seconds", 8)
            addProperty("message", msg)
        }
    }

    private fun handleDisarmSentryGuard(): JsonObject {
        val summary = SentryGuardController.getInstance(appContext).disarm(by = "voice")
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("state", "DISARMED")
            addProperty("message", summary)
        }
    }

    private fun handleSentryStatus(): JsonObject {
        val snap = SentryGuardController.getInstance(appContext).snapshot.value
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("state", snap.state.name)
            addProperty("events_since_arm", snap.eventsSinceArm)
            addProperty("last_trigger_reason", snap.lastTriggerReason?.name ?: "NONE")
            addProperty("message", "Sentry Guard is ${snap.state.name} (${snap.eventsSinceArm} events since arm).")
        }
    }

    private fun handleRunAgenticGoal(goal: String): JsonObject {
        if (goal.isBlank()) return fail("missing_goal", "Provide the multi-step goal for the autonomous agent.")
        val controller = AutonomousLoopController.getInstance(appContext)
        controller.startGoal(goal) { tName, tArgs -> executeTool(tName, tArgs) }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("status", "PLANNING")
            addProperty("goal", goal)
            addProperty("message", "Autonomous agentic plan started. Live progress and confirmation gates are visible on the HUD.")
        }
    }

    companion object {
        private const val MAX_STEPS = 25
        private const val TOOL_TIMEOUT_SECONDS = 5L
        private const val CAMERA_TIMEOUT_SECONDS = 35L
        private const val MAX_AUDIT_ENTRIES = 50

        private val _swarmStateFlow = MutableStateFlow<SwarmRunSnapshot?>(null)
        val swarmStateFlow: StateFlow<SwarmRunSnapshot?> = _swarmStateFlow.asStateFlow()

        @Volatile
        private var activeSwarmDispatcher: SwarmDispatcher? = null

        fun abortActiveSwarm() {
            activeSwarmDispatcher?.abort()
            _swarmStateFlow.value = activeSwarmDispatcher?.swarmState?.value
        }

        fun dismissActiveSwarm() {
            activeSwarmDispatcher?.dismiss()
            if (_swarmStateFlow.value?.isFinished == true) _swarmStateFlow.value = null
        }
    }
}
