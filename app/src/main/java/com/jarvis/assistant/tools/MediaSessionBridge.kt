package com.jarvis.assistant.tools

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import com.jarvis.assistant.service.JarvisNotificationListener

/**
 * Real Android MediaSession metadata reader backed by JarvisNotificationListener.
 * Never fabricates fake song titles, artists, or progress bars.
 */
object MediaSessionBridge {

    data class NowPlaying(
        val title: String,
        val artist: String,
        val album: String,
        val packageName: String,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val accessGranted: Boolean
    ) {
        val hasTrack: Boolean get() = title.isNotBlank()
        val progressFraction: Float
            get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    }

    fun readNowPlaying(context: Context): NowPlaying {
        val granted = JarvisNotificationListener.isEnabled(context)
        if (!granted) {
            return NowPlaying(
                title = "",
                artist = "",
                album = "",
                packageName = "",
                isPlaying = false,
                positionMs = 0L,
                durationMs = 0L,
                accessGranted = false
            )
        }

        val controller = findPrimaryController(context)
            ?: return NowPlaying("", "", "", "", false, 0L, 0L, true)

        val meta = runCatching { controller.metadata }.getOrNull()
        val playback = runCatching { controller.playbackState }.getOrNull()

        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty().trim()
        val durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
        val positionMs = playback?.position?.coerceAtLeast(0L) ?: 0L
        val isPlaying = playback?.state == PlaybackState.STATE_PLAYING

        return NowPlaying(
            title = title,
            artist = artist.trim(),
            album = album,
            packageName = controller.packageName.orEmpty(),
            isPlaying = isPlaying,
            positionMs = positionMs,
            durationMs = durationMs,
            accessGranted = true
        )
    }

    fun dispatchAction(context: Context, action: String): Boolean {
        val controller = if (JarvisNotificationListener.isEnabled(context)) {
            findPrimaryController(context)
        } else null

        if (controller != null) {
            val controls = controller.transportControls
            return runCatching {
                when (action.lowercase().trim()) {
                    "play" -> controls.play()
                    "pause" -> controls.pause()
                    "play_pause", "toggle" -> {
                        if (controller.playbackState?.state == PlaybackState.STATE_PLAYING) controls.pause() else controls.play()
                    }
                    "next", "skip" -> controls.skipToNext()
                    "previous", "prev", "back" -> controls.skipToPrevious()
                    "stop" -> controls.stop()
                    else -> return false
                }
                true
            }.getOrDefault(false)
        }
        return false
    }

    fun seekTo(context: Context, positionMs: Long): Boolean {
        if (!JarvisNotificationListener.isEnabled(context)) return false
        val controller = findPrimaryController(context) ?: return false
        return runCatching {
            controller.transportControls.seekTo(positionMs.coerceAtLeast(0L))
            true
        }.getOrDefault(false)
    }

    private fun findPrimaryController(context: Context): MediaController? {
        return runCatching {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val comp = ComponentName(context, JarvisNotificationListener::class.java)
            val sessions = msm.getActiveSessions(comp)
            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull { !it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() }
                ?: sessions.firstOrNull()
        }.getOrNull()
    }

    fun formatMs(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format("%d:%02d", m, s)
    }
}
