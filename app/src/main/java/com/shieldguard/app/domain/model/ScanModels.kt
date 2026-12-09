package com.shieldguard.app.domain.model

enum class ScanType {
    SMART_SCAN,
    APP_SCAN,
    JUNK_SCAN,
    SCHEDULED_SCAN,
    REALTIME_PACKAGE,
}

enum class SmartScanPhase {
    IDLE,
    SCANNING_APPS,
    SCANNING_JUNK,
    SAVING_RESULTS,
    COMPLETED,
    CANCELLED,
    ERROR,
}

data class SmartScanProgress(
    val phase: SmartScanPhase,
    val progress: Float,
    val currentItem: String,
)

data class AppScanProgress(
    val scannedCount: Int,
    val totalCount: Int,
    val currentPackage: String,
    val findingsCount: Int,
)

data class AppScanOutput(
    val appsScanned: Int,
    val findings: List<ThreatFinding>,
)

data class ScanResult(
    val timestamp: Long,
    val type: ScanType,
    val durationMs: Long,
    val appsScanned: Int,
    val findings: List<ThreatFinding>,
    val junkBytesFound: Long,
    val junkBytesCleaned: Long,
    val healthScore: HealthScore,
)

enum class ScoreBand {
    HEALTHY,
    ATTENTION,
    CRITICAL,
}

data class HealthScore(
    val score: Int,
    val band: ScoreBand,
    val threatPenalty: Int,
    val junkPenalty: Int,
    val stalenessPenalty: Int,
)

data class WhitelistApp(
    val packageName: String,
    val label: String,
    val addedAt: Long,
)

data class ScanHistoryRecord(
    val id: Long = 0L,
    val timestamp: Long,
    val type: ScanType,
    val durationMs: Long,
    val appsScanned: Int,
    val threatsFound: Int,
    val junkBytesFound: Long,
    val junkBytesCleaned: Long,
    val score: Int,
)

data class AppCacheInfo(
    val packageName: String,
    val appLabel: String,
    val cacheBytes: Long,
    val appBytes: Long,
    val dataBytes: Long,
)

enum class DangerousPermissionGroup {
    CAMERA,
    MICROPHONE,
    LOCATION,
    SMS,
    CONTACTS,
    CALL_LOG,
    OVERLAY,
    ACCESSIBILITY,
}

data class AuditedAppPermission(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val grantedGroups: Set<DangerousPermissionGroup>,
    val grantedPermissions: List<String>,
    val riskScore: Int,
)

enum class ScheduledScanInterval(val hours: Long) {
    HOURS_12(12L),
    HOURS_24(24L),
    WEEKLY(168L),
}

data class SecurityPreferences(
    val realTimeProtectionEnabled: Boolean = false,
    val scheduledScanEnabled: Boolean = false,
    val scheduledInterval: ScheduledScanInterval = ScheduledScanInterval.HOURS_24,
    val useDynamicColor: Boolean = false,
    val localAdbPaired: Boolean = false,
    val lastScanTimestamp: Long? = null,
    val lastKnownHealthScore: Int? = null,
    val lastAppsScanned: Int = 0,
    val lastThreatsFound: Int = 0,
    val lastJunkBytesFound: Long = 0L,
)
