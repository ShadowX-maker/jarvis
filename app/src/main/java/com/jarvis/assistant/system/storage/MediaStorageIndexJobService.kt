package com.jarvis.assistant.system.storage

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.jarvis.assistant.media.gallery.engine.LocalPhotoIndexer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Low-battery, zero-WorkManager charging/idle background job for:
 * 1. Incremental `MediaStore` gallery indexing (`LocalPhotoIndexer`)
 * 2. Daily free-space delta snapshot (`PredictiveStorageForecaster`)
 */
class MediaStorageIndexJobService : JobService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        scope.launch {
            runCatching {
                LocalPhotoIndexer.syncIncremental(applicationContext, maxItems = 150)
                val summary = StorageDeepAnalyzer.analyze()
                PredictiveStorageForecaster.recordAndForecast(
                    applicationContext,
                    summary.totalBytes,
                    summary.freeBytes
                )
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val JOB_ID = 9901

        fun schedule(context: Context) {
            val js = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            val info = JobInfo.Builder(JOB_ID, ComponentName(context, MediaStorageIndexJobService::class.java))
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .setPeriodic(24L * 60L * 60L * 1000L)
                .setPersisted(true)
                .build()
            runCatching { js.schedule(info) }
        }
    }
}
