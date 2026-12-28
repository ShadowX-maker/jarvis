package com.jarvis.assistant.security.sovereign

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.jarvis.assistant.security.agi.SelfRedTeamAgent
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.ui.SecurityViewModel
import com.jarvis.assistant.service.JarvisProactiveEngine
import java.util.concurrent.Executors

/**
 * Lightweight weekly self-audit & threat-hunt JobService (zero extra APK deps).
 * Runs ONLY while charging & device idle so idle battery drain is zero.
 */
class CyberDefenseJobService : JobService() {

    @Volatile
    private var cancelled = false
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "friday-weekly-defense").apply { isDaemon = true }
    }

    override fun onStartJob(params: JobParameters?): Boolean {
        cancelled = false
        val appContext = applicationContext
        executor.execute {
            try {
                if (cancelled) return@execute
                runWeeklyDefenseAudit(appContext)
            } finally {
                runCatching { jobFinished(params, false) }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        cancelled = true
        return false
    }

    private fun runWeeklyDefenseAudit(context: Context) {
        val dao = SecurityDatabase.getInstance(context).dao
        val nowMs = System.currentTimeMillis()
        val auditTrail = DecisionAuditTrail.getInstance(context)

        val redTeam = SelfRedTeamAgent.runAudit(context)
        if (redTeam.passedCount < redTeam.totalProbes) {
            val topLink = redTeam.weakestLinks.firstOrNull().orEmpty()
            dao.insertLog(
                SecurityLogEntity(
                    timestamp = nowMs,
                    category = SecurityCategory.PERMISSION,
                    severity = SecuritySeverity.HIGH,
                    title = "Weekly Red-Team Audit found gap (${redTeam.score}%)",
                    details = topLink,
                    isResolved = false
                )
            )
            auditTrail.log(
                DecisionAuditTrail.DecisionRecord(
                    module = "SelfRedTeamAgent",
                    actionTaken = "WEEKLY_GAP_FOUND",
                    confidence = 0.88f,
                    taintLevel = SwarmTrustGate.TaintLevel.TRUSTED_LOCAL.name,
                    reasoningSummary = "Score ${redTeam.score}% (${redTeam.passedCount}/${redTeam.totalProbes}). $topLink"
                )
            )
        }

        val huntFindings = AutonomousHunterAgent.runHunt(context)
        val flagged = huntFindings.filter { it.status != AutonomousHunterAgent.HuntStatus.DISMISSED }
        if (flagged.isNotEmpty()) {
            val summary = flagged.joinToString("; ") { "${it.hypothesisId}: ${it.evidenceSummary}" }
            dao.insertLog(
                SecurityLogEntity(
                    timestamp = nowMs,
                    category = SecurityCategory.PERMISSION,
                    severity = SecuritySeverity.HIGH,
                    title = "Weekly Threat Hunt flagged ${flagged.size} pattern(s)",
                    details = summary,
                    isResolved = false
                )
            )
            auditTrail.log(
                DecisionAuditTrail.DecisionRecord(
                    module = "AutonomousHunterAgent",
                    actionTaken = "WEEKLY_HUNT_FLAG",
                    confidence = 0.86f,
                    taintLevel = SwarmTrustGate.TaintLevel.TRUSTED_LOCAL.name,
                    reasoningSummary = summary
                )
            )
            JarvisProactiveEngine.postSecurityAlert(
                context = context,
                notifId = 5450,
                title = "Weekly Threat Hunt: ${flagged.size} Flag(s)",
                body = flagged.first().evidenceSummary
            )
        }

        runCatching { PredictiveDefenseEngine.evaluateDevice(context) }
        CyberBrainRuntime.refreshTrustAndCorrelateSync(context)
        runCatching { SecurityViewModel.getInstance(context).recomputeScore() }
    }

    companion object {
        const val JOB_ID = 9051
        private const val WEEKLY_INTERVAL_MS = 7L * 24L * 60L * 60L * 1000L

        fun scheduleIfNeeded(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                if (scheduler.getPendingJob(JOB_ID) != null) return

                val info = JobInfo.Builder(
                    JOB_ID,
                    ComponentName(appContext, CyberDefenseJobService::class.java)
                )
                    .setPeriodic(WEEKLY_INTERVAL_MS)
                    .setRequiresCharging(true)
                    .setRequiresDeviceIdle(true)
                    .setPersisted(true)
                    .build()

                scheduler.schedule(info)
            }
        }
    }
}
