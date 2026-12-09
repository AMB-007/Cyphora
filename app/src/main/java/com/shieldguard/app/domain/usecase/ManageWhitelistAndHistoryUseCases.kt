package com.shieldguard.app.domain.usecase

import com.shieldguard.app.domain.model.ScanHistoryRecord
import com.shieldguard.app.domain.model.ScanType
import com.shieldguard.app.domain.repository.ScanHistoryRepository
import com.shieldguard.app.domain.repository.WhitelistRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ManageWhitelistUseCase @Inject constructor(
    private val whitelistRepository: WhitelistRepository,
) {
    fun observeWhitelist() = whitelistRepository.observeWhitelist()

    suspend fun getWhitelistedPackageNames(): Set<String> =
        whitelistRepository.getWhitelistedPackageNames()

    suspend fun addToWhitelist(packageName: String, label: String) =
        whitelistRepository.addToWhitelist(packageName, label)

    suspend fun removeFromWhitelist(packageName: String) =
        whitelistRepository.removeFromWhitelist(packageName)
}

class GetScanHistoryUseCase @Inject constructor(
    private val scanHistoryRepository: ScanHistoryRepository,
) {
    fun observeHistory(): Flow<List<ScanHistoryRecord>> = scanHistoryRepository.observeHistory()

    suspend fun saveHistory(record: ScanHistoryRecord): Long =
        scanHistoryRepository.saveHistory(record)

    suspend fun deleteHistoryItem(id: Long) = scanHistoryRepository.deleteHistoryItem(id)

    suspend fun clearHistory() = scanHistoryRepository.clearHistory()

    suspend fun saveQuickRecord(
        timestamp: Long,
        type: ScanType,
        durationMs: Long,
        appsScanned: Int,
        threatsFound: Int,
        junkBytesFound: Long,
        junkBytesCleaned: Long,
        score: Int,
    ): Long = saveHistory(
        ScanHistoryRecord(
            timestamp = timestamp,
            type = type,
            durationMs = durationMs,
            appsScanned = appsScanned,
            threatsFound = threatsFound,
            junkBytesFound = junkBytesFound,
            junkBytesCleaned = junkBytesCleaned,
            score = score,
        ),
    )
}
