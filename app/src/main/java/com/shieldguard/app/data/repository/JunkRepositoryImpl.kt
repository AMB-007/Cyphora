package com.shieldguard.app.data.repository

import android.os.Environment
import com.shieldguard.app.data.scanner.CacheStatsProvider
import com.shieldguard.app.data.scanner.DuplicateFileScanner
import com.shieldguard.app.data.scanner.JunkScanner
import com.shieldguard.app.data.scanner.LargeFileScanner
import com.shieldguard.app.data.scanner.MessengerMediaScanner
import com.shieldguard.app.data.scanner.SafeFileDeleter
import com.shieldguard.app.data.scanner.StorageAnalyzer
import com.shieldguard.app.data.scanner.StoragePermissionChecker
import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.DuplicateScanState
import com.shieldguard.app.domain.model.JunkCategory
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.JunkScanState
import com.shieldguard.app.domain.model.LargeFileScanState
import com.shieldguard.app.domain.model.MessengerMediaScanState
import com.shieldguard.app.domain.model.StorageBreakdown
import com.shieldguard.app.domain.repository.JunkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JunkRepositoryImpl @Inject constructor(
    private val junkScanner: JunkScanner,
    private val duplicateFileScanner: DuplicateFileScanner,
    private val largeFileScanner: LargeFileScanner,
    private val messengerMediaScanner: MessengerMediaScanner,
    private val storageAnalyzer: StorageAnalyzer,
    private val safeFileDeleter: SafeFileDeleter,
    private val storagePermissionChecker: StoragePermissionChecker,
    private val cacheStatsProvider: CacheStatsProvider,
) : JunkRepository {

    @Volatile
    private var latestScannedItems: List<JunkItem> = emptyList()

    private val allowedScannedPaths: MutableSet<String> = Collections.synchronizedSet(HashSet())

    override fun scanJunk(): Flow<JunkScanState> =
        junkScanner.scanExternalStorage().onEach { state ->
            if (state is JunkScanState.Result) {
                latestScannedItems = state.items
                registerAllowedPaths(state.items.map { it.path })
            }
        }

    override fun scanDuplicates(minSizeBytes: Long): Flow<DuplicateScanState> =
        duplicateFileScanner.scan(minSizeBytes).onEach { state ->
            if (state is DuplicateScanState.Result) {
                registerAllowedPaths(
                    state.groups.flatMap { group -> group.entries.map { it.path } },
                )
            }
        }

    override fun scanLargeFiles(minSizeBytes: Long): Flow<LargeFileScanState> =
        largeFileScanner.scan(minSizeBytes).onEach { state ->
            if (state is LargeFileScanState.Result) {
                registerAllowedPaths(state.items.map { it.item.path })
            }
        }

    override fun scanMessengerMedia(): Flow<MessengerMediaScanState> =
        messengerMediaScanner.scan().onEach { state ->
            if (state is MessengerMediaScanState.Result) {
                registerAllowedPaths(state.items.map { it.item.path })
            }
        }

    override suspend fun deleteSelectedJunk(items: List<JunkItem>): DeleteReport {
        val snapshotAllowed = synchronized(allowedScannedPaths) { allowedScannedPaths.toSet() }
        val storageRoot = Environment.getExternalStorageDirectory()
        val report = safeFileDeleter.delete(
            storageRoot = storageRoot,
            itemsToDelete = items,
            allowedScannedPaths = snapshotAllowed,
        )
        val failedSet = report.failedItems.toSet()
        val deletedPaths = items
            .map { it.path }
            .filterNot { it in failedSet }
            .toSet()
        if (deletedPaths.isNotEmpty()) {
            latestScannedItems = latestScannedItems.filterNot { item ->
                item.path in deletedPaths && item.category != JunkCategory.EMPTY_FOLDERS
            }
            synchronized(allowedScannedPaths) {
                allowedScannedPaths.removeAll(deletedPaths)
            }
        }
        return report
    }

    override fun getLatestScannedItems(): List<JunkItem> = latestScannedItems

    override fun hasStorageAccess(): Boolean = storagePermissionChecker.hasStorageAccess()

    override fun hasUsageAccess(): Boolean = storagePermissionChecker.hasUsageAccess()

    override suspend fun queryAppCaches(): List<AppCacheInfo> =
        cacheStatsProvider.queryAppCaches()

    override suspend fun getStorageBreakdown(
        knownAppCaches: List<AppCacheInfo>?,
        knownReclaimableJunkBytes: Long,
    ): StorageBreakdown = storageAnalyzer.analyze(
        knownAppCaches = knownAppCaches,
        knownReclaimableJunkBytes = knownReclaimableJunkBytes,
    )

    private fun registerAllowedPaths(paths: Collection<String>) {
        if (paths.isEmpty()) return
        synchronized(allowedScannedPaths) {
            allowedScannedPaths.addAll(paths)
        }
    }
}
