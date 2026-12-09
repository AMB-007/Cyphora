package com.shieldguard.app.domain.repository

import com.shieldguard.app.domain.model.ScheduledScanInterval
import com.shieldguard.app.domain.model.SecurityPreferences
import kotlinx.coroutines.flow.Flow

interface PreferencesRepository {
    fun observePreferences(): Flow<SecurityPreferences>

    suspend fun setRealTimeProtection(enabled: Boolean)

    suspend fun setScheduledScanEnabled(enabled: Boolean)

    suspend fun setScheduledInterval(interval: ScheduledScanInterval)

    suspend fun setUseDynamicColor(enabled: Boolean)

    suspend fun setLocalAdbPaired(paired: Boolean)

    suspend fun updateLastScanSummary(
        timestamp: Long,
        score: Int,
        appsScanned: Int,
        threatsFound: Int,
        junkBytesFound: Long,
    )

    suspend fun getKnownPackageVersion(packageName: String): Long?

    suspend fun setKnownPackageVersion(packageName: String, versionCode: Long)

    suspend fun getLastAlertedFindingKeys(): Set<String>

    suspend fun setLastAlertedFindingKeys(keys: Set<String>)
}
