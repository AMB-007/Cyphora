package com.shieldguard.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shieldguard.app.domain.model.ScheduledScanInterval
import com.shieldguard.app.domain.model.SecurityPreferences
import com.shieldguard.app.domain.repository.PreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.cyphoraDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cyphora_preferences",
)

@Singleton
class PreferencesRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : PreferencesRepository {

    private object Keys {
        val REALTIME_PROTECTION = booleanPreferencesKey("realtime_protection_enabled")
        val SCHEDULED_SCAN_ENABLED = booleanPreferencesKey("scheduled_scan_enabled")
        val SCHEDULED_INTERVAL_HOURS = longPreferencesKey("scheduled_interval_hours")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val LOCAL_ADB_PAIRED = booleanPreferencesKey("local_adb_paired")
        val LAST_SCAN_TIMESTAMP = longPreferencesKey("last_scan_timestamp")
        val LAST_HEALTH_SCORE = intPreferencesKey("last_health_score")
        val LAST_APPS_SCANNED = intPreferencesKey("last_apps_scanned")
        val LAST_THREATS_FOUND = intPreferencesKey("last_threats_found")
        val LAST_JUNK_BYTES_FOUND = longPreferencesKey("last_junk_bytes_found")
        val LAST_ALERTED_FINDINGS = stringSetPreferencesKey("last_alerted_finding_keys")

        fun knownPackageVersion(packageName: String) =
            longPreferencesKey("pkg_ver_$packageName")
    }

    override fun observePreferences(): Flow<SecurityPreferences> =
        context.cyphoraDataStore.data.map { prefs ->
            val intervalHours = prefs[Keys.SCHEDULED_INTERVAL_HOURS] ?: 24L
            val interval = ScheduledScanInterval.entries.firstOrNull { it.hours == intervalHours }
                ?: ScheduledScanInterval.HOURS_24
            SecurityPreferences(
                realTimeProtectionEnabled = prefs[Keys.REALTIME_PROTECTION] ?: false,
                scheduledScanEnabled = prefs[Keys.SCHEDULED_SCAN_ENABLED] ?: false,
                scheduledInterval = interval,
                useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
                localAdbPaired = prefs[Keys.LOCAL_ADB_PAIRED] ?: false,
                lastScanTimestamp = prefs[Keys.LAST_SCAN_TIMESTAMP],
                lastKnownHealthScore = prefs[Keys.LAST_HEALTH_SCORE],
                lastAppsScanned = prefs[Keys.LAST_APPS_SCANNED] ?: 0,
                lastThreatsFound = prefs[Keys.LAST_THREATS_FOUND] ?: 0,
                lastJunkBytesFound = prefs[Keys.LAST_JUNK_BYTES_FOUND] ?: 0L,
            )
        }

    override suspend fun setRealTimeProtection(enabled: Boolean) {
        context.cyphoraDataStore.edit { prefs ->
            prefs[Keys.REALTIME_PROTECTION] = enabled
        }
    }

    override suspend fun setScheduledScanEnabled(enabled: Boolean) {
        context.cyphoraDataStore.edit { prefs ->
            prefs[Keys.SCHEDULED_SCAN_ENABLED] = enabled
        }
    }

    override suspend fun setScheduledInterval(interval: ScheduledScanInterval) {
        context.cyphoraDataStore.edit { prefs ->
            prefs[Keys.SCHEDULED_INTERVAL_HOURS] = interval.hours
        }
    }

    override suspend fun setUseDynamicColor(enabled: Boolean) {
        context.cyphoraDataStore.edit { prefs ->
            prefs[Keys.USE_DYNAMIC_COLOR] = enabled
        }
    }

    override suspend fun setLocalAdbPaired(paired: Boolean) {
        context.cyphoraDataStore.edit { prefs ->
            prefs[Keys.LOCAL_ADB_PAIRED] = paired
        }
    }

    override suspend fun updateLastScanSummary(
        timestamp: Long,
        score: Int,
        appsScanned: Int,
        threatsFound: Int,
        junkBytesFound: Long,
    ) {
        context.cyphoraDataStore.edit { prefs ->
            prefs[Keys.LAST_SCAN_TIMESTAMP] = timestamp
            prefs[Keys.LAST_HEALTH_SCORE] = score
            prefs[Keys.LAST_APPS_SCANNED] = appsScanned
            prefs[Keys.LAST_THREATS_FOUND] = threatsFound
            prefs[Keys.LAST_JUNK_BYTES_FOUND] = junkBytesFound
        }
    }

    override suspend fun getKnownPackageVersion(packageName: String): Long? =
        context.cyphoraDataStore.data.first()[Keys.knownPackageVersion(packageName)]

    override suspend fun setKnownPackageVersion(packageName: String, versionCode: Long) {
        context.cyphoraDataStore.edit { prefs ->
            prefs[Keys.knownPackageVersion(packageName)] = versionCode
        }
    }

    override suspend fun getLastAlertedFindingKeys(): Set<String> =
        context.cyphoraDataStore.data.first()[Keys.LAST_ALERTED_FINDINGS] ?: emptySet()

    override suspend fun setLastAlertedFindingKeys(keys: Set<String>) {
        context.cyphoraDataStore.edit { prefs ->
            prefs[Keys.LAST_ALERTED_FINDINGS] = keys
        }
    }
}
