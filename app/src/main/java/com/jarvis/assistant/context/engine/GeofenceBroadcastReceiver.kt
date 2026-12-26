package com.jarvis.assistant.context.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.LocationManager

/**
 * Handles silent native proximity alert transitions (ENTER / EXIT) off the main thread
 * using goAsync() and enforcing per-zone cooldowns via ContextOrchestrator.
 */
class GeofenceBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != GeofenceManager.ACTION_PROXIMITY) return
        val zoneId = intent.getStringExtra(GeofenceManager.EXTRA_ZONE_ID) ?: return
        val entering = intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false)

        val pending = goAsync()
        Thread {
            try {
                ContextOrchestrator.handleGeofenceTransition(context.applicationContext, zoneId, entering)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
