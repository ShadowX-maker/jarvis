package com.jarvis.assistant.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.data.JarvisContactStore
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.data.JarvisTaskStore
import java.util.Calendar

/**
 * Opt-in phone state listener providing:
 * 1) Incoming Caller Briefing (local people memory + pending tasks + VIP quiet-hours alert)
 * 2) Post-Call Quick Capture prompt after hangup (zero call recording).
 */
class CallStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val prefs = JarvisPreferences(context)
        val briefingOn = prefs.isCallBriefingEnabled()
        val announceOn = prefs.isCallAnnounceEnabled()
        if (!briefingOn && !announceOn) return

        val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty()

        val statePrefs = context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
        val lastState = statePrefs.getString(KEY_LAST_STATE, TelephonyManager.EXTRA_STATE_IDLE)
        val lastCaller = statePrefs.getString(KEY_LAST_CALLER, "").orEmpty()

        when (stateStr) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                val nowMs = System.currentTimeMillis()
                val lastAnnounceMs = statePrefs.getLong(KEY_LAST_ANNOUNCE_MS, 0L)
                val resolvedNumber = incomingNumber.ifBlank {
                    lastKnownIncomingFromCallLog(context)
                }

                // If Android sent a blank-number first broadcast and we already announced very recently, skip duplicate.
                if (resolvedNumber.isBlank() && lastState == TelephonyManager.EXTRA_STATE_RINGING && (nowMs - lastAnnounceMs) < 12_000L) {
                    return
                }
                // If we already announced this exact caller in the same ringing cycle, don't repeat.
                val displayName = if (resolvedNumber.isNotBlank()) {
                    lookupDisplayName(context, resolvedNumber).ifBlank { resolvedNumber }
                } else {
                    "Unknown caller"
                }
                if (lastState == TelephonyManager.EXTRA_STATE_RINGING &&
                    lastCaller == displayName &&
                    (nowMs - lastAnnounceMs) < 12_000L
                ) {
                    return
                }

                val contactStore = JarvisContactStore(context)
                val isVip = resolvedNumber.isNotBlank() && contactStore.isVip(displayName, resolvedNumber)
                val quiet = prefs.isProactiveQuietHoursEnabled() && isQuietHour()
                if (quiet && !isVip) {
                    statePrefs.edit()
                        .putString(KEY_LAST_STATE, stateStr)
                        .putString(KEY_LAST_CALLER, displayName)
                        .apply()
                    return
                }

                if (announceOn) {
                    val announceIntent = Intent(context, CallAnnounceService::class.java).apply {
                        action = CallAnnounceService.ACTION_START_ANNOUNCE
                        putExtra(CallAnnounceService.EXTRA_CALLER_NAME, displayName)
                        putExtra(CallAnnounceService.EXTRA_IS_VIP, isVip)
                        putExtra(CallAnnounceService.EXTRA_LANGUAGE, prefs.getLanguage())
                        putExtra(CallAnnounceService.EXTRA_VOICE_ANSWER, prefs.isCallVoiceAnswerEnabled())
                    }
                    runCatching {
                        androidx.core.content.ContextCompat.startForegroundService(context, announceIntent)
                    }.onFailure { err ->
                        android.util.Log.w("CallAnnounce", "Failed to start CallAnnounceService: ${err.message}")
                    }
                    statePrefs.edit().putLong(KEY_LAST_ANNOUNCE_MS, nowMs).apply()
                }

                if (briefingOn) {
                    val briefing = buildCallerBriefing(context, displayName)
                    postBriefing(
                        context = context,
                        notifId = NOTIF_INCOMING_ID,
                        title = if (isVip) "VIP Call: $displayName" else "Caller Briefing: $displayName",
                        body = briefing,
                        highPriority = isVip
                    )
                }
                statePrefs.edit()
                    .putString(KEY_LAST_STATE, stateStr)
                    .putString(KEY_LAST_CALLER, displayName)
                    .apply()
            }

            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                stopAnnouncer(context)
                statePrefs.edit().putString(KEY_LAST_STATE, stateStr).apply()
            }

            TelephonyManager.EXTRA_STATE_IDLE -> {
                stopAnnouncer(context)
                if (briefingOn && lastState == TelephonyManager.EXTRA_STATE_OFFHOOK && lastCaller.isNotBlank()) {
                    postBriefing(
                        context = context,
                        notifId = NOTIF_POSTCALL_ID,
                        title = "Call ended: $lastCaller",
                        body = "Tap Friday to save a quick note, task, or follow-up reminder.",
                        highPriority = false
                    )
                }
                statePrefs.edit()
                    .putString(KEY_LAST_STATE, stateStr)
                    .remove(KEY_LAST_CALLER)
                    .apply()
            }
        }
    }

    private fun stopAnnouncer(context: Context) {
        val stopIntent = Intent(context, CallAnnounceService::class.java).apply {
            action = CallAnnounceService.ACTION_STOP_ANNOUNCE
        }
        runCatching { context.stopService(stopIntent) }
    }

    private fun buildCallerBriefing(context: Context, callerName: String): String {
        val memMatches = JarvisMemoryStore(context).searchMemory(callerName)
        val taskMatches = JarvisTaskStore(context).getTasks(includeDone = false)
            .filter { it.title.contains(callerName, ignoreCase = true) || it.goal.contains(callerName, ignoreCase = true) }

        val parts = mutableListOf<String>()
        memMatches.firstOrNull()?.let { parts.add("Memory: ${it.text}") }
        taskMatches.firstOrNull()?.let { parts.add("Pending task: ${it.title}") }
        return if (parts.isEmpty()) {
            "No saved notes or pending tasks for $callerName."
        } else {
            parts.joinToString(" · ")
        }
    }

    private fun lookupDisplayName(context: Context, phone: String): String {
        val digits = phone.filter(Char::isDigit).takeLast(10)
        if (digits.length < 7) return ""
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0)?.trim().orEmpty()
                    val num = c.getString(1)?.filter(Char::isDigit)?.takeLast(10).orEmpty()
                    if (num == digits && name.isNotEmpty()) return@use name
                }
                ""
            }.orEmpty()
        }.getOrDefault("")
    }

    private fun postBriefing(
        context: Context,
        notifId: Int,
        title: String,
        body: String,
        highPriority: Boolean
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = if (highPriority) VIP_CHANNEL_ID else CHANNEL_ID
        if (nm.getNotificationChannel(channelId) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    if (highPriority) "Friday VIP Call Alerts" else "Friday Call Briefings",
                    if (highPriority) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Optional pre-call briefings and post-call quick capture prompts"
                }
            )
        }
        val openApp = PendingIntent.getActivity(
            context,
            notifId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { nm.notify(notifId, notification) }
    }

    private fun lastKnownIncomingFromCallLog(context: Context): String = runCatching {
        val uri = android.provider.CallLog.Calls.CONTENT_URI
        val projection = arrayOf(android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.DATE)
        val sort = "${android.provider.CallLog.Calls.DATE} DESC"
        context.contentResolver.query(uri, projection, null, null, sort)?.use { c ->
            if (c.moveToFirst()) {
                val num = c.getString(0)?.trim().orEmpty()
                val dateMs = c.getLong(1)
                if (num.isNotBlank() && (System.currentTimeMillis() - dateMs) < 15_000L) num else ""
            } else ""
        }.orEmpty()
    }.getOrDefault("")

    private fun isQuietHour(): Boolean {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return h >= 22 || h < 7
    }

    companion object {
        private const val STATE_PREFS = "jarvis_call_state"
        private const val KEY_LAST_STATE = "last_state"
        private const val KEY_LAST_CALLER = "last_caller"
        private const val KEY_LAST_ANNOUNCE_MS = "last_announce_ms"
        private const val CHANNEL_ID = "friday_call_briefings_channel"
        private const val VIP_CHANNEL_ID = "friday_vip_calls_channel"
        private const val NOTIF_INCOMING_ID = 6101
        private const val NOTIF_POSTCALL_ID = 6102
    }
}
