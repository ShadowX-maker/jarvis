package com.jarvis.assistant.system.storage.agi

import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.system.filemanager.FileOperationsEngine

/**
 * Combines `StorageStatsManager` app sizes with `UsageStatsManager` last-used timestamps
 * to surface Cold Bloat Apps (large user apps unused >= 30 days) with 1-tap jump to App Info.
 */
object StorageRoiRanker {

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    data class ColdAppItem(
        val packageName: String,
        val appName: String,
        val totalBytes: Long,
        val daysUnused: Int
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("package_name", packageName)
            addProperty("app_name", appName)
            addProperty("size_bytes", totalBytes)
            addProperty("size_human", FileOperationsEngine.formatBytes(totalBytes))
            addProperty("days_unused", daysUnused)
        }
    }

    data class RoiReport(
        val usageAccessGranted: Boolean,
        val coldApps: List<ColdAppItem>
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("usage_access_granted", usageAccessGranted)
            addProperty("cold_app_count", coldApps.size)
            val arr = JsonArray()
            coldApps.take(12).forEach { arr.add(it.toJson()) }
            add("cold_apps", arr)
        }
    }

    fun findColdApps(
        context: Context,
        minUnusedDays: Int = 30,
        minSizeBytes: Long = 50L * 1024L * 1024L
    ): RoiReport {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        val now = System.currentTimeMillis()
        val usageList = runCatching {
            usm?.queryUsageStats(
                UsageStatsManager.INTERVAL_MONTHLY,
                now - 90L * DAY_MS,
                now
            ).orEmpty()
        }.getOrDefault(emptyList())

        val hasAccess = usageList.isNotEmpty()
        val lastUsedMap = usageList.associate { it.packageName to it.lastTimeUsed }

        val pm = context.packageManager
        val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
        val userHandle = Process.myUserHandle()
        val cold = mutableListOf<ColdAppItem>()

        val apps = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        for (app in apps) {
            // Only user-installed apps; never flag system/critical packages or self.
            if ((app.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
            if (app.packageName == context.packageName) continue

            val sizeBytes = runCatching {
                val stats = ssm?.queryStatsForPackage(StorageManager.UUID_DEFAULT, app.packageName, userHandle)
                if (stats != null) stats.appBytes + stats.dataBytes + stats.cacheBytes else 0L
            }.getOrDefault(0L)

            if (sizeBytes < minSizeBytes) continue

            val lastUsed = lastUsedMap[app.packageName] ?: 0L
            val daysUnused = if (lastUsed > 0L) ((now - lastUsed) / DAY_MS).toInt() else -1

            if (!hasAccess || daysUnused >= minUnusedDays) {
                val label = runCatching { pm.getApplicationLabel(app).toString() }.getOrDefault(app.packageName)
                cold.add(
                    ColdAppItem(
                        packageName = app.packageName,
                        appName = label,
                        totalBytes = sizeBytes,
                        daysUnused = if (daysUnused >= 0) daysUnused else 0
                    )
                )
            }
        }

        return RoiReport(
            usageAccessGranted = hasAccess,
            coldApps = cold.sortedByDescending { it.totalBytes }.take(20)
        )
    }

    fun openAppSettings(context: Context, packageName: String) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
