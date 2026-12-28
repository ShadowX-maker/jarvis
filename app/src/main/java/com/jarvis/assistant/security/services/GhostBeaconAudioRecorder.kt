package com.jarvis.assistant.security.services

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.io.File

/**
 * Captures a compact 10-second silent ambient audio clip (.m4a AAC) for Ghost Beacon #LISTEN.
 * Caller is responsible for shredding the file after Telegram upload (or queuing offline).
 */
object GhostBeaconAudioRecorder {

    suspend fun recordClip(context: Context, durationMs: Long = 10_000L): File? {
        val appContext = context.applicationContext
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return null
        }

        val outFile = File(appContext.cacheDir, "gb_ambient_${System.currentTimeMillis()}.m4a")
        val recorder = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
        }.getOrNull() ?: return null

        com.jarvis.assistant.security.telemetry.FridayMediaLease.acquireMic()
        return try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioSamplingRate(16_000)
            recorder.setAudioEncodingBitRate(32_000)
            recorder.setOutputFile(outFile.absolutePath)
            recorder.prepare()
            recorder.start()
            delay(durationMs.coerceIn(3_000L, 15_000L))
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            outFile.takeIf { it.exists() && it.length() > 500L }
        } catch (_: Throwable) {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            runCatching { outFile.delete() }
            null
        } finally {
            com.jarvis.assistant.security.telemetry.FridayMediaLease.releaseMic()
        }
    }
}
