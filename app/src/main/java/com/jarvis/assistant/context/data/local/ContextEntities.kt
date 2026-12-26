package com.jarvis.assistant.context.data.local

import java.util.UUID

/**
 * Context & Habit Engine data models (persisted in SQLite friday_context.db
 * without requiring Room/KSP build plugins).
 */
object ContextModes {
    const val NORMAL = "NORMAL"
    const val HOME = "HOME"
    const val STUDY = "STUDY"
    const val WORK = "WORK"
    const val DRIVING = "DRIVING"
    const val FOCUS = "FOCUS"
    const val MEDIA = "MEDIA"

    val GEO_MODES = listOf(STUDY, HOME, DRIVING, WORK, NORMAL)
    val BT_MODES = listOf(DRIVING, FOCUS, MEDIA, NORMAL)
}

data class GeoFenceZoneEntity(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Float = 150f,
    val triggerOnEnter: Boolean = true,
    val triggerOnExit: Boolean = false,
    val targetMode: String = ContextModes.STUDY,
    val enableDnd: Boolean = false,
    val speakGreeting: Boolean = true,
    val readUnreadSummary: Boolean = false,
    val isEnabled: Boolean = true,
    val cooldownMinutes: Int = 30,
    val lastTriggeredAt: Long = 0L
)

data class BluetoothRuleEntity(
    val id: String = UUID.randomUUID().toString(),
    val deviceName: String,
    val deviceAddress: String,
    val triggerOnConnect: Boolean = true,
    val triggerOnDisconnect: Boolean = false,
    val targetMode: String = ContextModes.DRIVING,
    val autoReadNotifications: Boolean = true,
    val autoResumeMedia: Boolean = false,
    val enableDnd: Boolean = false,
    val speakBriefing: Boolean = true,
    val isEnabled: Boolean = true,
    val lastTriggeredAt: Long = 0L
)

data class ContextLogEntity(
    val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val sourceType: String, // GEOFENCE | BLUETOOTH
    val sourceName: String,
    val event: String, // ENTER | EXIT | CONNECT | DISCONNECT
    val actionsExecuted: String,
    val status: String // SUCCESS | SKIPPED_COOLDOWN | PERMISSION_MISSING
)
