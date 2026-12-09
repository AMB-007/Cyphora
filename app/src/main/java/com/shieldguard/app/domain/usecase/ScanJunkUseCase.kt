package com.shieldguard.app.domain.usecase

import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.JunkScanState
import com.shieldguard.app.domain.repository.JunkRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ScanJunkUseCase @Inject constructor(
    private val junkRepository: JunkRepository,
) {
    operator fun invoke(): Flow<JunkScanState> = junkRepository.scanJunk()

    fun hasStorageAccess(): Boolean = junkRepository.hasStorageAccess()

    fun getLatestScannedItems(): List<JunkItem> = junkRepository.getLatestScannedItems()
}
