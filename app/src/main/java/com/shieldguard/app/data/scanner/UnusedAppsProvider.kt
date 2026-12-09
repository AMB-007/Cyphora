package com.shieldguard.app.data.scanner

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.DormantAppInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Uses [UsageStatsManager] (requires PACKAGE_USAGE_STATS AppOps approval) to find user-installed
 * applications that have had zero or negligible foreground usage over a configurable day window.
 */
@Singleton
class UnusedAppsProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    suspend fun findDormantApps(
        minInactiveDays: Int = 30,
        nowMs: Long = System.currentTimeMillis(),
    ): List<DormantAppInfo> = withContext(ioDispatcher) {
        if (!hasUsageAccess()) return@withContext emptyList()

        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return@withContext emptyList()

        val windowMs = TimeUnit.DAYS.toMillis(LOOKBACK_WINDOW_DAYS)
        val rawStats = runCatching {
            usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_BEST,
                nowMs - windowMs,
                nowMs,
            )
        }.getOrDefault(emptyList())

        val lastUsedByPackage = HashMap<String, Long>(rawStats.size)
        for (stat in rawStats) {
            val prev = lastUsedByPackage[stat.packageName] ?: 0L
            if (stat.lastTimeUsed > prev) {
                lastUsedByPackage[stat.packageName] = stat.lastTimeUsed
            }
        }

        val pm = context.packageManager
        val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }

        val cutoffMs = nowMs - TimeUnit.DAYS.toMillis(minInactiveDays.toLong())
        val dormant = ArrayList<DormantAppInfo>()

        for (pkgInfo in installed) {
            coroutineContext.ensureActive()
            val appInfo = pkgInfo.applicationInfo ?: continue
            if (pkgInfo.packageName == context.packageName) continue
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystem) continue

            // Only surface apps that actually have a launcher entry or are interactive user apps
            val lastUsed = lastUsedByPackage[pkgInfo.packageName] ?: 0L
            val effectiveReferenceTime = if (lastUsed > 0L) lastUsed else pkgInfo.firstInstallTime
            if (effectiveReferenceTime > cutoffMs) continue

            val daysSince = TimeUnit.MILLISECONDS.toDays((nowMs - effectiveReferenceTime).coerceAtLeast(0L)).toInt()
            val apkSize = computeApkSize(appInfo)
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(pkgInfo.packageName)

            dormant += DormantAppInfo(
                packageName = pkgInfo.packageName,
                appLabel = label,
                versionName = pkgInfo.versionName ?: "unknown",
                lastUsedTimestampMs = lastUsed.takeIf { it > 0L },
                daysSinceLastUse = daysSince,
                neverUsedSinceStatsWindow = (lastUsed == 0L),
                apkBytes = apkSize,
            )
        }

        dormant.sortedWith(
            compareByDescending<DormantAppInfo> { it.daysSinceLastUse ?: Int.MAX_VALUE }
                .thenByDescending { it.apkBytes },
        )
    }

    private fun computeApkSize(appInfo: ApplicationInfo): Long {
        var total = 0L
        appInfo.sourceDir?.let { path ->
            runCatching { File(path) }.getOrNull()?.takeIf { it.isFile }?.let { total += it.length() }
        }
        appInfo.splitSourceDirs?.forEach { split ->
            runCatching { File(split) }.getOrNull()?.takeIf { it.isFile }?.let { total += it.length() }
        }
        return total
    }

    companion object {
        private const val LOOKBACK_WINDOW_DAYS = 180L
    }
}
