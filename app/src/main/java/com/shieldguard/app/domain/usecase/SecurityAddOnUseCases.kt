package com.shieldguard.app.domain.usecase

import com.shieldguard.app.domain.model.BundleImportResult
import com.shieldguard.app.domain.model.DormantAppInfo
import com.shieldguard.app.domain.model.PreInstallApkReport
import com.shieldguard.app.domain.model.ThreatIntelStatus
import com.shieldguard.app.domain.repository.AppSecurityRepository
import javax.inject.Inject

class InspectPreInstallApkUseCase @Inject constructor(
    private val appSecurityRepository: AppSecurityRepository,
) {
    suspend operator fun invoke(
        apkUriString: String,
        displayNameHint: String? = null,
    ): Result<PreInstallApkReport> =
        appSecurityRepository.inspectPreInstallApk(apkUriString, displayNameHint)
}

class FindDormantAppsUseCase @Inject constructor(
    private val appSecurityRepository: AppSecurityRepository,
) {
    suspend operator fun invoke(minInactiveDays: Int = 30): List<DormantAppInfo> =
        appSecurityRepository.findDormantApps(minInactiveDays)
}

class ManageThreatIntelUseCase @Inject constructor(
    private val appSecurityRepository: AppSecurityRepository,
) {
    suspend fun getStatus(): ThreatIntelStatus =
        appSecurityRepository.getThreatIntelStatus()

    suspend fun importBundle(rawJson: String): BundleImportResult =
        appSecurityRepository.importSignedThreatBundle(rawJson)
}
