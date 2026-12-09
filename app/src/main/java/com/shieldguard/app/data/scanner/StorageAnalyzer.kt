package com.shieldguard.app.data.scanner

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.model.StorageBreakdown
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Computes real on-device storage distribution from [StorageStatsManager] (fallback [StatFs])
 * combined with [CacheStatsProvider] app metrics and latest scanned reclaimable junk totals.
 */
@Singleton
class StorageAnalyzer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cacheStatsProvider: CacheStatsProvider,
    private val storagePermissionChecker: StoragePermissionChecker,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun analyze(
        knownAppCaches: List<AppCacheInfo>? = null,
        knownReclaimableJunkBytes: Long = 0L,
    ): StorageBreakdown = withContext(ioDispatcher) {
        val (totalBytes, freeBytes) = readVolumeCapacity()
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)

        val hasUsage = storagePermissionChecker.hasUsageAccess()
        val appStats = knownAppCaches ?: if (hasUsage) {
            cacheStatsProvider.queryAppCaches()
        } else {
            emptyList()
        }

        val cachesBytes = appStats.sumOf { it.cacheBytes }.coerceAtLeast(0L)
        val rawAppsData = appStats.sumOf { it.appBytes + it.dataBytes }.coerceAtLeast(0L)
        val boundedAppsData = rawAppsData.coerceAtMost((usedBytes - cachesBytes).coerceAtLeast(0L))
        val boundedJunk = knownReclaimableJunkBytes.coerceIn(0L, usedBytes)
        val remainingUsed = (usedBytes - boundedAppsData - cachesBytes - boundedJunk).coerceAtLeast(0L)

        StorageBreakdown(
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            usedBytes = usedBytes,
            appsAndDataBytes = boundedAppsData,
            appCachesBytes = cachesBytes,
            reclaimableJunkBytes = boundedJunk,
            mediaAndOtherBytes = remainingUsed,
            hasUsageBreakdown = hasUsage,
        )
    }

    private fun readVolumeCapacity(): Pair<Long, Long> {
        val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
        if (ssm != null) {
            val fromSsm = runCatching {
                val total = ssm.getTotalBytes(StorageManager.UUID_DEFAULT)
                val free = ssm.getFreeBytes(StorageManager.UUID_DEFAULT)
                if (total > 0L) total to free.coerceIn(0L, total) else null
            }.getOrNull()
            if (fromSsm != null) return fromSsm
        }

        val root = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        if (root != null && root.exists()) {
            val statFs = runCatching { StatFs(root.absolutePath) }.getOrNull()
            if (statFs != null) {
                val total = statFs.totalBytes
                val free = statFs.availableBytes.coerceIn(0L, total)
                return total to free
            }
        }
        return 0L to 0L
    }
}
