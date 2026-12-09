package com.shieldguard.app.domain.repository

import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.DuplicateScanState
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.JunkScanState
import com.shieldguard.app.domain.model.LargeFileScanState
import com.shieldguard.app.domain.model.MessengerMediaScanState
import com.shieldguard.app.domain.model.StorageBreakdown
import kotlinx.coroutines.flow.Flow

interface JunkRepository {
    fun scanJunk(): Flow<JunkScanState>

    fun scanDuplicates(minSizeBytes: Long = 1024L): Flow<DuplicateScanState>

    fun scanLargeFiles(minSizeBytes: Long = 25L * 1024L * 1024L): Flow<LargeFileScanState>

    fun scanMessengerMedia(): Flow<MessengerMediaScanState>

    suspend fun deleteSelectedJunk(items: List<JunkItem>): DeleteReport

    fun getLatestScannedItems(): List<JunkItem>

    fun hasStorageAccess(): Boolean

    fun hasUsageAccess(): Boolean

    suspend fun queryAppCaches(): List<AppCacheInfo>

    suspend fun getStorageBreakdown(
        knownAppCaches: List<AppCacheInfo>? = null,
        knownReclaimableJunkBytes: Long = 0L,
    ): StorageBreakdown
}
