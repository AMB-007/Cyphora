package com.shieldguard.app.data.scanner

import android.os.Environment
import android.os.SystemClock
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.JunkScanState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.nio.file.Files
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@Singleton
class JunkScanner @Inject constructor(
    private val junkCategorizer: JunkCategorizer,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /**
     * Iteratively walks external storage ([Environment.getExternalStorageDirectory]) on [ioDispatcher],
     * skipping symlinks, `/Android/data`, `/Android/obb`, and unreadable directories.
     */
    fun scanExternalStorage(
        rootOverride: File? = null,
        nowElapsedMsProvider: () -> Long = { SystemClock.elapsedRealtime() },
    ): Flow<JunkScanState> = flow {
        val startWallMs = System.currentTimeMillis()
        val rootDir = rootOverride ?: Environment.getExternalStorageDirectory()

        if (!rootDir.exists() || !rootDir.isDirectory || !rootDir.canRead()) {
            emit(JunkScanState.Error("External storage directory is unavailable or unreadable."))
            return@flow
        }

        try {
            val foundItems = mutableListOf<JunkItem>()
            val directoryRecords = mutableListOf<DirectoryWalkRecord>()
            var bytesFound = 0L
            var dirsVisited = 0
            var lastEmissionTime = 0L

            data class StackEntry(
                val dir: File,
                val insideThumbnails: Boolean,
            )

            val stack = ArrayDeque<StackEntry>()
            stack.addLast(StackEntry(rootDir, insideThumbnails = false))

            emit(
                JunkScanState.Scanning(
                    progress = 0.02f,
                    currentPath = rootDir.absolutePath,
                    bytesFound = 0L,
                    itemsFound = 0,
                ),
            )
            lastEmissionTime = nowElapsedMsProvider()

            while (stack.isNotEmpty()) {
                coroutineContext.ensureActive()
                val current = stack.removeLast()
                val dir = current.dir

                if (isSymbolicLinkSafe(dir)) continue

                val children = runCatching { dir.listFiles() }.getOrNull()
                if (children == null) {
                    directoryRecords += DirectoryWalkRecord(
                        directory = dir,
                        childDirectories = emptyList(),
                        hasFiles = false,
                        hasNomedia = false,
                        hasSkippedOrUnreadableChildren = true,
                    )
                    continue
                }

                dirsVisited++
                val isThumbDir = current.insideThumbnails ||
                    dir.name.equals(THUMBNAILS_DIR_NAME, ignoreCase = true)

                val childDirs = mutableListOf<File>()
                var hasFiles = false
                var hasNomedia = false
                var hasSkippedOrUnreadable = false

                for (child in children) {
                    coroutineContext.ensureActive()

                    if (isSymbolicLinkSafe(child)) {
                        hasSkippedOrUnreadable = true
                        continue
                    }

                    if (child.isDirectory) {
                        if (shouldSkipDirectory(rootDir, child) || !child.canRead()) {
                            hasSkippedOrUnreadable = true
                            continue
                        }
                        childDirs += child
                        stack.addLast(StackEntry(child, insideThumbnails = isThumbDir))
                    } else if (child.isFile) {
                        hasFiles = true
                        if (child.name.equals(NOMEDIA_FILE, ignoreCase = true)) {
                            hasNomedia = true
                            continue
                        }
                        val item = junkCategorizer.categorizeFile(
                            file = child,
                            isInsideThumbnailsDir = isThumbDir,
                        )
                        if (item != null) {
                            foundItems += item
                            bytesFound += item.sizeBytes
                        }
                    } else {
                        hasSkippedOrUnreadable = true
                    }
                }

                directoryRecords += DirectoryWalkRecord(
                    directory = dir,
                    childDirectories = childDirs,
                    hasFiles = hasFiles,
                    hasNomedia = hasNomedia,
                    hasSkippedOrUnreadableChildren = hasSkippedOrUnreadable,
                )

                val nowElapsed = nowElapsedMsProvider()
                if (nowElapsed - lastEmissionTime >= THROTTLE_INTERVAL_MS) {
                    lastEmissionTime = nowElapsed
                    val estimatedProgress = (dirsVisited.toFloat() / (dirsVisited + stack.size + 10).toFloat())
                        .coerceIn(0.05f, 0.92f)
                    emit(
                        JunkScanState.Scanning(
                            progress = estimatedProgress,
                            currentPath = dir.absolutePath,
                            bytesFound = bytesFound,
                            itemsFound = foundItems.size,
                        ),
                    )
                }
            }

            coroutineContext.ensureActive()
            val emptyFolders = junkCategorizer.computeEmptyFoldersBottomUp(
                rootDir = rootDir,
                records = directoryRecords,
            )
            val allItems = (foundItems + emptyFolders)
                .distinctBy { it.path }
                .sortedWith(
                    compareByDescending<JunkItem> { it.sizeBytes }
                        .thenBy { it.category.ordinal }
                        .thenBy { it.name.lowercase(Locale.ROOT) },
                )
            val durationMs = (System.currentTimeMillis() - startWallMs).coerceAtLeast(1L)

            emit(
                JunkScanState.Result(
                    items = allItems,
                    totalBytes = bytesFound,
                    scanDurationMs = durationMs,
                ),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            emit(JunkScanState.Error(t.message ?: "Failed to scan external storage."))
        }
    }.flowOn(ioDispatcher)

    private fun isSymbolicLinkSafe(file: File): Boolean =
        runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(true)

    private fun shouldSkipDirectory(rootDir: File, dir: File): Boolean {
        val rootPath = runCatching { rootDir.canonicalFile.toPath() }.getOrNull() ?: return true
        val dirPath = runCatching { dir.canonicalFile.toPath() }.getOrNull() ?: return true
        if (!dirPath.startsWith(rootPath)) return true
        val rel = rootPath.relativize(dirPath)
        if (rel.nameCount >= 2 && rel.getName(0).toString().equals("android", ignoreCase = true)) {
            val second = rel.getName(1).toString().lowercase(Locale.ROOT)
            if (second == "data" || second == "obb") {
                return true
            }
        }
        return false
    }

    companion object {
        const val THROTTLE_INTERVAL_MS = 150L
        private const val THUMBNAILS_DIR_NAME = ".thumbnails"
        private const val NOMEDIA_FILE = ".nomedia"
    }
}
