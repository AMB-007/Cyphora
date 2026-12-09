package com.shieldguard.app.domain.model

enum class JunkCategory {
    OBSOLETE_APKS,
    TEMP_LOG_BACKUP,
    EMPTY_FOLDERS,
    THUMBNAILS,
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
