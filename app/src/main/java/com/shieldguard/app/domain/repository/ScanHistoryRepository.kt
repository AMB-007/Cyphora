package com.shieldguard.app.domain.repository

import com.shieldguard.app.domain.model.ScanHistoryRecord
import kotlinx.coroutines.flow.Flow

interface ScanHistoryRepository {
    fun observeHistory(): Flow<List<ScanHistoryRecord>>

    suspend fun saveHistory(record: ScanHistoryRecord): Long

    suspend fun deleteHistoryItem(id: Long)

    suspend fun clearHistory()
}
