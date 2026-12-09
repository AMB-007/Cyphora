package com.shieldguard.app.domain.model

enum class JunkCategory {
    OBSOLETE_APKS,
    TEMP_LOG_BACKUP,
    EMPTY_FOLDERS,
    THUMBNAILS,
    DUPLICATE_FILES,
    LARGE_FILES,
    MESSENGER_MEDIA,
}

enum class ApkInstallStatus {
    INSTALLED_SAME_OR_OLDER,
    INSTALLED_NEWER_VERSION,
    NOT_INSTALLED,
}

data class JunkItem(
    val path: String,
    val name: String,
    val category: JunkCategory,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val apkStatus: ApkInstallStatus? = null,
    val apkPackageName: String? = null,
    val apkVersionName: String? = null,
    val isSelected: Boolean = true,
)

data class DeleteReport(
    val freedBytes: Long,
    val deletedCount: Int,
    val failedItems: List<String>,
)

sealed interface JunkScanState {
    data object Idle : JunkScanState

    data class Scanning(
        val progress: Float,
        val currentPath: String,
        val bytesFound: Long,
        val itemsFound: Int,
    ) : JunkScanState

    data class Result(
        val items: List<JunkItem>,
        val totalBytes: Long,
        val scanDurationMs: Long,
    ) : JunkScanState

    data class Error(
        val message: String,
    ) : JunkScanState
}

data class StorageBreakdown(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val appsAndDataBytes: Long,
    val appCachesBytes: Long,
    val reclaimableJunkBytes: Long,
    val mediaAndOtherBytes: Long,
    val hasUsageBreakdown: Boolean,
)

data class DuplicateFileEntry(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val sha256: String,
    val isRecommendedKeep: Boolean,
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val entries: List<DuplicateFileEntry>,
) {
    val reclaimableBytes: Long
        get() = (entries.size - 1).coerceAtLeast(0).toLong() * sizeBytes
}

sealed interface DuplicateScanState {
    data object Idle : DuplicateScanState
    data class Scanning(val filesEvaluated: Int, val currentPath: String) : DuplicateScanState
    data class Result(val groups: List<DuplicateGroup>, val totalReclaimableBytes: Long) : DuplicateScanState
    data class Error(val message: String) : DuplicateScanState
}

enum class LargeFileKind {
    VIDEO,
    ARCHIVE_APK,
    DOCUMENT,
    AUDIO,
    IMAGE,
    OTHER,
}

data class LargeFileItem(
    val item: JunkItem,
    val kind: LargeFileKind,
    val folderDisplay: String,
)

sealed interface LargeFileScanState {
    data object Idle : LargeFileScanState
    data class Scanning(val filesEvaluated: Int, val currentPath: String) : LargeFileScanState
    data class Result(val items: List<LargeFileItem>, val totalBytes: Long) : LargeFileScanState
    data class Error(val message: String) : LargeFileScanState
}

enum class MessengerCategory {
    WHATSAPP_VOICE,
    WHATSAPP_STATUSES,
    WHATSAPP_SENT,
    WHATSAPP_MEDIA,
    TELEGRAM_MEDIA,
    TELEGRAM_DOCUMENTS,
}

data class MessengerMediaItem(
    val item: JunkItem,
    val category: MessengerCategory,
)

sealed interface MessengerMediaScanState {
    data object Idle : MessengerMediaScanState
    data class Scanning(val currentPath: String, val itemsFound: Int) : MessengerMediaScanState
    data class Result(val items: List<MessengerMediaItem>, val totalBytes: Long) : MessengerMediaScanState
    data class Error(val message: String) : MessengerMediaScanState
}

sealed interface ShizukuStatus {
    data object NotInstalled : ShizukuStatus
    data object ServiceNotRunning : ShizukuStatus
    data object PermissionRequired : ShizukuStatus
    data class Ready(val uid: Int, val version: Int) : ShizukuStatus
}

data class ShizukuCacheCleanResult(
    val success: Boolean,
    val freedBytes: Long,
    val appsRemainingWithCache: Int,
    val message: String,
)

sealed interface LocalAdbStatus {
    data object UnsupportedApi : LocalAdbStatus
    data object NeedsPairing : LocalAdbStatus
    data class PairingListening(val discoveredHost: String?, val discoveredPort: Int?) : LocalAdbStatus
    data object PairedReady : LocalAdbStatus
}

data class AdbCacheCleanResult(
    val success: Boolean,
    val freedBytes: Long,
    val appsRemainingWithCache: Int,
    val message: String,
    val needsRePairing: Boolean = false,
)
