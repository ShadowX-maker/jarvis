package com.jarvis.assistant.security.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe SQLite DAO exposing Room-style StateFlows for all 5 Cyber Guardian tables.
 */
class SecurityDao(private val dbHelper: SecurityDatabase) {

    private val lock = Any()

    private val _logsFlow = MutableStateFlow(loadRecentLogsLocked())
    val logsFlow: StateFlow<List<SecurityLogEntity>> = _logsFlow.asStateFlow()

    private val _vipFlow = MutableStateFlow(loadVipsLocked())
    val vipFlow: StateFlow<List<VipContactEntity>> = _vipFlow.asStateFlow()

    private val _blockedAppsFlow = MutableStateFlow(loadBlockedAppsLocked())
    val blockedAppsFlow: StateFlow<List<BlockedAppEntity>> = _blockedAppsFlow.asStateFlow()

    private val _trustedWifiFlow = MutableStateFlow(loadTrustedWifisLocked())
    val trustedWifiFlow: StateFlow<List<TrustedWifiEntity>> = _trustedWifiFlow.asStateFlow()

    private val _checklistFlow = MutableStateFlow(loadChecklistLocked())
    val checklistFlow: StateFlow<List<ChecklistItemEntity>> = _checklistFlow.asStateFlow()

    // --- Logs ---
    fun insertLog(entry: SecurityLogEntity): Long = synchronized(lock) {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("timestamp", entry.timestamp)
            put("category", entry.category)
            put("severity", entry.severity)
            put("title", entry.title.take(160))
            put("details", entry.details.take(1000))
            put("isResolved", if (entry.isResolved) 1 else 0)
        }
        val id = db.insert(TABLE_LOGS, null, values)
        // Prune logs older than 30 days to keep DB lean
        val cutoff = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
        db.delete(TABLE_LOGS, "timestamp < ?", arrayOf(cutoff.toString()))
        _logsFlow.value = loadRecentLogsLocked()
        id
    }

    fun getRecentLogs(days: Int = 7): List<SecurityLogEntity> = synchronized(lock) {
        val cutoff = System.currentTimeMillis() - days.coerceIn(1, 30) * 24L * 60L * 60L * 1000L
        _logsFlow.value.filter { it.timestamp >= cutoff }
    }

    fun resolveLog(id: Long, resolved: Boolean = true) = synchronized(lock) {
        val cv = ContentValues().apply { put("isResolved", if (resolved) 1 else 0) }
        dbHelper.writableDatabase.update(TABLE_LOGS, cv, "id = ?", arrayOf(id.toString()))
        _logsFlow.value = loadRecentLogsLocked()
    }

    fun clearAllLogs() = synchronized(lock) {
        dbHelper.writableDatabase.delete(TABLE_LOGS, null, null)
        _logsFlow.value = emptyList()
    }

    // --- VIP Anti-Theft Contacts (max 3 enforced at ViewModel layer) ---
    fun upsertVip(contact: VipContactEntity): Long = synchronized(lock) {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("name", contact.name.trim().take(60))
            put("phoneNumber", contact.phoneNumber.trim())
            put("isActive", if (contact.isActive) 1 else 0)
        }
        val id = if (contact.id > 0L) {
            db.update(TABLE_VIP, values, "id = ?", arrayOf(contact.id.toString()))
            contact.id
        } else {
            db.insert(TABLE_VIP, null, values)
        }
        _vipFlow.value = loadVipsLocked()
        id
    }

    fun getActiveVips(): List<VipContactEntity> = synchronized(lock) {
        _vipFlow.value.filter { it.isActive }
    }

    fun deleteVip(id: Long) = synchronized(lock) {
        dbHelper.writableDatabase.delete(TABLE_VIP, "id = ?", arrayOf(id.toString()))
        _vipFlow.value = loadVipsLocked()
    }

    // --- Blocked / Shielded Apps (Banking, Payments) ---
    fun upsertBlockedApp(app: BlockedAppEntity) = synchronized(lock) {
        val values = ContentValues().apply {
            put("packageName", app.packageName)
            put("appName", app.appName.take(80))
            put("shieldEnabled", if (app.shieldEnabled) 1 else 0)
        }
        dbHelper.writableDatabase.insertWithOnConflict(
            TABLE_BLOCKED_APPS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
        _blockedAppsFlow.value = loadBlockedAppsLocked()
    }

    fun getShieldedApps(): List<BlockedAppEntity> = synchronized(lock) {
        _blockedAppsFlow.value.filter { it.shieldEnabled }
    }

    fun deleteBlockedApp(packageName: String) = synchronized(lock) {
        dbHelper.writableDatabase.delete(TABLE_BLOCKED_APPS, "packageName = ?", arrayOf(packageName))
        _blockedAppsFlow.value = loadBlockedAppsLocked()
    }

    // --- Trusted Wi-Fi ---
    fun upsertTrustedWifi(wifi: TrustedWifiEntity) = synchronized(lock) {
        val values = ContentValues().apply {
            put("ssid", wifi.ssid)
            put("expectedBssid", wifi.expectedBssid)
            put("encryptionType", wifi.encryptionType)
            put("lastVerifiedAt", wifi.lastVerifiedAt)
        }
        dbHelper.writableDatabase.insertWithOnConflict(
            TABLE_TRUSTED_WIFI,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
        _trustedWifiFlow.value = loadTrustedWifisLocked()
    }

    fun findTrustedWifi(ssid: String): TrustedWifiEntity? = synchronized(lock) {
        _trustedWifiFlow.value.firstOrNull { it.ssid.equals(ssid, ignoreCase = true) }
    }

    fun deleteTrustedWifi(ssid: String) = synchronized(lock) {
        dbHelper.writableDatabase.delete(TABLE_TRUSTED_WIFI, "ssid = ?", arrayOf(ssid))
        _trustedWifiFlow.value = loadTrustedWifisLocked()
    }

    // --- 2FA / Security Checklist ---
    fun upsertChecklistItem(item: ChecklistItemEntity) = synchronized(lock) {
        val values = ContentValues().apply {
            put("id", item.id)
            put("title", item.title)
            put("isCompleted", if (item.isCompleted) 1 else 0)
            put("lastCheckedAt", item.lastCheckedAt)
        }
        dbHelper.writableDatabase.insertWithOnConflict(
            TABLE_CHECKLIST,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
        _checklistFlow.value = loadChecklistLocked()
    }

    fun toggleChecklistItem(id: String, completed: Boolean) = synchronized(lock) {
        val cv = ContentValues().apply {
            put("isCompleted", if (completed) 1 else 0)
            put("lastCheckedAt", System.currentTimeMillis())
        }
        dbHelper.writableDatabase.update(TABLE_CHECKLIST, cv, "id = ?", arrayOf(id))
        _checklistFlow.value = loadChecklistLocked()
    }

    // --- Internal loaders ---
    private fun loadRecentLogsLocked(): List<SecurityLogEntity> {
        val cutoff = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
        val out = mutableListOf<SecurityLogEntity>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, timestamp, category, severity, title, details, isResolved FROM $TABLE_LOGS WHERE timestamp >= ? ORDER BY timestamp DESC LIMIT 200",
            arrayOf(cutoff.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    SecurityLogEntity(
                        id = c.getLong(0),
                        timestamp = c.getLong(1),
                        category = c.getString(2),
                        severity = c.getString(3),
                        title = c.getString(4),
                        details = c.getString(5),
                        isResolved = c.getInt(6) != 0
                    )
                )
            }
        }
        return out
    }

    private fun loadVipsLocked(): List<VipContactEntity> {
        val out = mutableListOf<VipContactEntity>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, name, phoneNumber, isActive FROM $TABLE_VIP ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    VipContactEntity(
                        id = c.getLong(0),
                        name = c.getString(1),
                        phoneNumber = c.getString(2),
                        isActive = c.getInt(3) != 0
                    )
                )
            }
        }
        return out
    }

    private fun loadBlockedAppsLocked(): List<BlockedAppEntity> {
        val out = mutableListOf<BlockedAppEntity>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT packageName, appName, shieldEnabled FROM $TABLE_BLOCKED_APPS ORDER BY appName ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    BlockedAppEntity(
                        packageName = c.getString(0),
                        appName = c.getString(1),
                        shieldEnabled = c.getInt(2) != 0
                    )
                )
            }
        }
        return out
    }

    private fun loadTrustedWifisLocked(): List<TrustedWifiEntity> {
        val out = mutableListOf<TrustedWifiEntity>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT ssid, expectedBssid, encryptionType, lastVerifiedAt FROM $TABLE_TRUSTED_WIFI ORDER BY lastVerifiedAt DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    TrustedWifiEntity(
                        ssid = c.getString(0),
                        expectedBssid = c.getString(1),
                        encryptionType = c.getString(2),
                        lastVerifiedAt = c.getLong(3)
                    )
                )
            }
        }
        return out
    }

    private fun loadChecklistLocked(): List<ChecklistItemEntity> {
        val out = mutableListOf<ChecklistItemEntity>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id, title, isCompleted, lastCheckedAt FROM $TABLE_CHECKLIST ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ChecklistItemEntity(
                        id = c.getString(0),
                        title = c.getString(1),
                        isCompleted = c.getInt(2) != 0,
                        lastCheckedAt = c.getLong(3)
                    )
                )
            }
        }
        return out
    }

    companion object {
        const val TABLE_LOGS = "security_logs"
        const val TABLE_VIP = "vip_contacts"
        const val TABLE_BLOCKED_APPS = "blocked_apps"
        const val TABLE_TRUSTED_WIFI = "trusted_wifi"
        const val TABLE_CHECKLIST = "security_checklist"
    }
}
