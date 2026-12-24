package com.jarvis.assistant.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.ui.orb.OrbState

/**
 * Quick Settings tile to start or stop a live Jarvis voice session from anywhere.
 */
class JarvisTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val controller = JarvisController.getInstance(applicationContext)
        val isActive = controller.orbState.value != OrbState.STANDBY

        if (isActive) {
            controller.toggleManualSession()
            updateTile(active = false, subtitle = "tap to talk")
            return
        }

        val hasMic = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val hasKey = !controller.prefs.getApiKey().isNullOrBlank()

        if (!hasMic || !hasKey) {
            openMainActivity()
            return
        }

        controller.toggleManualSession()
        updateTile(active = true, subtitle = "listening")
    }

    private fun refreshTile() {
        val controller = JarvisController.getInstance(applicationContext)
        val state = controller.orbState.value
        val active = state != OrbState.STANDBY
        val subtitle = when (state) {
            OrbState.STANDBY -> "tap to talk"
            OrbState.LISTENING -> "listening"
            OrbState.THINKING -> "thinking"
            OrbState.SPEAKING -> "speaking"
        }
        updateTile(active = active, subtitle = subtitle)
    }

    private fun updateTile(active: Boolean, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Friday"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                3001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
