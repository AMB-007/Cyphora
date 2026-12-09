package com.shieldguard.app.domain.repository

import com.shieldguard.app.domain.model.AppScanOutput
import com.shieldguard.app.domain.model.AppScanProgress
import com.shieldguard.app.domain.model.AuditedAppPermission
import com.shieldguard.app.domain.model.BundleImportResult
import com.shieldguard.app.domain.model.DormantAppInfo
import com.shieldguard.app.domain.model.PreInstallApkReport
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.model.ThreatIntelStatus

interface AppSecurityRepository {
    suspend fun scanInstalledApps(
        onProgress: (AppScanProgress) -> Unit = {},
    ): AppScanOutput

    suspend fun scanSinglePackage(packageName: String): List<ThreatFinding>

    suspend fun auditInstalledAppPermissions(): List<AuditedAppPermission>

    suspend fun getSignatureDbInfo(): Pair<Int, String>

    suspend fun getThreatIntelStatus(): ThreatIntelStatus

    suspend fun importSignedThreatBundle(rawJson: String): BundleImportResult

    suspend fun inspectPreInstallApk(
        apkUriString: String,
        displayNameHint: String? = null,
    ): Result<PreInstallApkReport>

    suspend fun findDormantApps(minInactiveDays: Int = 30): List<DormantAppInfo>
}
