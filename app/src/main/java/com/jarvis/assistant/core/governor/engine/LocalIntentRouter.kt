package com.jarvis.assistant.core.governor.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.jarvis.assistant.core.governor.registry.GovernedResponse
import com.jarvis.assistant.files.FileCategory
import com.jarvis.assistant.files.SmartFileFinder
import com.jarvis.assistant.media.MediaControlManager
import com.jarvis.assistant.rides.RideBookingAgent
import com.jarvis.assistant.security.lock.LockController
import com.jarvis.assistant.tools.ClockMapsHelper
import com.jarvis.assistant.voice.accuracy.CommandIntentParser
import java.util.Locale

/**
 * Tier-0 pure-Kotlin local router (0 API tokens, zero cloud latency).
 * Handles: Voice Lock, MediaSession Spotify/Music play/pause/seek, Time/Date,
 * Battery %, SmartFileFinder, Sentry Guard, and Ride deep-links locally.
 */
class LocalIntentRouter(private val context: Context) {

    private val appContext = context.applicationContext

    enum class LocalKind {
        LOCK_PHONE,
        MUSIC_CONTROL,
        TIME_DATE,
        BATTERY,
        FILE_SEARCH,
        RIDE_PREP,
        SENTRY_ARM,
        SENTRY_DISARM,
        SCREEN_MACRO,
        NONE
    }

    suspend fun tryHandle(prompt: String): GovernedResponse? {
        val t0 = System.currentTimeMillis()
        val kind = classify(prompt)
        if (kind == LocalKind.NONE) return null

        val text = when (kind) {
            LocalKind.LOCK_PHONE -> LockController.lockScreen().message
            LocalKind.SENTRY_ARM -> com.jarvis.assistant.security.sentry.SentryGuardController.getInstance(appContext).arm(speakAck = true)
            LocalKind.SENTRY_DISARM -> com.jarvis.assistant.security.sentry.SentryGuardController.getInstance(appContext).disarm(by = "voice")
            LocalKind.MUSIC_CONTROL -> {
                val parsed = CommandIntentParser.parse(prompt)
                val res = when {
                    parsed.deltaMs != null -> MediaControlManager.controlMusic(
                        appContext, "seek_relative", parsed.targetApp.orEmpty(), deltaSeconds = parsed.deltaMs / 1000.0
                    )
                    parsed.positionMs != null -> MediaControlManager.controlMusic(
                        appContext, "seek_to", parsed.targetApp.orEmpty(), positionSeconds = parsed.positionMs / 1000.0
                    )
                    parsed.intent == "music_pause" -> MediaControlManager.controlMusic(appContext, "pause", parsed.targetApp.orEmpty())
                    prompt.lowercase(Locale.US).contains("next") -> MediaControlManager.controlMusic(appContext, "next", parsed.targetApp.orEmpty())
                    prompt.lowercase(Locale.US).contains("prev") -> MediaControlManager.controlMusic(appContext, "previous", parsed.targetApp.orEmpty())
                    else -> MediaControlManager.controlMusic(appContext, "toggle", parsed.targetApp.orEmpty())
                }
                if (res.get("ok")?.asBoolean == true) {
                    "Music ${res.get("action")?.asString.orEmpty()} done (${res.get("position_text")?.asString.orEmpty()})."
                } else {
                    res.get("message")?.asString ?: "No active music session found."
                }
            }
            LocalKind.TIME_DATE -> {
                val now = System.currentTimeMillis()
                "Right now it's ${ClockMapsHelper.formatSessionStartTimestamp(now)} (${ClockMapsHelper.formatTimezoneSummary(now)})."
            }
            LocalKind.BATTERY -> {
                val intent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val lvl = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val pct = if (lvl >= 0 && scale > 0) ((lvl * 100f) / scale).toInt() else -1
                if (pct >= 0) "Battery is at $pct%, Boss." else "Battery level unavailable."
            }
            LocalKind.FILE_SEARCH -> {
                val cleanQ = prompt.replace(Regex("""(?i)\b(find|search|dhoondh|dhundo|file|pdf|mere phone|in my phone|show)\b"""), " ").trim()
                val cat = if (prompt.lowercase(Locale.US).contains("pdf")) FileCategory.PDF else FileCategory.ANY
                val found = SmartFileFinder.search(appContext, cleanQ, cat)
                if (found.matches.isEmpty()) "No local file matched \"$cleanQ\"."
                else "Found locally: " + found.matches.take(3).joinToString(", ") { "${it.name} (${it.humanSize()})" }
            }
            LocalKind.RIDE_PREP -> {
                val parsed = CommandIntentParser.parse(prompt)
                val dest = prompt.replace(Regex("""(?i)\b(book|ride|uber|ola|rapido|repido|ke liye|to|karo|prep|prepare)\b"""), " ").trim()
                if (dest.length < 2) return null
                val out = RideBookingAgent(appContext).execute(
                    RideBookingAgent.RideRequest(provider = parsed.targetApp ?: "auto_best", destination = dest)
                )
                out.getOrNull()?.message ?: return null
            }
            LocalKind.SCREEN_MACRO -> {
                val res = com.jarvis.assistant.accessibility.macros.LocalScreenMacroEngine.tryExecute(appContext, prompt)
                if (!res.handled) return null
                res.summary
            }
            LocalKind.NONE -> return null
        }

        return GovernedResponse(
            text = text,
            providerId = "local_tier0",
            providerName = "On-Device Local Engine",
            tierUsed = "TIER0_LOCAL",
            latencyMs = System.currentTimeMillis() - t0,
            estimatedTokens = 0
        )
    }

    companion object {
        /** Pure classifier safe for JVM unit tests. */
        fun classify(rawPrompt: String): LocalKind {
            val lower = CommandIntentParser.normalize(rawPrompt).lowercase(Locale.US).trim()
            if (lower.isBlank()) return LocalKind.NONE

            // Keep multi-part commands for Swarm/Cloud instead of grabbing just 1 piece locally
            if (lower.contains(" and ") && lower.split(" and ").size >= 3) return LocalKind.NONE

            return when {
                CommandIntentParser.isSentryDisarmPhrase(lower) -> LocalKind.SENTRY_DISARM
                CommandIntentParser.isSentryArmPhrase(lower) -> LocalKind.SENTRY_ARM
                (lower.contains("lock phone") || lower.contains("phone lock") || lower.contains("screen lock")) -> LocalKind.LOCK_PHONE
                lower.contains("battery") || lower.contains("charge kitna") -> LocalKind.BATTERY
                lower.contains("what time") || lower.contains("kitne baje") || lower.contains("aaj kya date") || lower == "time" -> LocalKind.TIME_DATE
                (lower.contains("spotify") || lower.contains("music") || lower.contains("song")) &&
                    (lower.contains("pause") || lower.contains("play") || lower.contains("resume") ||
                        lower.contains("next") || lower.contains("prev") || lower.contains("peeche") ||
                        lower.contains("aage") || lower.contains("minute") || lower.contains("second")) -> LocalKind.MUSIC_CONTROL
                (lower.contains("find ") || lower.contains("dhoondh") || lower.contains("dhundo")) &&
                    (lower.contains("file") || lower.contains("pdf") || lower.contains("resume") || lower.contains("notes")) -> LocalKind.FILE_SEARCH
                (lower.contains("uber") || lower.contains("ola") || lower.contains("rapido")) &&
                    (lower.contains(" to ") || lower.contains("book") || lower.contains("ride")) -> LocalKind.RIDE_PREP
                lower in setOf("back", "go back", "peeche jao", "home", "go home", "recents", "recent apps", "scroll top", "scroll bottom", "upar jao", "niche jao", "neeche jao", "dismiss popup", "skip popup", "close popup", "quick settings", "notification panel") -> LocalKind.SCREEN_MACRO
                else -> LocalKind.NONE
            }
        }

        /** Maps a local command kind to its required Voice ID permission. */
        fun requiredVoicePermission(kind: LocalKind): com.jarvis.assistant.security.voiceid.data.VoicePermission? = when (kind) {
            LocalKind.LOCK_PHONE, LocalKind.SENTRY_DISARM ->
                com.jarvis.assistant.security.voiceid.data.VoicePermission.DEVICE_LOCK_UNLOCK
            LocalKind.SENTRY_ARM ->
                com.jarvis.assistant.security.voiceid.data.VoicePermission.ALARM_TIMER_TIME_BATTERY
            LocalKind.MUSIC_CONTROL ->
                com.jarvis.assistant.security.voiceid.data.VoicePermission.MUSIC_MEDIA_CONTROL
            LocalKind.TIME_DATE, LocalKind.BATTERY ->
                com.jarvis.assistant.security.voiceid.data.VoicePermission.ALARM_TIMER_TIME_BATTERY
            LocalKind.FILE_SEARCH ->
                com.jarvis.assistant.security.voiceid.data.VoicePermission.DRIVE_FILES_ACCESS
            LocalKind.RIDE_PREP ->
                com.jarvis.assistant.security.voiceid.data.VoicePermission.RIDE_BOOKING
            LocalKind.SCREEN_MACRO, LocalKind.NONE -> null
        }
    }
}
