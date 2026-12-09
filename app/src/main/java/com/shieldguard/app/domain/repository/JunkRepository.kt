package com.shieldguard.app.domain.repository

import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.JunkScanState
import kotlinx.coroutines.flow.Flow

interface JunkRepository {
    fun scanJunk(): Flow<JunkScanState>

    suspend fun deleteSelectedJunk(items: List<JunkItem>): DeleteReport

    fun getLatestScannedItems(): List<JunkItem>

    fun hasStorageAccess(): Boolean

    fun hasUsageAccess(): Boolean

    suspend fun queryAppCaches(): List<AppCacheInfo>
}
