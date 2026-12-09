package com.shieldguard.app.data.repository

import android.os.Environment
import com.shieldguard.app.data.scanner.CacheStatsProvider
import com.shieldguard.app.data.scanner.JunkScanner
import com.shieldguard.app.data.scanner.SafeFileDeleter
import com.shieldguard.app.data.scanner.StoragePermissionChecker
import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.JunkScanState
import com.shieldguard.app.domain.repository.JunkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JunkRepositoryImpl @Inject constructor(
    private val junkScanner: JunkScanner,
    private val safeFileDeleter: SafeFileDeleter,
    private val storagePermissionChecker: StoragePermissionChecker,
    private val cacheStatsProvider: CacheStatsProvider,
) : JunkRepository {

    @Volatile
    private var latestScannedItems: List<JunkItem> = emptyList()

    override fun scanJunk(): Flow<JunkScanState> =
        junkScanner.scanExternalStorage().onEach { state ->
            if (state is JunkScanState.Result) {
                latestScannedItems = state.items
            }
        }

    override suspend fun deleteSelectedJunk(items: List<JunkItem>): DeleteReport {
        val currentAllowed = latestScannedItems.map { it.path }.toSet()
        val report = safeFileDeleter.delete(
            storageRoot = Environment.getExternalStorageDirectory(),
            itemsToDelete = items,
            allowedScannedPaths = currentAllowed,
        )
        val failedSet = report.failedItems.toSet()
        val attemptedSet = items.map { it.path }.toSet()
        latestScannedItems = latestScannedItems.filterNot { item ->
            item.path in attemptedSet && item.path !in failedSet
        }
        return report
    }

    override fun getLatestScannedItems(): List<JunkItem> = latestScannedItems

    override fun hasStorageAccess(): Boolean = storagePermissionChecker.hasStorageAccess()

    override fun hasUsageAccess(): Boolean = storagePermissionChecker.hasUsageAccess()

    override suspend fun queryAppCaches(): List<AppCacheInfo> =
        cacheStatsProvider.queryAppCaches()
}
