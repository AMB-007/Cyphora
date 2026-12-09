package com.shieldguard.app.data.repository

import com.shieldguard.app.data.scanner.PackageScanner
import com.shieldguard.app.domain.model.AppScanOutput
import com.shieldguard.app.domain.model.AppScanProgress
import com.shieldguard.app.domain.model.AuditedAppPermission
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.repository.AppSecurityRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppSecurityRepositoryImpl @Inject constructor(
    private val packageScanner: PackageScanner,
) : AppSecurityRepository {

    override suspend fun scanInstalledApps(
        onProgress: (AppScanProgress) -> Unit,
    ): AppScanOutput = packageScanner.scanAll(onProgress)

    override suspend fun scanSinglePackage(packageName: String): List<ThreatFinding> =
        packageScanner.scanSinglePackage(packageName)

    override suspend fun auditInstalledAppPermissions(): List<AuditedAppPermission> =
        packageScanner.auditPermissions()

    override suspend fun getSignatureDbInfo(): Pair<Int, String> =
        packageScanner.getSignatureDbInfo()
}
