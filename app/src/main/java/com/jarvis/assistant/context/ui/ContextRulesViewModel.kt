package com.jarvis.assistant.context.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.jarvis.assistant.context.data.local.BluetoothRuleEntity
import com.jarvis.assistant.context.data.local.ContextDatabase
import com.jarvis.assistant.context.data.local.ContextLogEntity
import com.jarvis.assistant.context.data.local.GeoFenceZoneEntity
import com.jarvis.assistant.context.engine.ContextOrchestrator
import com.jarvis.assistant.context.engine.GeofenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Singleton StateFlow ViewModel for Smart Context & Habit Engine.
 */
class ContextRulesViewModel private constructor(context: Context) {

    data class PairedBtDevice(val name: String, val address: String)

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dao = ContextDatabase.getInstance(appContext).dao

    val zones: StateFlow<List<GeoFenceZoneEntity>> = dao.zonesFlow
    val bluetoothRules: StateFlow<List<BluetoothRuleEntity>> = dao.btRulesFlow
    val logs: StateFlow<List<ContextLogEntity>> = dao.logsFlow
    val activeMode: StateFlow<String> = ContextOrchestrator.activeMode
    val lastTriggerSource: StateFlow<String> = ContextOrchestrator.lastTriggerSource

    fun saveZone(zone: GeoFenceZoneEntity) {
        scope.launch {
            dao.upsertZone(zone)
            if (zone.isEnabled) GeofenceManager.registerZone(appContext, zone)
            else GeofenceManager.unregisterZone(appContext, zone.id)
        }
    }

    fun toggleZone(zone: GeoFenceZoneEntity, enabled: Boolean) {
        saveZone(zone.copy(isEnabled = enabled))
    }

    fun deleteZone(id: String) {
        scope.launch {
            GeofenceManager.unregisterZone(appContext, id)
            dao.deleteZone(id)
        }
    }

    fun saveBluetoothRule(rule: BluetoothRuleEntity) {
        scope.launch { dao.upsertBtRule(rule) }
    }

    fun toggleBluetoothRule(rule: BluetoothRuleEntity, enabled: Boolean) {
        scope.launch { dao.upsertBtRule(rule.copy(isEnabled = enabled)) }
    }

    fun deleteBluetoothRule(id: String) {
        scope.launch { dao.deleteBtRule(id) }
    }

    fun overrideToNormal() {
        scope.launch { ContextOrchestrator.overrideToNormal(appContext) }
    }

    fun clearLogs() {
        scope.launch { dao.clearLogs() }
    }

    @SuppressLint("MissingPermission")
    fun readCurrentLocation(): Location? {
        if (!GeofenceManager.hasLocationPermission(appContext)) return null
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    fun getPairedBluetoothDevices(): List<PairedBtDevice> {
        val ok = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        if (!ok) return emptyList()
        val bm = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return emptyList()
        return runCatching {
            bm.adapter?.bondedDevices
                ?.mapNotNull { d ->
                    val addr = d.address ?: return@mapNotNull null
                    PairedBtDevice(d.name?.ifBlank { addr } ?: addr, addr)
                }
                ?.sortedBy { it.name }
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    companion object {
        @Volatile
        private var instance: ContextRulesViewModel? = null

        fun getInstance(context: Context): ContextRulesViewModel =
            instance ?: synchronized(this) {
                instance ?: ContextRulesViewModel(context).also { instance = it }
            }
    }
}
