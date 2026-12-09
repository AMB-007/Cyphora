package com.shieldguard.app.data.repository

import com.shieldguard.app.data.local.ScanHistoryDao
import com.shieldguard.app.data.local.ScanHistoryEntity
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.ScanHistoryRecord
import com.shieldguard.app.domain.model.ScanType
import com.shieldguard.app.domain.repository.ScanHistoryRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScanHistoryRepositoryImpl @Inject constructor(
    private val scanHistoryDao: ScanHistoryDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ScanHistoryRepository {

    override fun observeHistory(): Flow<List<ScanHistoryRecord>> =
        scanHistoryDao.observeAll().map { entities ->
            entities.map { entity ->
                val scanType = runCatching { ScanType.valueOf(entity.type) }
                    .getOrDefault(ScanType.SMART_SCAN)
                ScanHistoryRecord(
                    id = entity.id,
                    timestamp = entity.timestamp,
                    type = scanType,
                    durationMs = entity.durationMs,
                    appsScanned = entity.appsScanned,
                    threatsFound = entity.threatsFound,
                    junkBytesFound = entity.junkBytesFound,
                    junkBytesCleaned = entity.junkBytesCleaned,
                    score = entity.score,
                )
            }
        }

    override suspend fun saveHistory(record: ScanHistoryRecord): Long = withContext(ioDispatcher) {
        scanHistoryDao.insert(
            ScanHistoryEntity(
                id = record.id,
                timestamp = record.timestamp,
                type = record.type.name,
                durationMs = record.durationMs,
                appsScanned = record.appsScanned,
                threatsFound = record.threatsFound,
                junkBytesFound = record.junkBytesFound,
                junkBytesCleaned = record.junkBytesCleaned,
                score = record.score,
            ),
        )
    }

    override suspend fun deleteHistoryItem(id: Long) {
        withContext(ioDispatcher) {
            scanHistoryDao.deleteById(id)
        }
    }

    override suspend fun clearHistory() {
        withContext(ioDispatcher) {
            scanHistoryDao.clearAll()
        }
    }
}
