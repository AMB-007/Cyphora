package com.shieldguard.app.domain.repository

import com.shieldguard.app.domain.model.AppScanOutput
import com.shieldguard.app.domain.model.AppScanProgress
import com.shieldguard.app.domain.model.AuditedAppPermission
import com.shieldguard.app.domain.model.ThreatFinding

interface AppSecurityRepository {
    suspend fun scanInstalledApps(
        onProgress: (AppScanProgress) -> Unit = {},
    ): AppScanOutput

    suspend fun scanSinglePackage(packageName: String): List<ThreatFinding>

    suspend fun auditInstalledAppPermissions(): List<AuditedAppPermission>

    suspend fun getSignatureDbInfo(): Pair<Int, String>
}
