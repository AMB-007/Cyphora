package com.shieldguard.app.domain.usecase

import com.shieldguard.app.domain.model.AppScanOutput
import com.shieldguard.app.domain.model.AppScanProgress
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.repository.AppSecurityRepository
import javax.inject.Inject

class ScanAppsUseCase @Inject constructor(
    private val appSecurityRepository: AppSecurityRepository,
) {
    suspend operator fun invoke(
        onProgress: (AppScanProgress) -> Unit = {},
    ): AppScanOutput = appSecurityRepository.scanInstalledApps(onProgress)

    suspend fun scanSinglePackage(packageName: String): List<ThreatFinding> =
        appSecurityRepository.scanSinglePackage(packageName)
}
