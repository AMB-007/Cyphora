package com.shieldguard.app.data.scanner

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.AppCacheInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CacheStatsProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storagePermissionChecker: StoragePermissionChecker,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun queryAppCaches(): List<AppCacheInfo> = withContext(ioDispatcher) {
        if (!storagePermissionChecker.hasUsageAccess()) {
            return@withContext emptyList()
        }

        val storageStatsManager =
            context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
                ?: return@withContext emptyList()
        val pm = context.packageManager
        val userHandle = Process.myUserHandle()
        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }

        packages.mapNotNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            runCatching {
                val stats = storageStatsManager.queryStatsForPackage(
                    StorageManager.UUID_DEFAULT,
                    pkgInfo.packageName,
                    userHandle,
                )
                val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
                    .getOrDefault(pkgInfo.packageName)
                AppCacheInfo(
                    packageName = pkgInfo.packageName,
                    appLabel = label,
                    cacheBytes = stats.cacheBytes,
                    appBytes = stats.appBytes,
                    dataBytes = stats.dataBytes,
                )
            }.getOrNull()
        }
            .filter { it.cacheBytes > 0L }
            .sortedByDescending { it.cacheBytes }
    }
}
