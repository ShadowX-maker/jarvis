package com.jarvis.assistant.context.engine

import android.content.Context
import com.jarvis.assistant.context.data.local.ContextDao
import com.jarvis.assistant.context.data.local.ContextDatabase
import com.jarvis.assistant.context.data.local.ContextLogEntity
import com.jarvis.assistant.context.data.local.ContextModes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates global active context mode, rule cooldown enforcement,
 * conflict avoidance, and manual override back to NORMAL.
 */
object ContextOrchestrator {

    private val _activeMode = MutableStateFlow(ContextModes.NORMAL)
    val activeMode: StateFlow<String> = _activeMode.asStateFlow()

    private val _lastTriggerSource = MutableStateFlow("Manual")
    val lastTriggerSource: StateFlow<String> = _lastTriggerSource.asStateFlow()

    fun setActiveMode(mode: String, source: String) {
        _activeMode.value = mode.uppercase()
        _lastTriggerSource.value = source
    }

    fun overrideToNormal(context: Context) {
        ContextActionExecutor.execute(
            context,
            ContextActionExecutor.ActionRequest(
                sourceName = "Manual Override",
                targetMode = ContextModes.NORMAL,
                enableDnd = false,
                disableDnd = true,
                speakGreeting = false,
                readUnreadSummary = false
            )
        )
        ContextDatabase.getInstance(context).dao.insertLog(
            ContextLogEntity(
                timestamp = System.currentTimeMillis(),
                sourceType = "MANUAL",
                sourceName = "Override",
                event = "RESET",
                actionsExecuted = "Mode->NORMAL, DND:OFF",
                status = "SUCCESS"
            )
        )
    }

    /**
     * Pure-Kotlin cooldown gate (directly JVM unit-testable).
     */
    fun isWithinCooldown(lastTriggeredAtMs: Long, cooldownMinutes: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (lastTriggeredAtMs <= 0L || cooldownMinutes <= 0) return false
        return (nowMs - lastTriggeredAtMs) < cooldownMinutes * 60_000L
    }

    fun handleGeofenceTransition(context: Context, zoneId: String, entering: Boolean) {
        val dao: ContextDao = ContextDatabase.getInstance(context).dao
        val zone = dao.getZone(zoneId) ?: return
        if (!zone.isEnabled) return

        val eventName = if (entering) "ENTER" else "EXIT"
        if (entering && !zone.triggerOnEnter) return
        if (!entering && !zone.triggerOnExit) return

        val now = System.currentTimeMillis()
        if (isWithinCooldown(zone.lastTriggeredAt, zone.cooldownMinutes, now)) {
            dao.insertLog(
                ContextLogEntity(
                    timestamp = now,
                    sourceType = "GEOFENCE",
                    sourceName = zone.name,
                    event = eventName,
                    actionsExecuted = "Cooldown active (${zone.cooldownMinutes}m)",
                    status = "SKIPPED_COOLDOWN"
                )
            )
            return
        }

        dao.updateZoneTriggeredAt(zone.id, now)
        val actions = if (entering) {
            ContextActionExecutor.execute(
                context,
                ContextActionExecutor.ActionRequest(
                    sourceName = zone.name,
                    targetMode = zone.targetMode,
                    enableDnd = zone.enableDnd,
                    speakGreeting = zone.speakGreeting,
                    readUnreadSummary = zone.readUnreadSummary
                )
            )
        } else {
            ContextActionExecutor.execute(
                context,
                ContextActionExecutor.ActionRequest(
                    sourceName = "${zone.name} (Exit)",
                    targetMode = ContextModes.NORMAL,
                    enableDnd = false,
                    disableDnd = zone.enableDnd,
                    speakGreeting = false,
                    readUnreadSummary = false
                )
            )
        }

        dao.insertLog(
            ContextLogEntity(
                timestamp = now,
                sourceType = "GEOFENCE",
                sourceName = zone.name,
                event = eventName,
                actionsExecuted = actions.joinToString(", "),
                status = "SUCCESS"
            )
        )
    }

    fun handleBluetoothEvent(context: Context, macAddress: String, deviceName: String, connected: Boolean) {
        val dao = ContextDatabase.getInstance(context).dao
        val rule = dao.findBtRuleByAddress(macAddress) ?: return
        if (!rule.isEnabled) return

        val eventName = if (connected) "CONNECT" else "DISCONNECT"
        if (connected && !rule.triggerOnConnect) return
        if (!connected && !rule.triggerOnDisconnect) return

        val now = System.currentTimeMillis()
        if (isWithinCooldown(rule.lastTriggeredAt, cooldownMinutes = 2, nowMs = now)) {
            dao.insertLog(
                ContextLogEntity(
                    timestamp = now,
                    sourceType = "BLUETOOTH",
                    sourceName = rule.deviceName.ifBlank { deviceName },
                    event = eventName,
                    actionsExecuted = "Cooldown active (2m)",
                    status = "SKIPPED_COOLDOWN"
                )
            )
            return
        }

        dao.updateBtTriggeredAt(rule.id, now)
        val actions = if (connected) {
            ContextActionExecutor.execute(
                context,
                ContextActionExecutor.ActionRequest(
                    sourceName = rule.deviceName.ifBlank { deviceName },
                    targetMode = rule.targetMode,
                    enableDnd = rule.enableDnd,
                    speakGreeting = rule.speakBriefing,
                    readUnreadSummary = rule.autoReadNotifications,
                    resumeMedia = rule.autoResumeMedia,
                    isBluetoothConnected = true
                )
            )
        } else {
            ContextActionExecutor.execute(
                context,
                ContextActionExecutor.ActionRequest(
                    sourceName = "${rule.deviceName} (Disconnected)",
                    targetMode = ContextModes.NORMAL,
                    enableDnd = false,
                    disableDnd = rule.enableDnd,
                    speakGreeting = false,
                    readUnreadSummary = false,
                    isBluetoothConnected = false
                )
            )
        }

        dao.insertLog(
            ContextLogEntity(
                timestamp = now,
                sourceType = "BLUETOOTH",
                sourceName = rule.deviceName.ifBlank { deviceName },
                event = eventName,
                actionsExecuted = actions.joinToString(", "),
                status = "SUCCESS"
            )
        )
    }
}
