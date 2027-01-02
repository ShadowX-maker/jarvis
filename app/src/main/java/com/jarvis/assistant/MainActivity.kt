package com.jarvis.assistant

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.context.data.local.ContextModes
import com.jarvis.assistant.context.ui.ContextAutomationScreen
import com.jarvis.assistant.context.ui.ContextRulesViewModel
import com.jarvis.assistant.security.services.ClipboardAutoClearService
import com.jarvis.assistant.security.services.LockdownController
import com.jarvis.assistant.security.ui.PermissionAuditScreen
import com.jarvis.assistant.security.ui.ScannersSheet
import com.jarvis.assistant.security.ui.SecurityCenterScreen
import com.jarvis.assistant.security.ui.SecurityViewModel
import com.jarvis.assistant.service.JarvisController
import com.jarvis.assistant.ui.home.HomeScreen
import com.jarvis.assistant.ui.orb.FridaySplashScreen
import com.jarvis.assistant.ui.settings.AccessibilityExplainerView
import com.jarvis.assistant.ui.settings.ActivityView
import com.jarvis.assistant.ui.settings.ApiKeyEntryView
import com.jarvis.assistant.ui.settings.AutomationView
import com.jarvis.assistant.ui.settings.ConnectedAppsView
import com.jarvis.assistant.ui.settings.FocusModeView
import com.jarvis.assistant.ui.settings.JarvisNavTab
import com.jarvis.assistant.ui.settings.KnowledgeView
import com.jarvis.assistant.ui.settings.MediaView
import com.jarvis.assistant.ui.settings.MemoryView
import com.jarvis.assistant.ui.settings.NotificationsHubView
import com.jarvis.assistant.ui.settings.OnboardingFlowView
import com.jarvis.assistant.ui.settings.ProactiveView
import com.jarvis.assistant.ui.settings.ProfilePreferencesView
import com.jarvis.assistant.ui.settings.RemindersView
import com.jarvis.assistant.ui.settings.RoutinesView
import com.jarvis.assistant.ui.settings.ScheduleView
import com.jarvis.assistant.ui.settings.SettingsScreen
import com.jarvis.assistant.ui.settings.SidebarDrawerOverlay
import com.jarvis.assistant.ui.settings.SkillsView
import com.jarvis.assistant.ui.settings.SystemTelemetryView
import com.jarvis.assistant.ui.settings.TasksView
import com.jarvis.assistant.ui.settings.UserNameEntryView
import com.jarvis.assistant.ui.settings.VisionView
import com.jarvis.assistant.ui.settings.VoicePickerScreen
import com.jarvis.assistant.ui.settings.VoiceStatesView
import com.jarvis.assistant.ui.settings.WorkflowView
import com.jarvis.assistant.ui.theme.JarvisTheme
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

class MainActivity : ComponentActivity() {

    private enum class Route {
        SPLASH,
        HOME,
        SCHEDULE,
        KNOWLEDGE,
        SETTINGS,
        API_KEY,
        VOICE_PICKER,
        USER_NAME,
        MEMORY,
        MEMORY_VAULT,
        SKILLS,
        HISTORY,
        PROACTIVE,
        PRIVACY,
        PERMISSION_AUDIT,
        SECURITY_SCANNERS,
        VOICE_PROFILES,
        SENTRY_GUARD,
        CONTEXT_AUTOMATION,
        ACCESSIBILITY_EXPLAINER,
        VISION,
        WORKFLOW,
        FOCUS,
        MEDIA,
        CONNECTED_APPS,
        AUTOMATION,
        TELEMETRY,
        TASKS,
        REMINDERS,
        PROFILE,
        ONBOARDING,
        VOICE_STATES,
        ROUTINES,
        NOTIFICATIONS_HUB,
        THEME_SELECTOR,
        AGI_HUB,
        FILE_MANAGER,
        SMART_GALLERY,
        STORAGE_BRAIN,
        PHANTOM_ROOM,
        HYBRID_CHAT,
        ASSIST_OVERLAY
    }

    private lateinit var controller: JarvisController
    private var showBatteryPrompt by mutableStateOf(false)
    private var openAssistOverlayRequested by mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        controller.syncWakeWordServiceState()
        maybeShowBatteryPrompt()
    }

    private var backupDialogMode by mutableStateOf<String?>(null)
    private var backupPassphrase by mutableStateOf("")
    private var pendingImportUri by mutableStateOf<Uri?>(null)
    private var backupStatusMessage by mutableStateOf<String?>(null)

    private val backupExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val pass = backupPassphrase
        backupPassphrase = ""
        if (uri == null) return@registerForActivityResult
        controller.exportBrainBackup(pass).onSuccess { encrypted ->
            runCatching {
                contentResolver.openOutputStream(uri)?.use { it.write(encrypted.toByteArray(Charsets.UTF_8)) }
            }.onSuccess {
                backupStatusMessage = "Encrypted backup exported successfully."
            }.onFailure { err ->
                backupStatusMessage = err.message ?: "Failed to write backup file."
            }
        }.onFailure { err ->
            backupStatusMessage = err.message ?: "Backup encryption failed."
        }
    }

    private val backupImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingImportUri = uri
            backupPassphrase = ""
            backupDialogMode = "import"
        }
    }

    private val docsFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            controller.prefs.setDocsFolderUri(uri.toString())
        }
    }

    private var pendingProtectedRoute: Route? = null

    private val appLockLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val target = pendingProtectedRoute
        pendingProtectedRoute = null
        if (res.resultCode == RESULT_OK && target != null) {
            onProtectedRouteUnlocked?.invoke(target)
        }
    }

    private var onProtectedRouteUnlocked: ((Route) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = JarvisController.getInstance(applicationContext)
        val securityVm = SecurityViewModel.getInstance(applicationContext)
        val contextVm = ContextRulesViewModel.getInstance(applicationContext)
        ClipboardAutoClearService.start(applicationContext, securityVm)
        com.jarvis.assistant.security.sovereign.CyberDefenseJobService.scheduleIfNeeded(applicationContext)
        com.jarvis.assistant.system.storage.MediaStorageIndexJobService.schedule(applicationContext)
        if (intent?.action == "com.jarvis.assistant.ACTION_ASSIST_OVERLAY") {
            openAssistOverlayRequested = true
        }
        Thread {
            runCatching { com.jarvis.assistant.documents.DocumentStorage.loadExistingFromDisk(applicationContext) }
            runCatching {
                val rep = com.jarvis.assistant.security.hardening.IntegrityGuard.verify(applicationContext, securityVm.vault)
                if (!rep.isClean) {
                    securityVm.logEvent(
                        category = com.jarvis.assistant.security.data.local.SecurityCategory.PERMISSION,
                        severity = com.jarvis.assistant.security.data.local.SecuritySeverity.CRITICAL,
                        title = "App integrity warning",
                        details = rep.tamperSignals.joinToString("; ")
                    )
                }
            }
            runCatching {
                com.jarvis.assistant.security.sovereign.CyberBrainRuntime.refreshTrustAndCorrelateSync(applicationContext)
            }
        }.start()
        handleIncomingShare(intent)
        requestStartupPermissions()

        setContent {
            val isDark by controller.prefs.isDarkThemeFlow.collectAsState()
            val themePrefs = remember { com.jarvis.assistant.ui.theme.ThemePreferences.getInstance(applicationContext) }
            val storedThemeId by themePrefs.themeIdFlow.collectAsState()
            val followSystemTheme by themePrefs.followSystemFlow.collectAsState()
            val systemIsDark = androidx.compose.foundation.isSystemInDarkTheme()
            val activeThemeId = if (followSystemTheme) {
                if (systemIsDark) com.jarvis.assistant.ui.theme.FridayThemeId.OBSIDIAN_CRIMSON
                else com.jarvis.assistant.ui.theme.FridayThemeId.ARCTIC_LIGHT
            } else storedThemeId
            val securityBriefing by securityVm.briefingSummary.collectAsState()
            val swarmSnapshot by com.jarvis.assistant.tools.ToolDispatcher.swarmStateFlow.collectAsState()
            val agenticController = remember { com.jarvis.assistant.core.agentic.engine.AutonomousLoopController.getInstance(applicationContext) }
            val agenticSnapshot by agenticController.snapshot.collectAsState()
            val contextMode by contextVm.activeMode.collectAsState()
            val latestDocument by com.jarvis.assistant.documents.DocumentStorage.latestDoc.collectAsState()
            val recentDocs by com.jarvis.assistant.documents.DocumentStorage.recentDocs.collectAsState()
            val orbState by controller.orbState.collectAsState()
            val audioLevel by controller.audioLevel.collectAsState()
            val sessionActive by controller.sessionActive.collectAsState()
            val micMuted by controller.micMuted.collectAsState()
            val speakerEnabled by controller.speakerEnabled.collectAsState()
            val hasApiKey by controller.prefs.hasApiKeyFlow.collectAsState()
            val maskedKey by controller.prefs.maskedApiKeyFlow.collectAsState()
            val selectedVoice by controller.prefs.voiceFlow.collectAsState()
            val userName by controller.prefs.userNameFlow.collectAsState()
            val selectedLanguage by controller.prefs.languageFlow.collectAsState()
            val selectedPersona by controller.prefs.personaFlow.collectAsState()
            val memoryItems by controller.memoryStore.memoryItemsFlow.collectAsState()
            val savedNotes by controller.memoryStore.notesFlow.collectAsState()
            val savedTasks by controller.taskStore.tasksFlow.collectAsState()
            val savedSkills by controller.skillStore.skillsFlow.collectAsState()
            val skillSchedules by controller.skillScheduleStore.schedulesFlow.collectAsState()
            val vipContacts by controller.contactStore.vipFlow.collectAsState()
            val contactAliases by controller.contactStore.aliasesFlow.collectAsState()
            val savedModes by controller.modeStore.modesFlow.collectAsState()
            val activeModeName by controller.modeStore.activeModeFlow.collectAsState()
            val docsFolderUri by controller.prefs.docsFolderUriFlow.collectAsState()
            val sharedItem by controller.sharedItem.collectAsState()
            val liveCaption by controller.liveCaption.collectAsState()
            val activeToolLabel by controller.activeToolLabel.collectAsState()
            val transcriptEntries by controller.transcriptEntries.collectAsState()
            val wakeWordEnabled by controller.prefs.wakeWordEnabledFlow.collectAsState()
            val soundFxEnabled by controller.prefs.soundFxEnabledFlow.collectAsState()
            val silenceTimeoutSec by controller.prefs.silenceTimeoutSecFlow.collectAsState()
            val proactiveLowBattery by controller.prefs.proactiveLowBatteryFlow.collectAsState()
            val proactiveMorning by controller.prefs.proactiveMorningFlow.collectAsState()
            val proactiveUrgentBurst by controller.prefs.proactiveUrgentBurstFlow.collectAsState()
            val proactiveQuietHours by controller.prefs.proactiveQuietHoursFlow.collectAsState()
            val callBriefingEnabled by controller.prefs.callBriefingEnabledFlow.collectAsState()
            val callAnnounceEnabled by controller.prefs.callAnnounceEnabledFlow.collectAsState()
            val callVoiceAnswerEnabled by controller.prefs.callVoiceAnswerEnabledFlow.collectAsState()
            val commuteModeEnabled by controller.prefs.commuteModeEnabledFlow.collectAsState()
            val focusActive by controller.prefs.focusActiveFlow.collectAsState()
            val focusLabel by controller.prefs.focusLabelFlow.collectAsState()
            val drivingModeEnabled by controller.prefs.drivingModeEnabledFlow.collectAsState()
            val hasGroqKey by controller.prefs.hasGroqApiKeyFlow.collectAsState()
            val hasTavilyKey by controller.prefs.hasTavilyApiKeyFlow.collectAsState()
            val transientError by controller.transientError.collectAsState()

            val (pendingTasksCount, completedTodayCount) = remember(savedTasks) {
                controller.taskStore.getTodayStats()
            }
            val proactiveOnCount = listOf(
                proactiveLowBattery,
                proactiveMorning,
                proactiveUrgentBurst,
                callBriefingEnabled,
                commuteModeEnabled
            ).count { it }
            val proactiveSummary = if (proactiveOnCount == 0) "Off" else "$proactiveOnCount enabled"

            var route by remember { mutableStateOf(Route.SPLASH) }
            androidx.compose.runtime.LaunchedEffect(openAssistOverlayRequested) {
                if (openAssistOverlayRequested) {
                    route = Route.ASSIST_OVERLAY
                    openAssistOverlayRequested = false
                }
            }
            var historyReturnRoute by remember { mutableStateOf(Route.HOME) }
            var drawerOpen by remember { mutableStateOf(false) }

            val navigateTab: (JarvisNavTab) -> Unit = { tab ->
                drawerOpen = false
                route = when (tab) {
                    JarvisNavTab.HOME -> Route.HOME
                    JarvisNavTab.SKILLS -> Route.SCHEDULE
                    JarvisNavTab.MEMORY -> Route.KNOWLEDGE
                    JarvisNavTab.PROACTIVE -> Route.NOTIFICATIONS_HUB
                    JarvisNavTab.SETTINGS -> Route.SETTINGS
                }
            }

            onProtectedRouteUnlocked = { unlocked -> route = unlocked }
            val openProtected: (Route) -> Unit = { target ->
                val locked = securityVm.vault.getBoolean(
                    com.jarvis.assistant.security.data.local.EncryptedVaultManager.TOGGLE_APP_LOCK,
                    false
                )
                val authIntent = if (locked) {
                    com.jarvis.assistant.security.hardening.DeviceLockGate.createUnlockIntent(this@MainActivity)
                } else null
                if (authIntent != null) {
                    pendingProtectedRoute = target
                    appLockLauncher.launch(authIntent)
                } else {
                    route = target
                }
            }

            BackHandler(enabled = drawerOpen || (route != Route.HOME && route != Route.SPLASH)) {
                if (drawerOpen) {
                    drawerOpen = false
                } else {
                    route = when (route) {
                        Route.HISTORY -> historyReturnRoute
                        Route.KNOWLEDGE -> Route.HOME
                        Route.SCHEDULE, Route.VISION, Route.WORKFLOW, Route.FOCUS, Route.MEDIA, Route.AUTOMATION, Route.ONBOARDING, Route.VOICE_STATES, Route.ROUTINES, Route.NOTIFICATIONS_HUB -> Route.HOME
                        Route.TASKS, Route.REMINDERS -> Route.SCHEDULE
                        Route.PERMISSION_AUDIT, Route.SECURITY_SCANNERS, Route.VOICE_PROFILES, Route.SENTRY_GUARD -> Route.PRIVACY
                        Route.CONTEXT_AUTOMATION -> Route.ROUTINES
                        Route.CONNECTED_APPS, Route.TELEMETRY, Route.PROFILE, Route.THEME_SELECTOR -> Route.SETTINGS
                        Route.API_KEY, Route.VOICE_PICKER, Route.USER_NAME, Route.PRIVACY, Route.ACCESSIBILITY_EXPLAINER -> Route.SETTINGS
                        Route.AGI_HUB -> Route.HOME
                        Route.FILE_MANAGER, Route.SMART_GALLERY, Route.STORAGE_BRAIN, Route.PHANTOM_ROOM -> Route.AGI_HUB
                        Route.HYBRID_CHAT, Route.ASSIST_OVERLAY -> Route.HOME
                        Route.MEMORY_VAULT -> Route.MEMORY
                        Route.MEMORY, Route.SKILLS, Route.PROACTIVE, Route.SETTINGS -> Route.HOME
                        Route.SPLASH, Route.HOME -> Route.HOME
                    }
                }
            }

            val activeModelShortLabel = remember(route, sessionActive, hasApiKey) {
                JarvisConstants.shortLabelForModel(controller.prefs.getGeminiLiveModel())
            }
            val activeModelChip = if (activeModelShortLabel == "Auto") "Live 1 · Auto" else activeModelShortLabel

            JarvisTheme(themeId = activeThemeId) {
                com.jarvis.assistant.ui.responsive.FridayScaledContent {
                    Box(modifier = Modifier.fillMaxSize()) {
                    com.jarvis.assistant.ui.components.SkydiveStatusPill(
                        modifier = Modifier
                            .align(androidx.compose.ui.Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 8.dp)
                    )
                    AnimatedContent(
                        targetState = route,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(260)) togetherWith
                                fadeOut(animationSpec = tween(220))
                        },
                        label = "jarvis_nav"
                    ) { currentRoute ->
                        when (currentRoute) {
                            Route.SPLASH -> FridaySplashScreen(
                                durationMs = 1_550L,
                                onFinished = {
                                    route = if (controller.prefs.isOnboardingDone()) Route.HOME else Route.ONBOARDING
                                }
                            )

                            Route.HOME -> HomeScreen(
                                userName = userName,
                                orbState = orbState,
                                audioLevel = audioLevel,
                                sessionActive = sessionActive,
                                micMuted = micMuted,
                                speakerEnabled = speakerEnabled,
                                hasApiKey = hasApiKey,
                                transientError = transientError,
                                liveCaption = liveCaption,
                                activeToolLabel = activeToolLabel,
                                sharedItem = sharedItem,
                                drivingModeEnabled = drivingModeEnabled,
                                focusActiveLabel = if (focusActive) focusLabel.ifBlank { "Deep Focus" } else null,
                                activeModeName = if (contextMode != ContextModes.NORMAL) contextMode else activeModeName,
                                pendingTasksCount = pendingTasksCount,
                                completedTodayCount = completedTodayCount,
                                upcomingRemindersCount = controller.reminderStore.listUpcoming().size,
                                onOrbTap = { controller.toggleManualSession() },
                                onToggleMute = { controller.toggleMicMute() },
                                onToggleSpeaker = { controller.toggleSpeaker() },
                                onQuickRoutine = { key -> controller.runQuickRoutine(key) },
                                onRunOfflineCommand = { text -> controller.runOfflineCommand(text) },
                                onPullClipboard = { controller.pullClipboardToCard() },
                                onSaveSharedNote = { controller.saveSharedAsNote() },
                                onSaveSharedTask = { controller.saveSharedAsTask() },
                                onDismissShared = { controller.clearSharedItem() },
                                onToggleDrivingMode = { controller.toggleDrivingMode() },
                                onToggleFocusQuick = {
                                    if (focusActive) {
                                        com.jarvis.assistant.tools.FocusCoachHelper.stopFocus(controller.prefs)
                                    } else {
                                        com.jarvis.assistant.tools.FocusCoachHelper.startFocus(controller.prefs, 45, "Deep Focus")
                                    }
                                },
                                onOpenSchedule = { route = Route.SCHEDULE },
                                onOpenKnowledgeGraph = { route = Route.KNOWLEDGE },
                                onOpenProactive = { route = Route.NOTIFICATIONS_HUB },
                                onOpenHistory = {
                                    historyReturnRoute = Route.HOME
                                    route = Route.HISTORY
                                },
                                onOpenSettings = { route = Route.SETTINGS },
                                onSelectNavTab = navigateTab,
                                activeModelLabel = activeModelChip,
                                wakeWordEnabled = wakeWordEnabled,
                                onToggleWakeWord = {
                                    controller.prefs.setWakeWordEnabled(!wakeWordEnabled)
                                    controller.syncWakeWordServiceState()
                                },
                                onOpenVision = { route = Route.VISION },
                                onOpenWorkflow = { route = Route.WORKFLOW },
                                onOpenDrawer = { drawerOpen = true },
                                onOpenFocus = { route = Route.FOCUS },
                                onOpenMedia = { route = Route.MEDIA },
                                onOpenTelemetry = { route = Route.TELEMETRY },
                                onOpenAutomation = { route = Route.AUTOMATION },
                                onOpenConnectedApps = { route = Route.CONNECTED_APPS },
                                onMediaAction = { action -> controller.sendMediaAction(action) },
                                nextReminderTitle = controller.reminderStore.listUpcoming().firstOrNull()?.text,
                                nextReminderTimeMs = controller.reminderStore.listUpcoming().firstOrNull()?.triggerAtMs,
                                onOpenProfile = { route = Route.PROFILE },
                                onOpenRoutines = { route = Route.ROUTINES },
                                onOpenVoiceScreen = { route = Route.VOICE_STATES },
                                securityScore = securityBriefing.score,
                                securityStatusLabel = securityBriefing.statusLabel,
                                onOpenSecurity = { openProtected(Route.PRIVACY) },
                                latestDocument = latestDocument,
                                onOpenDocument = { doc -> com.jarvis.assistant.documents.DocumentStorage.openDocument(this@MainActivity, doc) },
                                onShareDocument = { doc -> com.jarvis.assistant.documents.DocumentStorage.shareDocument(this@MainActivity, doc) },
                                onSendDocWhatsApp = { doc -> com.jarvis.assistant.whatsapp.WhatsAppHelper.sendDocument(this@MainActivity, doc, caption = doc.title) },
                                onDismissDocument = { com.jarvis.assistant.documents.DocumentStorage.dismissLatest() },
                                onOpenAgiHub = { route = Route.AGI_HUB },
                                onOpenHybridChat = { route = Route.HYBRID_CHAT },
                                onOpenAssistOverlay = { route = Route.ASSIST_OVERLAY }
                            )

                            Route.SCHEDULE -> ScheduleView(
                                reminders = controller.reminderStore.listUpcoming(),
                                tasks = savedTasks,
                                onStartVoiceBriefing = {
                                    route = Route.HOME
                                    controller.toggleManualSession()
                                },
                                onToggleTask = { id, done -> controller.taskStore.setTaskDone(id, done) },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab,
                                onOpenTasks = { route = Route.TASKS },
                                onOpenReminders = { route = Route.REMINDERS }
                            )

                            Route.KNOWLEDGE -> KnowledgeView(
                                memoryItems = memoryItems,
                                tasks = savedTasks,
                                aliases = contactAliases,
                                vips = vipContacts,
                                modes = savedModes,
                                activeModeName = activeModeName,
                                onBack = { route = Route.MEMORY },
                                onSelectNavTab = navigateTab
                            )

                            Route.SETTINGS -> {
                                val apiKeysSummary = buildString {
                                    append(maskedKey)
                                    if (hasGroqKey) append(" · G")
                                    if (hasTavilyKey) append(" · T")
                                }
                                SettingsScreen(
                                maskedApiKey = apiKeysSummary,
                                selectedVoice = selectedVoice,
                                userName = userName,
                                selectedLanguage = selectedLanguage,
                                selectedPersona = selectedPersona,
                                memorySummary = "Tasks $pendingTasksCount · Facts ${memoryItems.size}",
                                skillsSummary = "Saved ${savedSkills.size}",
                                historySummary = "Turns ${transcriptEntries.size}",
                                proactiveSummary = proactiveSummary,
                                wakeWordEnabled = wakeWordEnabled,
                                soundFxEnabled = soundFxEnabled,
                                silenceTimeoutSec = silenceTimeoutSec,
                                isDarkTheme = isDark,
                                onBack = { route = Route.HOME },
                                onOpenApiKey = { openProtected(Route.API_KEY) },
                                onOpenVoicePicker = { route = Route.VOICE_PICKER },
                                onOpenUserName = { route = Route.USER_NAME },
                                onCycleLanguage = {
                                    val langs = JarvisConstants.SUPPORTED_LANGUAGES
                                    val idx = langs.indexOfFirst { it.equals(selectedLanguage, ignoreCase = true) }
                                    val next = langs[(idx + 1) % langs.size]
                                    controller.prefs.setLanguage(next)
                                },
                                onCyclePersona = {
                                    val personas = JarvisConstants.SUPPORTED_PERSONAS
                                    val idx = personas.indexOfFirst { it.equals(selectedPersona, ignoreCase = true) }
                                    val next = personas[(idx + 1) % personas.size]
                                    controller.prefs.setPersona(next)
                                },
                                onCycleSilenceTimeout = {
                                    val options = JarvisConstants.SILENCE_TIMEOUT_OPTIONS_SEC
                                    val idx = options.indexOf(silenceTimeoutSec)
                                    val next = options[(idx + 1) % options.size]
                                    controller.prefs.setSilenceTimeoutSec(next)
                                },
                                onOpenMemory = { route = Route.MEMORY },
                                onOpenSkills = { route = Route.SKILLS },
                                onOpenHistory = {
                                    historyReturnRoute = Route.SETTINGS
                                    route = Route.HISTORY
                                },
                                onOpenProactive = { route = Route.PROACTIVE },
                                onOpenPrivacy = { openProtected(Route.PRIVACY) },
                                onToggleWakeWord = { enabled ->
                                    controller.prefs.setWakeWordEnabled(enabled)
                                    controller.syncWakeWordServiceState()
                                },
                                onToggleSoundFx = { enabled ->
                                    controller.setSoundFxEnabled(enabled)
                                },
                                callAnnounceEnabled = callAnnounceEnabled,
                                onToggleCallAnnounce = { enabled ->
                                    controller.prefs.setCallAnnounceEnabled(enabled)
                                },
                                callVoiceAnswerEnabled = callVoiceAnswerEnabled,
                                onToggleCallVoiceAnswer = { enabled ->
                                    controller.prefs.setCallVoiceAnswerEnabled(enabled)
                                    if (enabled && ContextCompat.checkSelfPermission(
                                            this@MainActivity,
                                            Manifest.permission.ANSWER_PHONE_CALLS
                                        ) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ANSWER_PHONE_CALLS,
                                                Manifest.permission.RECORD_AUDIO
                                            )
                                        )
                                    }
                                },
                                onToggleTheme = { dark ->
                                    controller.prefs.setDarkTheme(dark)
                                    themePrefs.setThemeId(
                                        if (dark) com.jarvis.assistant.ui.theme.FridayThemeId.OBSIDIAN_CRIMSON
                                        else com.jarvis.assistant.ui.theme.FridayThemeId.ARCTIC_LIGHT
                                    )
                                },
                                activeThemeLabel = activeThemeId.displayName,
                                onOpenThemeSelector = { route = Route.THEME_SELECTOR },
                                onOpenPhoneControlExplainer = {
                                    route = Route.ACCESSIBILITY_EXPLAINER
                                },
                                onSelectNavTab = navigateTab,
                                onOpenProfile = { route = Route.PROFILE },
                                onOpenTelemetry = { route = Route.TELEMETRY },
                                onOpenConnectedApps = { route = Route.CONNECTED_APPS }
                            )
                            }

                            Route.API_KEY -> ApiKeyEntryView(
                                initialGeminiKey = controller.prefs.getApiKey().orEmpty(),
                                initialGroqKey = controller.prefs.getGroqApiKey().orEmpty(),
                                initialTavilyKey = controller.prefs.getTavilyApiKey().orEmpty(),
                                initialSelectedModel = controller.prefs.getGeminiLiveModel(),
                                initialAutoFallback = controller.prefs.isAutoModelFallbackEnabled(),
                                onSaveAll = { gemini, groq, tavily, selectedModel, autoFallback ->
                                    controller.prefs.setApiKey(gemini)
                                    controller.prefs.setGroqApiKey(groq)
                                    controller.prefs.setTavilyApiKey(tavily)
                                    controller.prefs.setGeminiLiveModel(selectedModel)
                                    controller.prefs.setAutoModelFallbackEnabled(autoFallback)
                                    route = Route.SETTINGS
                                },
                                onClearGemini = { controller.prefs.clearApiKey() },
                                onClearGroq = { controller.prefs.clearGroqApiKey() },
                                onClearTavily = { controller.prefs.clearTavilyApiKey() },
                                onCancel = { route = Route.SETTINGS }
                            )

                            Route.VOICE_PICKER -> VoicePickerScreen(
                                prefs = controller.prefs,
                                selectedVoice = selectedVoice,
                                onSelectVoice = { voice -> controller.prefs.setVoice(voice) },
                                onBack = { route = Route.SETTINGS }
                            )

                            Route.USER_NAME -> UserNameEntryView(
                                initialName = userName,
                                onSave = { name ->
                                    controller.prefs.setUserName(name)
                                    route = Route.SETTINGS
                                },
                                onCancel = { route = Route.SETTINGS }
                            )

                            Route.MEMORY -> MemoryView(
                                memoryItems = memoryItems,
                                notes = savedNotes,
                                tasks = savedTasks,
                                completedToday = completedTodayCount,
                                pendingTasks = pendingTasksCount,
                                onToggleTask = { id, done -> controller.taskStore.setTaskDone(id, done) },
                                onDeleteTask = { id -> controller.taskStore.deleteTask(id) },
                                onClearCompletedTasks = { controller.taskStore.clearCompleted() },
                                onForgetFact = { fact -> controller.memoryStore.forgetFact(fact) },
                                onDeleteNote = { id -> controller.memoryStore.deleteNote(id) },
                                onExportBackup = {
                                    backupPassphrase = ""
                                    backupDialogMode = "export"
                                },
                                onImportBackup = {
                                    runCatching { backupImportLauncher.launch(arrayOf("application/json", "text/*")) }
                                },
                                onOpenKnowledgeGraph = { route = Route.KNOWLEDGE },
                                onOpenMemoryVault = { route = Route.MEMORY_VAULT },
                                onClearAll = { controller.memoryStore.clearAll() },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab
                            )

                            Route.MEMORY_VAULT -> com.jarvis.assistant.core.agentic.ui.MemoryVaultScreen(
                                onBack = { route = Route.MEMORY }
                            )

                            Route.AGI_HUB -> com.jarvis.assistant.agi.ui.AgiCommandHubScreen(
                                onRunWorkflow = { tplId -> controller.runWorkflowTemplate(tplId) },
                                onIndexRag = { controller.indexPersonalRagNow() },
                                onBack = { route = Route.HOME },
                                onOpenFileManager = { route = Route.FILE_MANAGER },
                                onOpenSmartGallery = { route = Route.SMART_GALLERY },
                                onOpenStorageBrain = { route = Route.STORAGE_BRAIN },
                                onOpenPhantom = { route = Route.PHANTOM_ROOM }
                            )

                            Route.FILE_MANAGER -> com.jarvis.assistant.system.filemanager.ui.FileManagerScreen(
                                onBack = { route = Route.AGI_HUB }
                            )

                            Route.SMART_GALLERY -> com.jarvis.assistant.media.gallery.ui.SmartGalleryScreen(
                                onBack = { route = Route.AGI_HUB }
                            )

                            Route.STORAGE_BRAIN -> com.jarvis.assistant.system.storage.ui.StorageBrainScreen(
                                onBack = { route = Route.AGI_HUB },
                                onOpenFileManager = { route = Route.FILE_MANAGER }
                            )

                            Route.PHANTOM_ROOM -> com.jarvis.assistant.phantom.ui.IntelligenceRoomScreen(
                                onBack = { route = Route.AGI_HUB }
                            )

                            Route.HYBRID_CHAT -> com.jarvis.assistant.ui.chat.HybridChatScreen(
                                onBack = { route = Route.HOME },
                                onStartVoiceTurn = { controller.toggleManualSession() },
                                onStartLiveVision = {
                                    com.jarvis.assistant.live.GeminiLiveMultimodalSession.start(
                                        com.jarvis.assistant.live.GeminiLiveMultimodalSession.FeedMode.CAMERA_LIVE
                                    )
                                    route = Route.VISION
                                },
                                onSubmitText = { text -> controller.runOfflineCommand(text) }
                            )

                            Route.ASSIST_OVERLAY -> com.jarvis.assistant.assist.FridayAssistOverlaySheet(
                                onDismiss = { route = Route.HOME },
                                onShareScreenLive = {
                                    com.jarvis.assistant.live.GeminiLiveMultimodalSession.start(
                                        com.jarvis.assistant.live.GeminiLiveMultimodalSession.FeedMode.SCREEN_SHARE_LIVE
                                    )
                                    if (!sessionActive) controller.toggleManualSession()
                                    route = Route.VISION
                                },
                                onOpenAttach = { route = Route.VISION },
                                onOpenTypingChat = { route = Route.HYBRID_CHAT },
                                onQuickVoice = {
                                    if (!sessionActive) controller.toggleManualSession()
                                    route = Route.HOME
                                },
                                onStartLive = {
                                    com.jarvis.assistant.live.GeminiLiveMultimodalSession.start(
                                        com.jarvis.assistant.live.GeminiLiveMultimodalSession.FeedMode.CAMERA_LIVE
                                    )
                                    if (!sessionActive) controller.toggleManualSession()
                                    route = Route.VISION
                                }
                            )

                            Route.SKILLS -> SkillsView(
                                skills = savedSkills,
                                schedules = skillSchedules,
                                onDeleteSkill = { name -> controller.skillStore.deleteSkill(name) },
                                onCancelSchedule = { id -> controller.skillScheduleStore.cancelSchedule(id) },
                                onClearAll = { controller.skillStore.clearAll() },
                                onOpenActivityTab = {
                                    historyReturnRoute = Route.SKILLS
                                    route = Route.HISTORY
                                },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab
                            )

                            Route.HISTORY -> {
                                var refreshKey by remember { mutableStateOf(0) }
                                val auditSnapshot = remember(transcriptEntries, refreshKey) {
                                    controller.getAuditSnapshot()
                                }
                                val recentTurns = remember(transcriptEntries, refreshKey) {
                                    controller.recentConversationStore.getRecentTurns(maxTurns = 12)
                                }
                                ActivityView(
                                    transcript = transcriptEntries,
                                    auditLog = auditSnapshot,
                                    onClear = {
                                        controller.clearHistory()
                                        refreshKey++
                                    },
                                    onOpenSkillsTab = { route = Route.SKILLS },
                                    onBack = { route = historyReturnRoute },
                                    onSelectNavTab = navigateTab,
                                    recentTurns = recentTurns,
                                    sessionActive = sessionActive,
                                    micMuted = micMuted,
                                    audioLevel = audioLevel,
                                    activeToolLabel = activeToolLabel,
                                    activeModelShortLabel = activeModelChip,
                                    onToggleSession = { controller.toggleManualSession() },
                                    onToggleMute = { controller.toggleMicMute() },
                                    onOpenWorkflow = { route = Route.WORKFLOW },
                                    onOpenSchedule = { route = Route.SCHEDULE },
                                    recentDocs = recentDocs,
                                    onOpenDocument = { doc -> com.jarvis.assistant.documents.DocumentStorage.openDocument(this@MainActivity, doc) },
                                    onShareDocument = { doc -> com.jarvis.assistant.documents.DocumentStorage.shareDocument(this@MainActivity, doc) },
                                    onSendDocWhatsApp = { doc -> com.jarvis.assistant.whatsapp.WhatsAppHelper.sendDocument(this@MainActivity, doc, caption = doc.title) }
                                )
                            }

                            Route.VISION -> VisionView(
                                accessibilityEnabled = com.jarvis.assistant.service.JarvisAccessibilityService.instance != null,
                                geminiApiKey = controller.prefs.getApiKey().orEmpty(),
                                onStartVoiceVision = { hint ->
                                    controller.setSharedItem(hint, sourceLabel = "Lens Vision")
                                    route = Route.HOME
                                    if (!sessionActive) controller.toggleManualSession()
                                },
                                onAskVoiceWithContext = { ctx ->
                                    controller.setSharedItem(ctx, sourceLabel = "Lens Vision")
                                    route = Route.HOME
                                    if (!sessionActive) controller.toggleManualSession()
                                },
                                onSaveNote = { text -> controller.memoryStore.saveNote(text) },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab
                            )

                            Route.WORKFLOW -> WorkflowView(
                                auditLog = controller.getAuditSnapshot(),
                                activeModelShortLabel = activeModelChip,
                                activeToolLabel = activeToolLabel,
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab
                            )

                            Route.PROACTIVE -> ProactiveView(
                                lowBatteryEnabled = proactiveLowBattery,
                                morningEnabled = proactiveMorning,
                                urgentBurstEnabled = proactiveUrgentBurst,
                                quietHoursEnabled = proactiveQuietHours,
                                callBriefingEnabled = callBriefingEnabled,
                                commuteModeEnabled = commuteModeEnabled,
                                focusActive = focusActive,
                                focusLabel = focusLabel,
                                savedModes = savedModes,
                                activeModeName = activeModeName,
                                vipContacts = vipContacts,
                                contactAliases = contactAliases,
                                onToggleLowBattery = { controller.prefs.setProactiveLowBatteryEnabled(it) },
                                onToggleMorning = { controller.prefs.setProactiveMorningEnabled(it) },
                                onToggleUrgentBurst = { controller.prefs.setProactiveUrgentBurstEnabled(it) },
                                onToggleQuietHours = { controller.prefs.setProactiveQuietHoursEnabled(it) },
                                onToggleCallBriefing = { enabled ->
                                    controller.prefs.setCallBriefingEnabled(enabled)
                                    if (enabled) {
                                        permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.READ_PHONE_STATE,
                                                Manifest.permission.READ_CALL_LOG,
                                                Manifest.permission.READ_CONTACTS
                                            )
                                        )
                                    }
                                },
                                onToggleCommuteMode = { enabled ->
                                    controller.prefs.setCommuteModeEnabled(enabled)
                                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                                    }
                                },
                                onToggleFocusSession = {
                                    if (focusActive) {
                                        com.jarvis.assistant.tools.FocusCoachHelper.stopFocus(controller.prefs)
                                    } else {
                                        com.jarvis.assistant.tools.FocusCoachHelper.startFocus(controller.prefs, 45, "Deep Focus")
                                    }
                                },
                                onDeleteMode = { name -> controller.modeStore.deleteMode(name) },
                                onRemoveVip = { name -> controller.contactStore.removeVip(name) },
                                onRemoveAlias = { alias -> controller.contactStore.deleteAlias(alias) },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab
                            )

                            Route.PRIVACY -> SecurityCenterScreen(
                                viewModel = securityVm,
                                hasApiKey = hasApiKey,
                                docsFolderUri = docsFolderUri,
                                onPickDocsFolder = { runCatching { docsFolderLauncher.launch(null) } },
                                onClearDocsFolder = { controller.prefs.setDocsFolderUri(null) },
                                onRunDiagnostics = { controller.runDiagnosticsSummary() },
                                onBack = { route = Route.SETTINGS },
                                onOpenScanners = { route = Route.SECURITY_SCANNERS },
                                onOpenPermissionAudit = { route = Route.PERMISSION_AUDIT },
                                onTriggerLockdown = { LockdownController.activate(this@MainActivity, securityVm) },
                                onOpenVoiceProfiles = { route = Route.VOICE_PROFILES },
                                onOpenSentryGuard = { route = Route.SENTRY_GUARD }
                            )

                            Route.PERMISSION_AUDIT -> PermissionAuditScreen(
                                viewModel = securityVm,
                                onBack = { route = Route.PRIVACY }
                            )

                            Route.SECURITY_SCANNERS -> ScannersSheet(
                                viewModel = securityVm,
                                prefs = controller.prefs,
                                onBack = { route = Route.PRIVACY }
                            )

                            Route.VOICE_PROFILES -> com.jarvis.assistant.security.voiceid.ui.VoiceProfilesScreen(
                                onBack = { route = Route.PRIVACY }
                            )

                            Route.SENTRY_GUARD -> com.jarvis.assistant.security.sentry.ui.SentryGuardScreen(
                                onBack = { route = Route.PRIVACY }
                            )

                            Route.CONTEXT_AUTOMATION -> ContextAutomationScreen(
                                viewModel = contextVm,
                                onBack = { route = Route.ROUTINES }
                            )

                            Route.ACCESSIBILITY_EXPLAINER -> AccessibilityExplainerView(
                                onBack = { route = Route.SETTINGS }
                            )

                            Route.FOCUS -> FocusModeView(
                                focusActive = focusActive,
                                focusLabel = focusLabel,
                                focusEndMs = controller.prefs.getFocusEndMs(),
                                onStartFocus = { minutes, label ->
                                    com.jarvis.assistant.tools.FocusCoachHelper.startFocus(controller.prefs, minutes, label)
                                },
                                onStopFocus = {
                                    com.jarvis.assistant.tools.FocusCoachHelper.stopFocus(controller.prefs)
                                },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab
                            )

                            Route.MEDIA -> MediaView(
                                onMediaAction = { action -> controller.sendMediaAction(action) },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab
                            )

                            Route.CONNECTED_APPS -> ConnectedAppsView(
                                onBack = { route = Route.SETTINGS },
                                onSelectNavTab = navigateTab
                            )

                            Route.AUTOMATION -> AutomationView(
                                lowBatteryEnabled = proactiveLowBattery,
                                morningEnabled = proactiveMorning,
                                commuteModeEnabled = commuteModeEnabled,
                                drivingModeEnabled = drivingModeEnabled,
                                quietHoursEnabled = proactiveQuietHours,
                                callBriefingEnabled = callBriefingEnabled,
                                savedModes = savedModes,
                                activeModeName = activeModeName,
                                schedules = skillSchedules,
                                onToggleLowBattery = { controller.prefs.setProactiveLowBatteryEnabled(it) },
                                onToggleMorning = { controller.prefs.setProactiveMorningEnabled(it) },
                                onToggleCommuteMode = { enabled ->
                                    controller.prefs.setCommuteModeEnabled(enabled)
                                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        permissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                                    }
                                },
                                onToggleDrivingMode = { controller.toggleDrivingMode() },
                                onToggleQuietHours = { controller.prefs.setProactiveQuietHoursEnabled(it) },
                                onToggleCallBriefing = { enabled ->
                                    controller.prefs.setCallBriefingEnabled(enabled)
                                    if (enabled) {
                                        permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.READ_PHONE_STATE,
                                                Manifest.permission.READ_CALL_LOG,
                                                Manifest.permission.READ_CONTACTS
                                            )
                                        )
                                    }
                                },
                                onCancelSchedule = { id -> controller.skillScheduleStore.cancelSchedule(id) },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab
                            )

                            Route.TELEMETRY -> SystemTelemetryView(
                                onBack = { route = Route.SETTINGS },
                                onSelectNavTab = navigateTab
                            )

                            Route.TASKS -> TasksView(
                                tasks = savedTasks,
                                onAddTask = { title, goal -> controller.taskStore.addTask(title, goal) },
                                onToggleTask = { id, done -> controller.taskStore.setTaskDone(id, done) },
                                onDeleteTask = { id -> controller.taskStore.deleteTask(id) },
                                onClearCompleted = { controller.taskStore.clearCompleted() },
                                onBack = { route = Route.SCHEDULE },
                                onSelectNavTab = navigateTab
                            )

                            Route.REMINDERS -> {
                                var reminderRefresh by remember { mutableStateOf(0) }
                                val upcomingReminders = remember(reminderRefresh) {
                                    controller.reminderStore.listUpcoming()
                                }
                                RemindersView(
                                    reminders = upcomingReminders,
                                    onAddReminder = { text, triggerAtMs ->
                                        controller.reminderStore.scheduleReminder(text, triggerAtMs)
                                        reminderRefresh++
                                    },
                                    onCancelReminder = { id ->
                                        controller.reminderStore.cancelReminder(id)
                                        reminderRefresh++
                                    },
                                    onBack = { route = Route.SCHEDULE },
                                    onSelectNavTab = navigateTab
                                )
                            }

                            Route.PROFILE -> ProfilePreferencesView(
                                userName = userName,
                                selectedLanguage = selectedLanguage,
                                selectedPersona = selectedPersona,
                                selectedVoice = selectedVoice,
                                wakeWordEnabled = wakeWordEnabled,
                                soundFxEnabled = soundFxEnabled,
                                isDarkTheme = isDark,
                                onSaveName = { name -> controller.prefs.setUserName(name) },
                                onCycleLanguage = {
                                    val langs = JarvisConstants.SUPPORTED_LANGUAGES
                                    val idx = langs.indexOfFirst { it.equals(selectedLanguage, ignoreCase = true) }
                                    controller.prefs.setLanguage(langs[(idx + 1) % langs.size])
                                },
                                onCyclePersona = {
                                    val personas = JarvisConstants.SUPPORTED_PERSONAS
                                    val idx = personas.indexOfFirst { it.equals(selectedPersona, ignoreCase = true) }
                                    controller.prefs.setPersona(personas[(idx + 1) % personas.size])
                                },
                                onOpenVoicePicker = { route = Route.VOICE_PICKER },
                                onToggleWakeWord = { enabled ->
                                    controller.prefs.setWakeWordEnabled(enabled)
                                    controller.syncWakeWordServiceState()
                                },
                                onToggleSoundFx = { enabled -> controller.setSoundFxEnabled(enabled) },
                                onToggleTheme = { dark ->
                                    controller.prefs.setDarkTheme(dark)
                                    themePrefs.setThemeId(
                                        if (dark) com.jarvis.assistant.ui.theme.FridayThemeId.OBSIDIAN_CRIMSON
                                        else com.jarvis.assistant.ui.theme.FridayThemeId.ARCTIC_LIGHT
                                    )
                                },
                                onReplayOnboarding = { route = Route.ONBOARDING },
                                onBack = { route = Route.SETTINGS },
                                onSelectNavTab = navigateTab
                            )

                            Route.ONBOARDING -> OnboardingFlowView(
                                selectedVoice = selectedVoice,
                                wakeWordEnabled = wakeWordEnabled,
                                initialGeminiKey = controller.prefs.getApiKey().orEmpty(),
                                selectedModelId = controller.prefs.getGeminiLiveModel(),
                                onSelectVoice = { voice -> controller.prefs.setVoice(voice) },
                                onToggleWakeWord = { enabled ->
                                    controller.prefs.setWakeWordEnabled(enabled)
                                    controller.syncWakeWordServiceState()
                                },
                                onSaveGeminiKey = { key -> controller.prefs.setApiKey(key) },
                                onRequestPermissions = { perms -> permissionLauncher.launch(perms) },
                                onComplete = {
                                    controller.prefs.setOnboardingDone(true)
                                    route = Route.HOME
                                }
                            )

                            Route.VOICE_STATES -> VoiceStatesView(
                                orbState = orbState,
                                audioLevel = audioLevel,
                                micMuted = micMuted,
                                speakerEnabled = speakerEnabled,
                                liveCaption = liveCaption,
                                activeToolLabel = activeToolLabel,
                                activeModelLabel = activeModelChip,
                                transcript = transcriptEntries,
                                onToggleMute = { controller.toggleMicMute() },
                                onToggleSpeaker = { controller.toggleSpeaker() },
                                onStopOrToggleSession = {
                                    controller.toggleManualSession()
                                    if (sessionActive) route = Route.HOME
                                },
                                onOpenWorkflow = { route = Route.WORKFLOW },
                                onClose = { route = Route.HOME }
                            )

                            Route.ROUTINES -> RoutinesView(
                                drivingModeEnabled = drivingModeEnabled,
                                focusActive = focusActive,
                                savedSkills = savedSkills,
                                onRunRoutine = { key ->
                                    controller.runQuickRoutine(key)
                                    route = Route.HOME
                                },
                                onToggleDrivingMode = { controller.toggleDrivingMode() },
                                onOpenFocus = { route = Route.FOCUS },
                                onOpenAutomation = { route = Route.AUTOMATION },
                                onOpenSkills = { route = Route.SKILLS },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab,
                                onOpenContextAutomation = { route = Route.CONTEXT_AUTOMATION }
                            )

                            Route.NOTIFICATIONS_HUB -> NotificationsHubView(
                                reminders = controller.reminderStore.listUpcoming(),
                                drivingModeEnabled = drivingModeEnabled,
                                focusActive = focusActive,
                                focusLabel = focusLabel,
                                onOpenProactive = { route = Route.PROACTIVE },
                                onBack = { route = Route.HOME },
                                onSelectNavTab = navigateTab
                            )

                            Route.THEME_SELECTOR -> com.jarvis.assistant.ui.theme.ThemeSelectorScreen(
                                themePrefs = themePrefs,
                                activeThemeId = activeThemeId,
                                onBack = { route = Route.SETTINGS }
                            )
                        }
                    }

                    if (drawerOpen) {
                        SidebarDrawerOverlay(
                            userName = userName,
                            activeModelLabel = activeModelChip,
                            sessionActive = sessionActive,
                            onDismiss = { drawerOpen = false },
                            onOpenConversations = {
                                historyReturnRoute = Route.HOME
                                route = Route.HISTORY
                            },
                            onOpenSchedule = { route = Route.SCHEDULE },
                            onOpenFocus = { route = Route.FOCUS },
                            onOpenMedia = { route = Route.MEDIA },
                            onOpenVision = { route = Route.VISION },
                            onOpenWorkflow = { route = Route.WORKFLOW },
                            onOpenKnowledge = { route = Route.KNOWLEDGE },
                            onOpenMemory = { route = Route.MEMORY },
                            onOpenSkills = { route = Route.ROUTINES },
                            onOpenAutomation = { route = Route.AUTOMATION },
                            onOpenConnectedApps = { route = Route.CONNECTED_APPS },
                            onOpenSecurity = { openProtected(Route.PRIVACY) },
                            onOpenTelemetry = { route = Route.TELEMETRY },
                            onOpenSettings = { route = Route.SETTINGS }
                        )
                    }

                    swarmSnapshot?.let { snap ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 56.dp)
                        ) {
                            com.jarvis.assistant.agents.swarm.ui.SwarmStatusCard(
                                snapshot = snap,
                                onAbort = { com.jarvis.assistant.tools.ToolDispatcher.abortActiveSwarm() },
                                onDismiss = { com.jarvis.assistant.tools.ToolDispatcher.dismissActiveSwarm() }
                            )
                        }
                    }

                    agenticSnapshot?.let { snap ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = if (swarmSnapshot != null) 180.dp else 56.dp
                                )
                        ) {
                            com.jarvis.assistant.core.agentic.ui.AgenticPlanOverlayCard(
                                snapshot = snap,
                                onTogglePause = { agenticController.togglePause() },
                                onAbort = { agenticController.abort() },
                                onConfirmStep = { ok -> agenticController.confirmActiveStep(ok) },
                                onDismiss = { agenticController.dismiss() }
                            )
                        }
                    }

                    if (showBatteryPrompt) {
                        BatteryExemptionOverlay(
                            onAllow = {
                                controller.prefs.markBatteryPromptShown()
                                showBatteryPrompt = false
                                openBatteryExemptionSettings()
                            },
                            onDismiss = {
                                controller.prefs.markBatteryPromptShown()
                                showBatteryPrompt = false
                            }
                        )
                    }

                    val activeBackupMode = backupDialogMode
                    if (activeBackupMode != null) {
                        BackupPassphraseOverlay(
                            isExport = activeBackupMode == "export",
                            passphrase = backupPassphrase,
                            onPassphraseChange = { backupPassphrase = it },
                            onConfirm = {
                                val pass = backupPassphrase
                                backupDialogMode = null
                                if (activeBackupMode == "export") {
                                    runCatching { backupExportLauncher.launch("friday-brain-backup.json") }
                                } else {
                                    val uri = pendingImportUri
                                    pendingImportUri = null
                                    backupPassphrase = ""
                                    if (uri != null) {
                                        val content = runCatching {
                                            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                                        }.getOrNull().orEmpty()
                                        controller.importBrainBackup(content, pass)
                                            .onSuccess { msg -> backupStatusMessage = msg }
                                            .onFailure { err -> backupStatusMessage = err.message ?: "Restore failed." }
                                    }
                                }
                            },
                            onDismiss = {
                                backupDialogMode = null
                                backupPassphrase = ""
                                pendingImportUri = null
                            }
                        )
                    }

                    val activeBackupMsg = backupStatusMessage
                    if (activeBackupMsg != null) {
                        BackupStatusOverlay(
                            message = activeBackupMsg,
                            onDismiss = { backupStatusMessage = null }
                        )
                    }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == "com.jarvis.assistant.ACTION_ASSIST_OVERLAY") {
            openAssistOverlayRequested = true
            return
        }
        handleIncomingShare(intent)
    }

    private fun handleIncomingShare(intent: Intent?) {
        val data = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && data != null &&
            data.scheme == "com.jarvis.assistant" && data.host == "oauth2redirect"
        ) {
            val auth = com.jarvis.assistant.google_workspace.GoogleAuthManager.getInstance(applicationContext)
            Thread {
                runCatching {
                    kotlinx.coroutines.runBlocking { auth.handleRedirectUri(data) }
                }
            }.start()
            return
        }
        if (intent?.action != Intent.ACTION_SEND) return
        val type = intent.type.orEmpty()
        when {
            type.startsWith("text/") -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                if (text.isNotBlank()) {
                    controller.setSharedItem(rawText = text, sourceLabel = "Shared")
                }
            }
            type.startsWith("image/") -> {
                @Suppress("DEPRECATION")
                val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (uri != null) {
                    controller.setSharedItem(
                        rawText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty(),
                        imageUri = uri.toString(),
                        sourceLabel = "Shared Image"
                    )
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) {
            val disarmed = runCatching {
                com.jarvis.assistant.security.sentry.SentryGuardController
                    .getInstance(applicationContext)
                    .onVolumeDownPressed()
            }.getOrDefault(false)
            if (disarmed) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        controller.syncWakeWordServiceState()
        val vm = SecurityViewModel.getInstance(applicationContext)
        if (vm.vault.getBoolean(com.jarvis.assistant.security.data.local.EncryptedVaultManager.TOGGLE_SCAM_SHIELD, true)) {
            Thread {
                runCatching {
                    com.jarvis.assistant.security.services.ScamShieldMonitor.runAudit(applicationContext, vm)
                }
            }.start()
        }
    }

    private fun requestStartupPermissions() {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            controller.syncWakeWordServiceState()
            maybeShowBatteryPrompt()
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun maybeShowBatteryPrompt() {
        if (!controller.prefs.isWakeWordEnabled() || controller.prefs.hasShownBatteryPrompt()) {
            return
        }
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            showBatteryPrompt = true
        } else {
            controller.prefs.markBatteryPromptShown()
        }
    }

    @SuppressLint("BatteryLife")
    private fun openBatteryExemptionSettings() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }
}

@Composable
private fun BatteryExemptionOverlay(
    onAllow: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalJarvisPalette.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(20.dp))
                .padding(22.dp)
        ) {
            Text(
                text = "Background Wake Word",
                style = JarvisTypography.titleLight,
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Allow unrestricted battery use so Friday can keep listening for \"Hey Friday\" when the screen is off.",
                style = JarvisTypography.bodyLight,
                color = palette.secondary
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "Later",
                        style = JarvisTypography.labelLarge,
                        color = palette.secondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accentBlue)
                        .clickable(onClick = onAllow)
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "Allow",
                        style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupPassphraseOverlay(
    isExport: Boolean,
    passphrase: String,
    onPassphraseChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(20.dp))
                .padding(22.dp)
        ) {
            Text(
                text = if (isExport) "Export Encrypted Backup" else "Restore Encrypted Backup",
                style = JarvisTypography.titleLight,
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Enter a passphrase (min 6 chars) to encrypt/decrypt your memories, notes, tasks, aliases, VIPs, and modes with AES-256-GCM.",
                style = JarvisTypography.bodySmall,
                color = palette.secondary
            )
            Spacer(modifier = Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.background)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (passphrase.isEmpty()) {
                    Text(
                        text = "Passphrase",
                        style = JarvisTypography.bodyLight,
                        color = palette.secondary
                    )
                }
                androidx.compose.foundation.text.BasicTextField(
                    value = passphrase,
                    onValueChange = onPassphraseChange,
                    singleLine = true,
                    textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(palette.cyan),
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(text = "Cancel", style = JarvisTypography.labelLarge, color = palette.secondary)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accentBlue)
                        .clickable(onClick = onConfirm)
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = if (isExport) "Choose File" else "Restore",
                        style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupStatusOverlay(
    message: String,
    onDismiss: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(20.dp))
                .padding(22.dp)
        ) {
            Text(text = "Encrypted Backup", style = JarvisTypography.titleLight, color = palette.primary)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = message, style = JarvisTypography.bodyLight, color = palette.secondary)
            Spacer(modifier = Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accentBlue)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "OK",
                        style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                }
            }
        }
    }
}
