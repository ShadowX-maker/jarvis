package com.jarvis.assistant.security.services

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.ui.SecurityViewModel

/**
 * Optional 100% local VpnService skeleton that creates an unrouted local TUN interface
 * only when explicitly approved via VpnService.prepare(), without sending any traffic to
 * external third-party servers.
 */
class LocalDnsMonitorService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            stopSelf()
            return START_NOT_STICKY
        }

        if (vpnInterface == null) {
            runCatching {
                vpnInterface = Builder()
                    .setSession("F.R.I.D.A.Y. Local DNS Guard")
                    .addAddress("10.215.173.1", 32)
                    .addDnsServer("1.1.1.1")
                    .setBlocking(false)
                    .establish()
                SecurityViewModel.getInstance(this).logEvent(
                    category = SecurityCategory.WIFI,
                    severity = SecuritySeverity.INFO,
                    title = "Local DNS Guard started",
                    details = "Local VPN interface established (no third-party proxy server used)."
                )
            }.onFailure { err ->
                SecurityViewModel.getInstance(this).logEvent(
                    category = SecurityCategory.WIFI,
                    severity = SecuritySeverity.LOW,
                    title = "Local DNS Guard unavailable",
                    details = err.message ?: "VPN consent required before enabling."
                )
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        runCatching { vpnInterface?.close() }
        vpnInterface = null
    }

    companion object {
        const val ACTION_STOP = "com.jarvis.assistant.security.STOP_DNS_GUARD"
    }
}
