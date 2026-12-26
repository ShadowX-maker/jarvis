package com.jarvis.assistant.security.data.local

/**
 * Schema entities and domain constants for F.R.I.D.A.Y. Cyber Guardian / Security Center.
 * Persisted via SecurityDatabase (SQLite) without requiring Room/KSP build plugins.
 */
object SecurityCategory {
    const val PHISHING = "PHISHING"
    const val WIFI = "WIFI"
    const val PERMISSION = "PERMISSION"
    const val GHOST_BEACON = "GHOST_BEACON"
    const val CLIPBOARD = "CLIPBOARD"
    const val BANKING_SHIELD = "BANKING_SHIELD"
    const val APK = "APK"
    const val USB = "USB"
    const val OSINT = "OSINT"
    const val LOCKDOWN = "LOCKDOWN"

    val ALL: List<String> = listOf(
        PHISHING, WIFI, PERMISSION, GHOST_BEACON, CLIPBOARD,
        BANKING_SHIELD, APK, USB, OSINT, LOCKDOWN
    )
}

object SecuritySeverity {
    const val INFO = "INFO"
    const val LOW = "LOW"
    const val MEDIUM = "MEDIUM"
    const val HIGH = "HIGH"
    const val CRITICAL = "CRITICAL"
}

data class SecurityLogEntity(
    val id: Long = 0L,
    val timestamp: Long,
    val category: String,
    val severity: String,
    val title: String,
    val details: String,
    val isResolved: Boolean = false
)

data class VipContactEntity(
    val id: Long = 0L,
    val name: String,
    val phoneNumber: String,
    val isActive: Boolean = true
)

data class BlockedAppEntity(
    val packageName: String,
    val appName: String,
    val shieldEnabled: Boolean = true
)

data class TrustedWifiEntity(
    val ssid: String,
    val expectedBssid: String,
    val encryptionType: String,
    val lastVerifiedAt: Long
)

data class ChecklistItemEntity(
    val id: String,
    val title: String,
    val isCompleted: Boolean,
    val lastCheckedAt: Long
)

data class SecurityBriefingSummary(
    val score: Int,
    val statusLabel: String,
    val activeShieldsCount: Int,
    val totalShieldsCount: Int,
    val unresolvedCriticalOrHighCount: Int,
    val vipCount: Int,
    val ghostBeaconActive: Boolean
)
