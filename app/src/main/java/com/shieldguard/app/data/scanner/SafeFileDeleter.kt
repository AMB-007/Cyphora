package com.shieldguard.app.data.scanner

import android.content.Context
import android.media.MediaScannerConnection
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.JunkCategory
import com.shieldguard.app.domain.model.JunkItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import javax.inject.Inject
import javax.inject.Singleton

fun interface MediaScanNotifier {
    fun notifyDeletedPaths(paths: List<String>)
}

@Singleton
class AndroidMediaScanNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) : MediaScanNotifier {
    override fun notifyDeletedPaths(paths: List<String>) {
        if (paths.isEmpty()) return
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                paths.toTypedArray(),
                null,
                null,
            )
        }
    }
}

/**
 * Safely deletes junk items validated against the most recent scan result.
 *
 * Security & safety invariants:
 * 1. Only paths present in [allowedScannedPaths] from the latest scan are eligible.
 * 2. Symbolic links are never followed or deleted.
 * 3. Every path is canonicalized and verified to sit strictly inside [storageRoot].
 * 4. Protected standard directories are never deleted.
 * 5. Regular files are deleted before directories, and empty directories are deleted bottom-up.
 */
@Singleton
class SafeFileDeleter @Inject constructor(
    private val mediaScanNotifier: MediaScanNotifier,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun delete(
        storageRoot: File,
        itemsToDelete: List<JunkItem>,
        allowedScannedPaths: Set<String>,
    ): DeleteReport = withContext(ioDispatcher) {
        val canonicalRoot = runCatching { storageRoot.canonicalFile }.getOrNull()
            ?: return@withContext DeleteReport(
                freedBytes = 0L,
                deletedCount = 0,
                failedItems = itemsToDelete.map { it.path },
            )
        val rootPath = canonicalRoot.toPath()

        var freedBytes = 0L
        var deletedCount = 0
        val failedItems = mutableListOf<String>()
        val deletedMediaPaths = mutableListOf<String>()

        val filesFirst = itemsToDelete
            .filter { it.category != JunkCategory.EMPTY_FOLDERS }
        val dirsBottomUp = itemsToDelete
            .filter { it.category == JunkCategory.EMPTY_FOLDERS }
            .sortedByDescending { item ->
                runCatching { File(item.path).canonicalPath.length }.getOrDefault(item.path.length)
            }

        fun validateTarget(item: JunkItem): File? {
            if (item.path !in allowedScannedPaths) return null
            val target = File(item.path)
            if (!target.exists()) return null
            val isSymlink = runCatching { Files.isSymbolicLink(target.toPath()) }.getOrDefault(true)
            if (isSymlink) return null

            val canonicalTarget = runCatching { target.canonicalFile }.getOrNull() ?: return null
            val canonicalPath = canonicalTarget.toPath()
            if (canonicalPath == rootPath || !canonicalPath.startsWith(rootPath)) return null
            if (JunkCategorizer.isProtectedStandardDirectory(canonicalRoot, canonicalTarget)) {
                return null
            }
            return canonicalTarget
        }

        for (item in filesFirst) {
            val validated = validateTarget(item)
            if (validated == null || validated.isDirectory) {
                failedItems += item.path
                continue
            }
            val sizeBeforeDelete = runCatching { validated.length() }.getOrDefault(item.sizeBytes)
            val deleted = runCatching { validated.delete() }.getOrDefault(false)
            if (deleted) {
                deletedCount++
                freedBytes += sizeBeforeDelete
                deletedMediaPaths += validated.absolutePath
            } else {
                failedItems += item.path
            }
        }

        for (item in dirsBottomUp) {
            val validated = validateTarget(item)
            if (validated == null || !validated.isDirectory) {
                failedItems += item.path
                continue
            }
            val children = runCatching { validated.listFiles() }.getOrNull()
            if (children == null || children.isNotEmpty()) {
                failedItems += item.path
                continue
            }
            val deleted = runCatching { validated.delete() }.getOrDefault(false)
            if (deleted) {
                deletedCount++
            } else {
                failedItems += item.path
            }
        }

        if (deletedMediaPaths.isNotEmpty()) {
            mediaScanNotifier.notifyDeletedPaths(deletedMediaPaths)
        }

        DeleteReport(
            freedBytes = freedBytes,
            deletedCount = deletedCount,
            failedItems = failedItems,
        )
    }
}
