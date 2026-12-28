package com.jarvis.assistant.security.ui

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.security.data.local.BlockedAppEntity
import com.jarvis.assistant.security.data.local.ChecklistItemEntity
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.data.local.SecurityBriefingSummary
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.data.local.TrustedWifiEntity
import com.jarvis.assistant.security.data.local.VipContactEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SecurityTogglesState(
    val ghostBeaconEnabled: Boolean = false,
    val phishingGuardEnabled: Boolean = true,
    val scamShieldEnabled: Boolean = true,
    val clipboardClearEnabled: Boolean = true,
    val clipboardTimeoutSec: Int = 45,
    val wifiMonitorEnabled: Boolean = true,
    val usbGuardEnabled: Boolean = true,
    val dnsMonitorEnabled: Boolean = false,
    val fileWatcherEnabled: Boolean = true,
    val bankingShieldEnabled: Boolean = true
) {
    val activeCount: Int
        get() = listOf(
            ghostBeaconEnabled, phishingGuardEnabled, scamShieldEnabled,
            clipboardClearEnabled, wifiMonitorEnabled, usbGuardEnabled,
            dnsMonitorEnabled, fileWatcherEnabled, bankingShieldEnabled
        ).count { it }

    val totalCount: Int get() = 9
}

/**
 * Singleton StateFlow ViewModel for Cyber Guardian / Security Center.
 * Exposes live security score (0..100), SecurityBriefingSummary for HomeScreen,
 * toggles, VIP anti-theft contacts, logs, blocked apps, trusted Wi-Fi, and checklist.
 */
class SecurityViewModel private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: SecurityDatabase = SecurityDatabase.getInstance(appContext)
    val dao = database.dao
    val vault = EncryptedVaultManager(appContext)

    val recentLogs: StateFlow<List<SecurityLogEntity>> = dao.logsFlow
    val vipContacts: StateFlow<List<VipContactEntity>> = dao.vipFlow
    val blockedApps: StateFlow<List<BlockedAppEntity>> = dao.blockedAppsFlow
    val trustedWifis: StateFlow<List<TrustedWifiEntity>> = dao.trustedWifiFlow
    val checklist: StateFlow<List<ChecklistItemEntity>> = dao.checklistFlow

    private val _toggles = MutableStateFlow(loadToggles())
    val toggles: StateFlow<SecurityTogglesState> = _toggles.asStateFlow()

    private val _securityScore = MutableStateFlow(0)
    val securityScore: StateFlow<Int> = _securityScore.asStateFlow()

    private val _briefingSummary = MutableStateFlow(
        SecurityBriefingSummary(0, "Checking", 0, 9, 0, 0, false)
    )
    val briefingSummary: StateFlow<SecurityBriefingSummary> = _briefingSummary.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    init {
        recomputeScore()
    }

    fun setScanning(scanning: Boolean) {
        _isScanning.value = scanning
    }

    fun logEvent(
        category: String,
        severity: String,
        title: String,
        details: String
    ) {
        scope.launch {
            dao.insertLog(
                SecurityLogEntity(
                    timestamp = System.currentTimeMillis(),
                    category = category,
                    severity = severity,
                    title = title,
                    details = details,
                    isResolved = false
                )
            )
            recomputeScore()
            runCatching {
                com.jarvis.assistant.security.sovereign.CyberBrainRuntime.refreshTrustAndCorrelateSync(appContext)
            }
        }
    }

    fun resolveLog(id: Long) {
        scope.launch {
            dao.resolveLog(id, true)
            recomputeScore()
        }
    }

    fun clearLogs() {
        scope.launch {
            dao.clearAllLogs()
            recomputeScore()
        }
    }

    fun addVipContact(name: String, phone: String): Result<Unit> {
        val cleanName = name.trim()
        val normPhone = EncryptedVaultManager.normalizeLast10Digits(phone)
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Name is required."))
        if (normPhone.length < 7) return Result.failure(IllegalArgumentException("Enter a valid phone number."))
        if (vipContacts.value.size >= MAX_VIP_CONTACTS) {
            return Result.failure(IllegalStateException("Maximum $MAX_VIP_CONTACTS VIP contacts allowed."))
        }
        scope.launch {
            dao.upsertVip(VipContactEntity(name = cleanName, phoneNumber = phone.trim(), isActive = true))
            dao.insertLog(
                SecurityLogEntity(
                    timestamp = System.currentTimeMillis(),
                    category = SecurityCategory.GHOST_BEACON,
                    severity = SecuritySeverity.INFO,
                    title = "VIP contact added",
                    details = "$cleanName added to Ghost Beacon whitelist."
                )
            )
            recomputeScore()
        }
        return Result.success(Unit)
    }

    fun removeVipContact(id: Long) {
        scope.launch {
            dao.deleteVip(id)
            recomputeScore()
        }
    }

    fun toggleBlockedApp(packageName: String, appName: String, enabled: Boolean) {
        scope.launch {
            dao.upsertBlockedApp(BlockedAppEntity(packageName, appName, enabled))
            recomputeScore()
        }
    }

    fun trustWifi(ssid: String, bssid: String, encryption: String) {
        scope.launch {
            dao.upsertTrustedWifi(
                TrustedWifiEntity(
                    ssid = ssid.trim(),
                    expectedBssid = bssid.trim(),
                    encryptionType = encryption.trim(),
                    lastVerifiedAt = System.currentTimeMillis()
                )
            )
            recomputeScore()
        }
    }

    fun removeTrustedWifi(ssid: String) {
        scope.launch {
            dao.deleteTrustedWifi(ssid)
            recomputeScore()
        }
    }

    fun toggleChecklistItem(id: String, completed: Boolean) {
        scope.launch {
            dao.toggleChecklistItem(id, completed)
            recomputeScore()
        }
    }

    fun setToggle(key: String, enabled: Boolean) {
        vault.putBoolean(key, enabled)
        _toggles.value = loadToggles()
        recomputeScore()
    }

    fun setClipboardTimeoutSec(seconds: Int) {
        vault.setClipboardTimeoutSec(seconds)
        _toggles.value = loadToggles()
    }

    fun saveGhostBeaconTrigger(phrase: String) {
        vault.setTriggerPhrase(phrase)
        recomputeScore()
    }

    fun saveTelegramDelivery(token: String, chatId: String) {
        vault.setTelegramConfig(token, chatId)
        recomputeScore()
    }

    fun exportLogsJson(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val arr = JsonArray()
        recentLogs.value.forEach { log ->
            arr.add(
                JsonObject().apply {
                    addProperty("id", log.id)
                    addProperty("time", fmt.format(Date(log.timestamp)))
                    addProperty("category", log.category)
                    addProperty("severity", log.severity)
                    addProperty("title", log.title)
                    addProperty("details", log.details)
                    addProperty("resolved", log.isResolved)
                }
            )
        }
        return arr.toString()
    }

    fun recomputeScore() {
        val t = _toggles.value
        val vips = vipContacts.value.count { it.isActive }
        val chk = checklist.value
        val logs = recentLogs.value
        val unresolvedHigh = logs.count {
            !it.isResolved && (it.severity == SecuritySeverity.HIGH || it.severity == SecuritySeverity.CRITICAL)
        }
        val score = calculateSecurityScore(
            activeShields = t.activeCount,
            totalShields = t.totalCount,
            checklistDone = chk.count { it.isCompleted },
            checklistTotal = chk.size,
            ghostBeaconReady = t.ghostBeaconEnabled && vips > 0 && vault.hasTriggerPhrase(),
            unresolvedHighOrCritical = unresolvedHigh
        )
        _securityScore.value = score
        val status = when {
            score >= 80 -> "Strong"
            score >= 55 -> "Guarded"
            else -> "At Risk"
        }
        _briefingSummary.value = SecurityBriefingSummary(
            score = score,
            statusLabel = status,
            activeShieldsCount = t.activeCount,
            totalShieldsCount = t.totalCount,
            unresolvedCriticalOrHighCount = unresolvedHigh,
            vipCount = vips,
            ghostBeaconActive = t.ghostBeaconEnabled
        )
    }

    private fun loadToggles(): SecurityTogglesState {
        return SecurityTogglesState(
            ghostBeaconEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_GHOST_BEACON, false),
            phishingGuardEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_PHISHING_GUARD, true),
            scamShieldEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_SCAM_SHIELD, true),
            clipboardClearEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_CLIPBOARD_CLEAR, true),
            clipboardTimeoutSec = vault.getClipboardTimeoutSec(),
            wifiMonitorEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_WIFI_MONITOR, true),
            usbGuardEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_USB_GUARD, true),
            dnsMonitorEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_DNS_MONITOR, false),
            fileWatcherEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_FILE_WATCHER, true),
            bankingShieldEnabled = vault.getBoolean(EncryptedVaultManager.TOGGLE_BANKING_SHIELD, true)
        )
    }

    companion object {
        const val MAX_VIP_CONTACTS = 3

        @Volatile
        private var instance: SecurityViewModel? = null

        fun getInstance(context: Context): SecurityViewModel {
            return instance ?: synchronized(this) {
                instance ?: SecurityViewModel(context).also { instance = it }
            }
        }

        internal fun calculateSecurityScore(
            activeShields: Int,
            totalShields: Int,
            checklistDone: Int,
            checklistTotal: Int,
            ghostBeaconReady: Boolean,
            unresolvedHighOrCritical: Int
        ): Int {
            val shieldPts = if (totalShields > 0) ((activeShields.toFloat() / totalShields) * 55f).toInt() else 0
            val checklistPts = if (checklistTotal > 0) ((checklistDone.toFloat() / checklistTotal) * 30f).toInt() else 0
            val beaconPts = if (ghostBeaconReady) 15 else 0
            val penalty = (unresolvedHighOrCritical * 10).coerceAtMost(40)
            return (shieldPts + checklistPts + beaconPts - penalty).coerceIn(0, 100)
        }
    }
}
