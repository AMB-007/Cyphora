package com.shieldguard.app.domain.usecase

import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.model.DuplicateScanState
import com.shieldguard.app.domain.model.LargeFileScanState
import com.shieldguard.app.domain.model.MessengerMediaScanState
import com.shieldguard.app.domain.model.StorageBreakdown
import com.shieldguard.app.domain.repository.JunkRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ScanDuplicatesUseCase @Inject constructor(
    private val junkRepository: JunkRepository,
) {
    operator fun invoke(minSizeBytes: Long = 1024L): Flow<DuplicateScanState> =
        junkRepository.scanDuplicates(minSizeBytes)
}

class ScanLargeFilesUseCase @Inject constructor(
    private val junkRepository: JunkRepository,
) {
    operator fun invoke(minSizeBytes: Long = 25L * 1024L * 1024L): Flow<LargeFileScanState> =
        junkRepository.scanLargeFiles(minSizeBytes)
}

class ScanMessengerMediaUseCase @Inject constructor(
    private val junkRepository: JunkRepository,
) {
    operator fun invoke(): Flow<MessengerMediaScanState> =
        junkRepository.scanMessengerMedia()
}

class GetStorageBreakdownUseCase @Inject constructor(
    private val junkRepository: JunkRepository,
) {
    suspend operator fun invoke(
        knownAppCaches: List<AppCacheInfo>? = null,
        knownReclaimableJunkBytes: Long = 0L,
    ): StorageBreakdown = junkRepository.getStorageBreakdown(
        knownAppCaches = knownAppCaches,
        knownReclaimableJunkBytes = knownReclaimableJunkBytes,
    )
}
