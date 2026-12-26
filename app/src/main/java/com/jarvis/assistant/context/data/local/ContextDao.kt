package com.jarvis.assistant.context.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe SQLiteOpenHelper + reactive StateFlow DAO for Geo-Fence Zones,
 * Bluetooth Trigger Rules, and Context Transition Logs.
 */
class ContextDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    val dao: ContextDao by lazy { ContextDao(this) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE ${ContextDao.TABLE_ZONES} (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                radiusMeters REAL NOT NULL,
                triggerOnEnter INTEGER NOT NULL,
                triggerOnExit INTEGER NOT NULL,
                targetMode TEXT NOT NULL,
                enableDnd INTEGER NOT NULL,
                speakGreeting INTEGER NOT NULL,
                readUnreadSummary INTEGER NOT NULL,
                isEnabled INTEGER NOT NULL,
                cooldownMinutes INTEGER NOT NULL,
                lastTriggeredAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE ${ContextDao.TABLE_BT} (
                id TEXT PRIMARY KEY,
                deviceName TEXT NOT NULL,
                deviceAddress TEXT NOT NULL,
                triggerOnConnect INTEGER NOT NULL,
                triggerOnDisconnect INTEGER NOT NULL,
                targetMode TEXT NOT NULL,
                autoReadNotifications INTEGER NOT NULL,
                autoResumeMedia INTEGER NOT NULL,
                enableDnd INTEGER NOT NULL,
                speakBriefing INTEGER NOT NULL,
                isEnabled INTEGER NOT NULL,
                lastTriggeredAt INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE ${ContextDao.TABLE_LOGS} (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp INTEGER NOT NULL,
                sourceType TEXT NOT NULL,
                sourceName TEXT NOT NULL,
                event TEXT NOT NULL,
                actionsExecuted TEXT NOT NULL,
                status TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS ${ContextDao.TABLE_ZONES}")
        db.execSQL("DROP TABLE IF EXISTS ${ContextDao.TABLE_BT}")
        db.execSQL("DROP TABLE IF EXISTS ${ContextDao.TABLE_LOGS}")
        onCreate(db)
    }

    companion object {
        private const val DB_NAME = "friday_context.db"
        private const val DB_VERSION = 1

        @Volatile
        private var instance: ContextDatabase? = null

        fun getInstance(context: Context): ContextDatabase =
            instance ?: synchronized(this) {
                instance ?: ContextDatabase(context).also { instance = it }
            }
    }
}

class ContextDao(private val dbHelper: ContextDatabase) {

    private val lock = Any()

    private val _zonesFlow = MutableStateFlow(loadZonesLocked())
    val zonesFlow: StateFlow<List<GeoFenceZoneEntity>> = _zonesFlow.asStateFlow()

    private val _btRulesFlow = MutableStateFlow(loadBtRulesLocked())
    val btRulesFlow: StateFlow<List<BluetoothRuleEntity>> = _btRulesFlow.asStateFlow()

    private val _logsFlow = MutableStateFlow(loadLogsLocked())
    val logsFlow: StateFlow<List<ContextLogEntity>> = _logsFlow.asStateFlow()

    // --- Geo-Fence Zones ---
    fun upsertZone(zone: GeoFenceZoneEntity) = synchronized(lock) {
        val cv = ContentValues().apply {
            put("id", zone.id)
            put("name", zone.name.trim().take(60))
            put("latitude", zone.latitude)
            put("longitude", zone.longitude)
            put("radiusMeters", zone.radiusMeters.coerceIn(100f, 500f))
            put("triggerOnEnter", if (zone.triggerOnEnter) 1 else 0)
            put("triggerOnExit", if (zone.triggerOnExit) 1 else 0)
            put("targetMode", zone.targetMode)
            put("enableDnd", if (zone.enableDnd) 1 else 0)
            put("speakGreeting", if (zone.speakGreeting) 1 else 0)
            put("readUnreadSummary", if (zone.readUnreadSummary) 1 else 0)
            put("isEnabled", if (zone.isEnabled) 1 else 0)
            put("cooldownMinutes", zone.cooldownMinutes.coerceIn(1, 240))
            put("lastTriggeredAt", zone.lastTriggeredAt)
        }
        dbHelper.writableDatabase.insertWithOnConflict(TABLE_ZONES, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        _zonesFlow.value = loadZonesLocked()
    }

    fun getZone(id: String): GeoFenceZoneEntity? = synchronized(lock) {
        _zonesFlow.value.firstOrNull { it.id == id }
    }

    fun getActiveZones(): List<GeoFenceZoneEntity> = synchronized(lock) {
        _zonesFlow.value.filter { it.isEnabled }
    }

    fun updateZoneTriggeredAt(id: String, timestampMs: Long) = synchronized(lock) {
        val cv = ContentValues().apply { put("lastTriggeredAt", timestampMs) }
        dbHelper.writableDatabase.update(TABLE_ZONES, cv, "id = ?", arrayOf(id))
        _zonesFlow.value = loadZonesLocked()
    }

    fun deleteZone(id: String) = synchronized(lock) {
        dbHelper.writableDatabase.delete(TABLE_ZONES, "id = ?", arrayOf(id))
        _zonesFlow.value = loadZonesLocked()
    }

    // --- Bluetooth Rules ---
    fun upsertBtRule(rule: BluetoothRuleEntity) = synchronized(lock) {
        val cv = ContentValues().apply {
            put("id", rule.id)
            put("deviceName", rule.deviceName.trim().take(80))
            put("deviceAddress", rule.deviceAddress.trim().uppercase())
            put("triggerOnConnect", if (rule.triggerOnConnect) 1 else 0)
            put("triggerOnDisconnect", if (rule.triggerOnDisconnect) 1 else 0)
            put("targetMode", rule.targetMode)
            put("autoReadNotifications", if (rule.autoReadNotifications) 1 else 0)
            put("autoResumeMedia", if (rule.autoResumeMedia) 1 else 0)
            put("enableDnd", if (rule.enableDnd) 1 else 0)
            put("speakBriefing", if (rule.speakBriefing) 1 else 0)
            put("isEnabled", if (rule.isEnabled) 1 else 0)
            put("lastTriggeredAt", rule.lastTriggeredAt)
        }
        dbHelper.writableDatabase.insertWithOnConflict(TABLE_BT, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        _btRulesFlow.value = loadBtRulesLocked()
    }

    fun findBtRuleByAddress(macAddress: String): BluetoothRuleEntity? = synchronized(lock) {
        val norm = macAddress.trim().uppercase()
        _btRulesFlow.value.firstOrNull { it.isEnabled && it.deviceAddress.equals(norm, ignoreCase = true) }
    }

    fun updateBtTriggeredAt(id: String, timestampMs: Long) = synchronized(lock) {
        val cv = ContentValues().apply { put("lastTriggeredAt", timestampMs) }
        dbHelper.writableDatabase.update(TABLE_BT, cv, "id = ?", arrayOf(id))
        _btRulesFlow.value = loadBtRulesLocked()
    }

    fun deleteBtRule(id: String) = synchronized(lock) {
        dbHelper.writableDatabase.delete(TABLE_BT, "id = ?", arrayOf(id))
        _btRulesFlow.value = loadBtRulesLocked()
    }

    // --- Trigger Logs ---
    fun insertLog(entry: ContextLogEntity) = synchronized(lock) {
        val cv = ContentValues().apply {
            put("timestamp", entry.timestamp)
            put("sourceType", entry.sourceType)
            put("sourceName", entry.sourceName.take(80))
            put("event", entry.event)
            put("actionsExecuted", entry.actionsExecuted.take(300))
            put("status", entry.status)
        }
        val db = dbHelper.writableDatabase
        db.insert(TABLE_LOGS, null, cv)
        // Keep latest 100 log rows
        db.execSQL("DELETE FROM $TABLE_LOGS WHERE id NOT IN (SELECT id FROM $TABLE_LOGS ORDER BY timestamp DESC LIMIT 100)")
        _logsFlow.value = loadLogsLocked()
    }

    fun clearLogs() = synchronized(lock) {
        dbHelper.writableDatabase.delete(TABLE_LOGS, null, null)
        _logsFlow.value = emptyList()
    }

    private fun loadZonesLocked(): List<GeoFenceZoneEntity> {
        val out = mutableListOf<GeoFenceZoneEntity>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id,name,latitude,longitude,radiusMeters,triggerOnEnter,triggerOnExit,targetMode,enableDnd,speakGreeting,readUnreadSummary,isEnabled,cooldownMinutes,lastTriggeredAt FROM $TABLE_ZONES ORDER BY name ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    GeoFenceZoneEntity(
                        id = c.getString(0),
                        name = c.getString(1),
                        latitude = c.getDouble(2),
                        longitude = c.getDouble(3),
                        radiusMeters = c.getFloat(4),
                        triggerOnEnter = c.getInt(5) != 0,
                        triggerOnExit = c.getInt(6) != 0,
                        targetMode = c.getString(7),
                        enableDnd = c.getInt(8) != 0,
                        speakGreeting = c.getInt(9) != 0,
                        readUnreadSummary = c.getInt(10) != 0,
                        isEnabled = c.getInt(11) != 0,
                        cooldownMinutes = c.getInt(12),
                        lastTriggeredAt = c.getLong(13)
                    )
                )
            }
        }
        return out
    }

    private fun loadBtRulesLocked(): List<BluetoothRuleEntity> {
        val out = mutableListOf<BluetoothRuleEntity>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id,deviceName,deviceAddress,triggerOnConnect,triggerOnDisconnect,targetMode,autoReadNotifications,autoResumeMedia,enableDnd,speakBriefing,isEnabled,lastTriggeredAt FROM $TABLE_BT ORDER BY deviceName ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    BluetoothRuleEntity(
                        id = c.getString(0),
                        deviceName = c.getString(1),
                        deviceAddress = c.getString(2),
                        triggerOnConnect = c.getInt(3) != 0,
                        triggerOnDisconnect = c.getInt(4) != 0,
                        targetMode = c.getString(5),
                        autoReadNotifications = c.getInt(6) != 0,
                        autoResumeMedia = c.getInt(7) != 0,
                        enableDnd = c.getInt(8) != 0,
                        speakBriefing = c.getInt(9) != 0,
                        isEnabled = c.getInt(10) != 0,
                        lastTriggeredAt = c.getLong(11)
                    )
                )
            }
        }
        return out
    }

    private fun loadLogsLocked(): List<ContextLogEntity> {
        val out = mutableListOf<ContextLogEntity>()
        dbHelper.readableDatabase.rawQuery(
            "SELECT id,timestamp,sourceType,sourceName,event,actionsExecuted,status FROM $TABLE_LOGS ORDER BY timestamp DESC LIMIT 50",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ContextLogEntity(
                        id = c.getLong(0),
                        timestamp = c.getLong(1),
                        sourceType = c.getString(2),
                        sourceName = c.getString(3),
                        event = c.getString(4),
                        actionsExecuted = c.getString(5),
                        status = c.getString(6)
                    )
                )
            }
        }
        return out
    }

    companion object {
        const val TABLE_ZONES = "geofence_zones"
        const val TABLE_BT = "bluetooth_rules"
        const val TABLE_LOGS = "context_logs"
    }
}
