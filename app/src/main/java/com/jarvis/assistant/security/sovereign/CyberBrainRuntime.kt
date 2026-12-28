package com.jarvis.assistant.security.sovereign

import android.content.Context
import com.jarvis.assistant.security.agi.AdaptiveTrustEngine
import com.jarvis.assistant.security.agi.BehavioralBaselineEngine
import com.jarvis.assistant.security.agi.SelfHealingGuard
import com.jarvis.assistant.security.agi.SocialEngineeringDetector
import com.jarvis.assistant.security.agi.ThreatCorrelationAgent
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.hardening.DeviceLockGate
import com.jarvis.assistant.security.services.WifiSecurityMonitor
import com.jarvis.assistant.security.ui.SecurityViewModel
import com.jarvis.assistant.security.voiceid.ml.ActiveSpeakerGate
import com.jarvis.assistant.service.JarvisProactiveEngine
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Central autonomous runtime coordinator for v9.0 (Cyber Brain) & v9.5 (Sovereign Brain).
 * Connects live OS telemetry, notification streams, external tool reads, and tool dispatch gates
 * without polling loops or extra API token spend.
 */
object CyberBrainRuntime {

    private const val PREFS_NAME = "friday_cyber_runtime"
    private const val KEY_INCIDENT_PREFIX = "inc_ts_"
    private const val INCIDENT_COOLDOWN_MS = 30 * 60_000L
    private const val SCAM_COOLDOWN_MS = 15 * 60_000L
    private const val AUDIT_DEDUP_MS = 10_000L
    const val SESSION_TAINT_TTL_MS = 120_000L

    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "friday-cyber-runtime").apply { isDaemon = true }
    }

    private val scamCooldowns = ConcurrentHashMap<String, Long>()
    private val auditDedup = ConcurrentHashMap<String, Long>()

    @Volatile
    private var lastExternalReadAtMs: Long = 0L

    @Volatile
    private var lastExternalOrigin: String = ""

    data class DispatchPolicyResult(
        val allowed: Boolean,
        val module: String = "",
        val errorCode: String = "",
        val actionTaken: String = "",
        val taintLabel: String = "",
        val reason: String = ""
    )

    fun refreshTrustAndCorrelateAsync(
        context: Context,
        extraSignalType: String? = null,
        extraDetail: String = "",
        extraSeverity: String = SecuritySeverity.INFO
    ) {
        val appContext = context.applicationContext
        worker.execute {
            runCatching {
                refreshTrustAndCorrelateSync(appContext, extraSignalType, extraDetail, extraSeverity)
            }
        }
    }

    fun refreshTrustAndCorrelateSync(
        context: Context,
        extraSignalType: String? = null,
        extraDetail: String = "",
        extraSeverity: String = SecuritySeverity.INFO
    ) {
        val appContext = context.applicationContext
        val nowMs = System.currentTimeMillis()
        val dao = SecurityDatabase.getInstance(appContext).dao
        val trustedWifis = dao.trustedWifiFlow.value
        val wifiReport = runCatching {
            WifiSecurityMonitor.inspectCurrentWifi(appContext, trustedWifis)
        }.getOrNull()

        val trustedWifiOk = computeWifiTrusted(
            connected = wifiReport?.connected == true,
            riskLevel = wifiReport?.riskLevel ?: "UNKNOWN",
            isEvilTwin = wifiReport?.isEvilTwinSuspected == true,
            isCaptivePortal = wifiReport?.isCaptivePortal == true,
            ssid = wifiReport?.ssid.orEmpty(),
            trustedSsids = trustedWifis.map { it.ssid }.toSet()
        )
        val deviceSecure = DeviceLockGate.isDeviceSecure(appContext)
        val ownerVoiceOk = ActiveSpeakerGate.isOwnerVerifiedOrBypassed(appContext, nowMs)

        val dayLogs = dao.getRecentLogs(days = 1)
        val windowLogs = dayLogs.filter { nowMs - it.timestamp in 0L..ThreatCorrelationAgent.WINDOW_MS }
        val usbOrTamperWarning = windowLogs.any { log ->
            !log.isResolved &&
                (
                    log.category == SecurityCategory.USB ||
                        log.title.contains("integrity", ignoreCase = true) ||
                        log.title.contains("camera", ignoreCase = true) ||
                        log.title.contains("microphone", ignoreCase = true)
                    ) &&
                (log.severity == SecuritySeverity.HIGH || log.severity == SecuritySeverity.CRITICAL)
        }
        val unresolvedHighCount = dayLogs.count { log ->
            !log.isResolved && (log.severity == SecuritySeverity.HIGH || log.severity == SecuritySeverity.CRITICAL)
        }

        val cal = Calendar.getInstance()
        BehavioralBaselineEngine.getInstance(appContext).recordObservation(
            bssid = wifiReport?.bssid?.takeIf { it.isNotBlank() },
            hourOfDay = cal.get(Calendar.HOUR_OF_DAY)
        )

        AdaptiveTrustEngine.evaluate(
            trustedWifi = trustedWifiOk,
            voiceIdVerified = ownerVoiceOk,
            deviceLockSecure = deviceSecure,
            noSuspiciousUsbOrCapture = !usbOrTamperWarning,
            cleanRecentTimeline = unresolvedHighCount == 0
        )

        val signals = mapSecurityLogsToSignals(windowLogs, nowMs, ThreatCorrelationAgent.WINDOW_MS).toMutableList()
        if (!extraSignalType.isNullOrBlank()) {
            signals.add(
                ThreatCorrelationAgent.SignalEvent(
                    type = extraSignalType,
                    detail = extraDetail,
                    severity = extraSeverity,
                    timestampMs = nowMs
                )
            )
        }
        if (wifiReport?.isEvilTwinSuspected == true) {
            signals.add(ThreatCorrelationAgent.SignalEvent(type = "evil_twin unknown_bssid", detail = wifiReport.summary, severity = "HIGH", timestampMs = nowMs))
        }
        if (wifiReport?.isCaptivePortal == true) {
            signals.add(ThreatCorrelationAgent.SignalEvent(type = "captive_portal", detail = wifiReport.summary, severity = "MEDIUM", timestampMs = nowMs))
        }

        val incidents = ThreatCorrelationAgent.correlate(signals, nowMs = nowMs)
        if (incidents.isNotEmpty()) {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            for (inc in incidents) {
                val key = KEY_INCIDENT_PREFIX + inc.title.hashCode()
                val lastFired = prefs.getLong(key, 0L)
                if (nowMs - lastFired < INCIDENT_COOLDOWN_MS) continue
                prefs.edit().putLong(key, nowMs).apply()

                val outcome = SelfHealingGuard.executeAutoSafeContainment(appContext, inc, armSentryIfTamper = true)
                logDecisionDeduped(
                    context = appContext,
                    record = DecisionAuditTrail.DecisionRecord(
                        module = "SelfHealingGuard",
                        actionTaken = "CONTAIN_${inc.severity}",
                        confidence = 0.90f,
                        taintLevel = SwarmTrustGate.TaintLevel.TRUSTED_LOCAL.name,
                        reasoningSummary = "${inc.title}: ${outcome.autoActionsExecuted.joinToString("; ")}",
                        evidenceIds = inc.linkedEventIds.joinToString(",")
                    ),
                    nowMs = nowMs
                )
                dao.insertLog(
                    SecurityLogEntity(
                        timestamp = nowMs,
                        category = SecurityCategory.LOCKDOWN,
                        severity = inc.severity,
                        title = inc.title,
                        details = "${inc.explanation} Auto-contained: ${outcome.autoActionsExecuted.joinToString(", ")}",
                        isResolved = false
                    )
                )
                runCatching { SecurityViewModel.getInstance(appContext).recomputeScore() }
                JarvisProactiveEngine.postSecurityAlert(
                    context = appContext,
                    notifId = 5300 + (inc.title.hashCode() and 0xFF),
                    title = "Cyber Brain Alert: ${inc.title}",
                    body = "${inc.explanation} Session locked to STRICT posture."
                )
            }
        }
    }

    /**
     * Offloads live notification inspection onto background thread:
     * runs AdversarialPromptShield + SocialEngineeringDetector + AppTrafficWatch baseline.
     */
    fun onLiveNotification(
        context: Context,
        packageName: String,
        appLabel: String,
        title: String,
        text: String
    ) {
        val appContext = context.applicationContext
        val combined = "$title $text".trim()
        worker.execute {
            runCatching {
                com.jarvis.assistant.security.telemetry.AppTrafficWatch.onNotificationArrived(appContext)
                if (combined.length < 12) return@runCatching
                val nowMs = System.currentTimeMillis()
                val shield = AdversarialPromptShield.inspectAndRecord(appContext, "notif:$packageName", combined)
                val dao = SecurityDatabase.getInstance(appContext).dao
                if (shield.blocked) {
                    dao.insertLog(
                        SecurityLogEntity(
                            timestamp = nowMs,
                            category = SecurityCategory.PHISHING,
                            severity = SecuritySeverity.HIGH,
                            title = "Blocked prompt-injection in $appLabel",
                            details = shield.reason,
                            isResolved = false
                        )
                    )
                    refreshTrustAndCorrelateSync(appContext, extraSignalType = "prompt_injection", extraDetail = shield.reason, extraSeverity = SecuritySeverity.HIGH)
                }

                val scamEnabled = EncryptedVaultManager(appContext).getBoolean(EncryptedVaultManager.TOGGLE_SCAM_SHIELD, true)
                if (!scamEnabled) return@runCatching

                val report = SocialEngineeringDetector.analyze(combined)
                if (report.isScamLikely) {
                    val cdKey = "${packageName}:${title.take(30).lowercase(Locale.US)}"
                    val lastAlert = scamCooldowns[cdKey] ?: 0L
                    if (nowMs - lastAlert >= SCAM_COOLDOWN_MS) {
                        scamCooldowns[cdKey] = nowMs
                        dao.insertLog(
                            SecurityLogEntity(
                                timestamp = nowMs,
                                category = SecurityCategory.BANKING_SHIELD,
                                severity = SecuritySeverity.HIGH,
                                title = "Scam pressure alert ($appLabel)",
                                details = report.guidance,
                                isResolved = false
                            )
                        )
                        logDecisionDeduped(
                            context = appContext,
                            record = DecisionAuditTrail.DecisionRecord(
                                module = "SocialEngineeringDetector",
                                actionTaken = "FLAG_SCAM_LIKELY",
                                confidence = (report.riskScore / 100f).coerceIn(0f, 1f),
                                taintLevel = SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL.name,
                                reasoningSummary = "${report.triggeredAxes.joinToString("+") { it.label }}: ${report.guidance}"
                            ),
                            nowMs = nowMs
                        )
                        runCatching { SecurityViewModel.getInstance(appContext).recomputeScore() }
                        JarvisProactiveEngine.postSecurityAlert(
                            context = appContext,
                            notifId = 5400 + (cdKey.hashCode() and 0xFF),
                            title = "F.R.I.D.A.Y. Scam Warning ($appLabel)",
                            body = report.guidance
                        )
                    }
                }
            }
        }
    }

    /**
     * Marks the active voice session as recently exposed to UNTRUSTED_EXTERNAL data
     * and inspects external tool text via AdversarialPromptShield.
     */
    fun inspectExternalToolOutput(
        context: Context,
        toolName: String,
        outputText: String
    ): AdversarialPromptShield.ShieldVerdict? {
        if (SwarmTrustGate.classifyOrigin(toolName) != SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL) {
            return null
        }
        lastExternalReadAtMs = System.currentTimeMillis()
        lastExternalOrigin = toolName
        if (outputText.isBlank()) return null
        return AdversarialPromptShield.inspectAndRecord(context.applicationContext, "tool:$toolName", outputText)
    }

    fun activeSessionTaint(nowMs: Long = System.currentTimeMillis()): SwarmTrustGate.TaintLevel {
        val last = lastExternalReadAtMs
        return if (last > 0L && nowMs - last in 0L..SESSION_TAINT_TTL_MS) {
            SwarmTrustGate.TaintLevel.UNTRUSTED_EXTERNAL
        } else {
            SwarmTrustGate.TaintLevel.TRUSTED_LOCAL
        }
    }

    fun clearSessionTaint() {
        lastExternalReadAtMs = 0L
        lastExternalOrigin = ""
    }

    /**
     * Enforces DynamicScopeLimiter + SwarmTrustGate at dispatch time and logs blocks to DecisionAuditTrail.
     */
    fun evaluateDispatchPolicy(
        context: Context,
        toolName: String,
        userConfirmed: Boolean,
        busTaint: SwarmTrustGate.TaintLevel = SwarmTrustGate.TaintLevel.TRUSTED_LOCAL,
        nowMs: Long = System.currentTimeMillis()
    ): DispatchPolicyResult {
        val posture = AdaptiveTrustEngine.state.value.posture
        val sessTaint = activeSessionTaint(nowMs)
        val verdict = evaluateDispatchGatePolicy(
            toolName = toolName,
            posture = posture,
            busTaint = busTaint,
            sessionTaint = sessTaint,
            userConfirmed = userConfirmed
        )
        if (!verdict.allowed) {
            logDecisionDeduped(
                context = context.applicationContext,
                record = DecisionAuditTrail.DecisionRecord(
                    module = verdict.module,
                    actionTaken = verdict.actionTaken,
                    confidence = 0.94f,
                    taintLevel = verdict.taintLabel,
                    reasoningSummary = verdict.reason
                ),
                nowMs = nowMs
            )
        }
        return verdict
    }

    private fun logDecisionDeduped(
        context: Context,
        record: DecisionAuditTrail.DecisionRecord,
        nowMs: Long
    ) {
        val dedupKey = "${record.module}:${record.actionTaken}"
        val prev = auditDedup[dedupKey] ?: 0L
        if (nowMs - prev < AUDIT_DEDUP_MS) return
        auditDedup[dedupKey] = nowMs
        runCatching { DecisionAuditTrail.getInstance(context).log(record) }
    }

    /** Pure-Kotlin policy evaluator combining DynamicScopeLimiter and SwarmTrustGate. */
    fun evaluateDispatchGatePolicy(
        toolName: String,
        posture: AdaptiveTrustEngine.TrustPosture,
        busTaint: SwarmTrustGate.TaintLevel,
        sessionTaint: SwarmTrustGate.TaintLevel,
        userConfirmed: Boolean
    ): DispatchPolicyResult {
        val scope = DynamicScopeLimiter.check(toolName, posture, userConfirmed)
        if (!scope.allowed) {
            return DispatchPolicyResult(
                allowed = false,
                module = "DynamicScopeLimiter",
                errorCode = "scope_${scope.scopeMode.name.lowercase(Locale.US)}",
                actionTaken = "BLOCK_${scope.scopeMode.name}_$toolName",
                taintLabel = "SESSION_${scope.scopeMode.name}",
                reason = scope.reason
            )
        }

        val effectiveTaint = if (busTaint.severityRank >= sessionTaint.severityRank) busTaint else sessionTaint
        val gate = SwarmTrustGate.evaluate(toolName, effectiveTaint, userConfirmed)
        if (!gate.allowed) {
            return DispatchPolicyResult(
                allowed = false,
                module = "SwarmTrustGate",
                errorCode = "taint_confirmation_required",
                actionTaken = "REQUIRE_CONFIRM_$toolName",
                taintLabel = effectiveTaint.name,
                reason = gate.reason
            )
        }

        return DispatchPolicyResult(allowed = true)
    }

    /** Pure-Kotlin Wi-Fi trust helper for AdaptiveTrustEngine. */
    fun computeWifiTrusted(
        connected: Boolean,
        riskLevel: String,
        isEvilTwin: Boolean,
        isCaptivePortal: Boolean,
        ssid: String,
        trustedSsids: Set<String>
    ): Boolean {
        if (!connected) return true // Cellular/offline is not penalized as untrusted Wi-Fi
        if (isEvilTwin || isCaptivePortal || riskLevel == "HIGH") return false
        if (trustedSsids.isNotEmpty() && ssid.isNotBlank() && !ssid.startsWith("Hidden")) {
            return trustedSsids.any { it.equals(ssid, ignoreCase = true) }
        }
        return riskLevel != "MEDIUM"
    }

    /** Converts SecurityLogEntity history into normalized SignalEvent tokens for ThreatCorrelationAgent. */
    fun mapSecurityLogsToSignals(
        logs: List<SecurityLogEntity>,
        nowMs: Long,
        windowMs: Long = ThreatCorrelationAgent.WINDOW_MS
    ): List<ThreatCorrelationAgent.SignalEvent> {
        return logs.filter { nowMs - it.timestamp in 0L..windowMs }.map { log ->
            val raw = "${log.category} ${log.title} ${log.details}".lowercase(Locale.US)
            val normTags = buildList {
                add(log.category.lowercase(Locale.US))
                if (raw.contains("evil twin") || raw.contains("bssid")) add("evil_twin unknown_bssid")
                if (raw.contains("captive portal") || raw.contains("dns")) add("captive_portal dns_anomaly")
                if (raw.contains("usb") || raw.contains("mtp") || raw.contains("ptp") || raw.contains("adb")) add("usb_data adb")
                if (raw.contains("sentry alert") || raw.contains("motion") || raw.contains("touch") || raw.contains("wake")) add("sentry_trigger unexpected_wake")
                if (raw.contains("accessibility") || raw.contains("listener") || raw.contains("admin") || raw.contains("overlay")) add("accessibility")
                if (raw.contains("upload") || raw.contains("exfil")) add("upload_spike")
                if (raw.contains("apk") || raw.contains("double-ext") || raw.contains("sideload") || raw.contains(".apk")) add("sideload_apk")
            }.joinToString(" ")
            ThreatCorrelationAgent.SignalEvent(
                id = "log_${log.id}",
                type = normTags,
                detail = "${log.title} ${log.details}",
                severity = log.severity,
                timestampMs = log.timestamp
            )
        }
    }
}
