package com.jarvis.assistant.media

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.MediaStore
import com.google.gson.JsonObject
import com.jarvis.assistant.service.JarvisNotificationListener
import com.jarvis.assistant.tools.MediaSessionBridge

/**
 * Background & screen-off MediaSession controller supporting Spotify (com.spotify.music)
 * and the built-in Music player. Handles Play/Pause/Next/Prev, exact seekTo(targetMs),
 * relative seek (+/- deltaMs), and cold-launch playback via INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH.
 */
object MediaControlManager {

    const val SPOTIFY_PACKAGE = "com.spotify.music"

    private val musicPackageHints = listOf(
        SPOTIFY_PACKAGE,
        "com.miui.player",
        "com.android.music",
        "com.google.android.apps.youtube.music",
        "com.sec.android.app.music",
        "com.samsung.android.app.music",
        "com.jio.media.jiobeats",
        "com.gaana"
    )

    fun controlMusic(
        context: Context,
        action: String,
        app: String = "",
        positionSeconds: Double? = null,
        deltaSeconds: Double? = null,
        query: String = ""
    ): JsonObject {
        val normAction = action.trim().lowercase()
        val normApp = app.trim().lowercase()
        val preferredPkg = when {
            normApp.contains("spotify") -> SPOTIFY_PACKAGE
            normApp.contains("miui") || normApp.contains("inbuilt") || normApp.contains("default") -> resolveDefaultMusicPackage(context)
            normApp.contains("yt") || normApp.contains("youtube music") -> "com.google.android.apps.youtube.music"
            else -> null
        }

        // Launch & search-play path when explicitly requested with a query or when no session exists
        if ((normAction == "play" || normAction == "search_play") && query.isNotBlank()) {
            val launched = launchPlayFromSearch(context, query, preferredPkg ?: SPOTIFY_PACKAGE)
            return JsonObject().apply {
                addProperty("ok", launched)
                addProperty("action", "search_play")
                addProperty("query", query)
                addProperty("package", preferredPkg ?: SPOTIFY_PACKAGE)
                if (!launched) addProperty("message", "Could not start music search playback.")
            }
        }

        if (!JarvisNotificationListener.isEnabled(context)) {
            if (normAction == "play" && preferredPkg != null) {
                val launched = launchPlayFromSearch(context, query.ifBlank { "" }, preferredPkg)
                return JsonObject().apply {
                    addProperty("ok", launched)
                    addProperty("action", "launch_play")
                    addProperty("note", "Enable Notification Access for full screen-off MediaSession control.")
                }
            }
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("code", "notification_access_missing")
                addProperty("message", "Enable Notification Access for F.R.I.D.A.Y. to control Spotify/Music while the screen is off.")
            }
        }

        val controller = findController(context, preferredPkg)
        if (controller == null) {
            if (normAction == "play") {
                val pkg = preferredPkg ?: resolveDefaultMusicPackage(context) ?: SPOTIFY_PACKAGE
                val ok = launchPlayFromSearch(context, query, pkg)
                return JsonObject().apply {
                    addProperty("ok", ok)
                    addProperty("action", "cold_launch_play")
                    addProperty("package", pkg)
                    addProperty("message", if (ok) "Launching music player." else "No active media session found.")
                }
            }
            return JsonObject().apply {
                addProperty("ok", false)
                addProperty("code", "no_active_session")
                addProperty("message", "No active Spotify or Music session found right now.")
            }
        }

        val controls = controller.transportControls
        val title = controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val currentPos = controller.playbackState?.position?.coerceAtLeast(0L) ?: 0L
        val durationMs = controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

        return runCatching {
            when (normAction) {
                "play", "resume" -> {
                    controls.play()
                    okResponse("play", controller.packageName, title, currentPos, durationMs)
                }
                "pause" -> {
                    controls.pause()
                    okResponse("pause", controller.packageName, title, currentPos, durationMs)
                }
                "toggle", "play_pause" -> {
                    val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                    if (isPlaying) controls.pause() else controls.play()
                    okResponse(if (isPlaying) "pause" else "play", controller.packageName, title, currentPos, durationMs)
                }
                "next", "skip" -> {
                    controls.skipToNext()
                    okResponse("next", controller.packageName, title, currentPos, durationMs)
                }
                "previous", "prev", "back" -> {
                    controls.skipToPrevious()
                    okResponse("previous", controller.packageName, title, currentPos, durationMs)
                }
                "stop" -> {
                    controls.stop()
                    okResponse("stop", controller.packageName, title, currentPos, durationMs)
                }
                "seek", "seek_to" -> {
                    val targetMs = ((positionSeconds ?: 0.0) * 1_000.0).toLong().coerceAtLeast(0L)
                        .let { if (durationMs > 0L) it.coerceAtMost(durationMs) else it }
                    controls.seekTo(targetMs)
                    okResponse("seek_to", controller.packageName, title, targetMs, durationMs)
                }
                "seek_relative", "seek_by" -> {
                    val deltaMs = ((deltaSeconds ?: 0.0) * 1_000.0).toLong()
                    val targetMs = (currentPos + deltaMs).coerceAtLeast(0L)
                        .let { if (durationMs > 0L) it.coerceAtMost(durationMs) else it }
                    controls.seekTo(targetMs)
                    okResponse("seek_relative", controller.packageName, title, targetMs, durationMs).apply {
                        addProperty("delta_seconds", deltaSeconds ?: 0.0)
                    }
                }
                "status" -> {
                    okResponse("status", controller.packageName, title, currentPos, durationMs).apply {
                        addProperty("is_playing", controller.playbackState?.state == PlaybackState.STATE_PLAYING)
                    }
                }
                else -> JsonObject().apply {
                    addProperty("ok", false)
                    addProperty("code", "invalid_action")
                    addProperty("message", "Supported actions: play, pause, toggle, next, previous, stop, seek_to, seek_relative, status.")
                }
            }
        }.getOrElse { err ->
            JsonObject().apply {
                addProperty("ok", false)
                addProperty("code", "media_error")
                addProperty("message", err.message ?: "Media control failed.")
            }
        }
    }

    private fun okResponse(
        action: String,
        pkg: String,
        title: String,
        positionMs: Long,
        durationMs: Long
    ): JsonObject = JsonObject().apply {
        addProperty("ok", true)
        addProperty("action", action)
        addProperty("package", pkg)
        if (title.isNotBlank()) addProperty("track", title)
        addProperty("position_ms", positionMs)
        addProperty("position_text", MediaSessionBridge.formatMs(positionMs))
        if (durationMs > 0L) addProperty("duration_text", MediaSessionBridge.formatMs(durationMs))
    }

    private fun findController(context: Context, preferredPkg: String?): MediaController? = runCatching {
        val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val comp = ComponentName(context, JarvisNotificationListener::class.java)
        val sessions = msm.getActiveSessions(comp)
        if (preferredPkg != null) {
            sessions.firstOrNull { it.packageName == preferredPkg }
                ?: sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull()
        } else {
            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull { it.packageName == SPOTIFY_PACKAGE }
                ?: sessions.firstOrNull { !it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() }
                ?: sessions.firstOrNull()
        }
    }.getOrNull()

    private fun resolveDefaultMusicPackage(context: Context): String? {
        val pm = context.packageManager
        return musicPackageHints.firstOrNull { pkg ->
            pkg != SPOTIFY_PACKAGE && runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    private fun launchPlayFromSearch(context: Context, query: String, targetPackage: String): Boolean {
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage(targetPackage)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            runCatching {
                val launch = context.packageManager.getLaunchIntentForPackage(targetPackage) ?: return false
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                true
            }.getOrDefault(false)
        }
    }
}
