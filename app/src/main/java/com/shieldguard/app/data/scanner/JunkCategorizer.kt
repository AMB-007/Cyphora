package com.shieldguard.app.data.scanner

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.shieldguard.app.domain.model.ApkInstallStatus
import com.shieldguard.app.domain.model.JunkCategory
import com.shieldguard.app.domain.model.JunkItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class ApkArchiveMetadata(
    val packageName: String?,
    val versionName: String?,
    val installStatus: ApkInstallStatus,
)

fun interface ApkArchiveInspector {
    fun inspect(apkFile: File): ApkArchiveMetadata
}

@Singleton
class AndroidApkArchiveInspector @Inject constructor(
    @ApplicationContext private val context: Context,
) : ApkArchiveInspector {

    override fun inspect(apkFile: File): ApkArchiveMetadata {
        val pm = context.packageManager
        val archiveInfo = getPackageArchiveInfoCompat(pm, apkFile.absolutePath)
            ?: return ApkArchiveMetadata(null, null, ApkInstallStatus.NOT_INSTALLED)

        val pkgName = archiveInfo.packageName
        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        val archiveVersionName = archiveInfo.versionName

        val installedInfo = getInstalledPackageInfoCompat(pm, pkgName)
            ?: return ApkArchiveMetadata(pkgName, archiveVersionName, ApkInstallStatus.NOT_INSTALLED)

        val installedVersionCode = PackageInfoCompat.getLongVersionCode(installedInfo)
        val status = if (installedVersionCode >= archiveVersionCode) {
            ApkInstallStatus.INSTALLED_SAME_OR_OLDER
        } else {
            ApkInstallStatus.INSTALLED_NEWER_VERSION
        }
        return ApkArchiveMetadata(
            packageName = pkgName,
            versionName = archiveVersionName,
            installStatus = status,
        )
    }

    private fun getPackageArchiveInfoCompat(pm: PackageManager, path: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(path, 0)
            }
        }.getOrNull()
    }

    private fun getInstalledPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        }.getOrNull()
    }
}

/**
 * Metadata tracked per visited directory during iterative walk so empty directories
 * can be computed bottom-up without recursion.
 */
data class DirectoryWalkRecord(
    val directory: File,
    val childDirectories: List<File>,
    val hasFiles: Boolean,
    val hasNomedia: Boolean,
    val hasSkippedOrUnreadableChildren: Boolean,
)

/**
 * Pure categorizer for storage files and bottom-up empty folder evaluation.
 */
class JunkCategorizer @Inject constructor(
    private val apkArchiveInspector: ApkArchiveInspector,
) {
    fun categorizeFile(
        file: File,
        isInsideThumbnailsDir: Boolean,
    ): JunkItem? {
        val lowerName = file.name.lowercase(Locale.ROOT)
        val sizeBytes = runCatching { file.length() }.getOrDefault(0L)
        val lastModified = runCatching { file.lastModified() }.getOrDefault(0L)

        if (isInsideThumbnailsDir) {
            return JunkItem(
                path = file.absolutePath,
                name = file.name,
                category = JunkCategory.THUMBNAILS,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModified,
                isSelected = true,
            )
        }

        if (lowerName.endsWith(".apk")) {
            val meta = apkArchiveInspector.inspect(file)
            return JunkItem(
                path = file.absolutePath,
                name = file.name,
                category = JunkCategory.OBSOLETE_APKS,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModified,
                apkStatus = meta.installStatus,
                apkPackageName = meta.packageName,
                apkVersionName = meta.versionName,
                isSelected = meta.installStatus != ApkInstallStatus.INSTALLED_NEWER_VERSION,
            )
        }

        val matchesTempExtension = TEMP_LOG_BACKUP_EXTENSIONS.any { ext -> lowerName.endsWith(ext) }
        if (matchesTempExtension) {
            return JunkItem(
                path = file.absolutePath,
                name = file.name,
                category = JunkCategory.TEMP_LOG_BACKUP,
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModified,
                isSelected = true,
            )
        }

        return null
    }

    /**
     * Evaluates empty folders bottom-up from [records] (ordered parent-before-child during walk).
     * Excludes [rootDir], protected standard directories, folders containing `.nomedia`,
     * and folders with skipped/unreadable subtrees.
     */
    fun computeEmptyFoldersBottomUp(
        rootDir: File,
        records: List<DirectoryWalkRecord>,
    ): List<JunkItem> {
        val rootCanonical = runCatching { rootDir.canonicalPath }.getOrElse { rootDir.absolutePath }
        val emptyMap = HashMap<String, Boolean>(records.size)
        val results = mutableListOf<JunkItem>()

        for (i in records.indices.reversed()) {
            val rec = records[i]
            val dirCanonical = runCatching { rec.directory.canonicalPath }
                .getOrElse { rec.directory.absolutePath }

            val allChildrenEmpty = rec.childDirectories.all { child ->
                val childCanonical = runCatching { child.canonicalPath }.getOrElse { child.absolutePath }
                emptyMap[childCanonical] == true
            }

            val effectivelyEmpty = !rec.hasFiles &&
                !rec.hasNomedia &&
                !rec.hasSkippedOrUnreadableChildren &&
                allChildrenEmpty

            emptyMap[dirCanonical] = effectivelyEmpty

            if (effectivelyEmpty &&
                dirCanonical != rootCanonical &&
                !isProtectedStandardDirectory(rootDir, rec.directory)
            ) {
                results += JunkItem(
                    path = rec.directory.absolutePath,
                    name = rec.directory.name,
                    category = JunkCategory.EMPTY_FOLDERS,
                    sizeBytes = 0L,
                    lastModifiedMs = runCatching { rec.directory.lastModified() }.getOrDefault(0L),
                    isSelected = true,
                )
            }
        }

        return results
    }

    companion object {
        val TEMP_LOG_BACKUP_EXTENSIONS = setOf(".tmp", ".log", ".bak")

        val PROTECTED_TOP_LEVEL_DIRS = setOf(
            "android",
            "dcim",
            "download",
            "downloads",
            "pictures",
            "music",
            "movies",
            "documents",
            "alarms",
            "audiobooks",
            "notifications",
            "podcasts",
            "ringtones",
            "recordings",
        )

        fun isRestrictedAndroidSystemSubtree(rootDir: File, target: File): Boolean {
            val rootPath = runCatching { rootDir.canonicalFile.toPath() }.getOrNull() ?: return true
            val targetPath = runCatching { target.canonicalFile.toPath() }.getOrNull() ?: return true
            if (!targetPath.startsWith(rootPath)) return true
            val relative = rootPath.relativize(targetPath)
            if (relative.nameCount == 0) return true
            val firstSegment = relative.getName(0).toString().lowercase(Locale.ROOT)
            if (firstSegment != "android") return false
            if (relative.nameCount == 1) return true
            val secondSegment = relative.getName(1).toString().lowercase(Locale.ROOT)
            return secondSegment == "data" || secondSegment == "obb"
        }

        fun isProtectedStandardDirectory(rootDir: File, targetDir: File): Boolean {
            val rootPath = runCatching { rootDir.canonicalFile.toPath() }.getOrNull() ?: return true
            val targetPath = runCatching { targetDir.canonicalFile.toPath() }.getOrNull() ?: return true
            if (targetPath == rootPath) return true
            if (!targetPath.startsWith(rootPath)) return true
            if (isRestrictedAndroidSystemSubtree(rootDir, targetDir)) return true

            val relative = rootPath.relativize(targetPath)
            if (relative.nameCount == 0) return true
            val firstSegment = relative.getName(0).toString().lowercase(Locale.ROOT)
            if (relative.nameCount == 1 && firstSegment in PROTECTED_TOP_LEVEL_DIRS) {
                return true
            }
            if (firstSegment == "android") {
                val secondSegment = relative.getName(1).toString().lowercase(Locale.ROOT)
                // Protect /Android/media and top-level /Android/media/<pkg> roots themselves,
                // while allowing junk cleanup of files/subfolders inside them.
                if (secondSegment == "media" && relative.nameCount <= 3) {
                    return true
                }
            }
            return false
        }
    }
}
