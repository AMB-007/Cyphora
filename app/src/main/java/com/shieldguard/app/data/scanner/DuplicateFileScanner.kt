package com.shieldguard.app.data.scanner

import android.os.Environment
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.DuplicateFileEntry
import com.shieldguard.app.domain.model.DuplicateGroup
import com.shieldguard.app.domain.model.DuplicateScanState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Finds byte-identical duplicate files across shared external storage using a 3-stage pipeline:
 * 1) Group files by exact byte length (ignoring unique sizes immediately)
 * 2) Filter via 16 KB head+tail partial hash ([HashCalculator.quickPartialSha256])
 * 3) Verify exact full-file SHA-256 ([HashCalculator.sha256])
 */
@Singleton
class DuplicateFileScanner @Inject constructor(
    private val hashCalculator: HashCalculator,
    private val storagePermissionChecker: StoragePermissionChecker,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    fun scan(minSizeBytes: Long = DEFAULT_MIN_SIZE_BYTES): Flow<DuplicateScanState> = flow {
        if (!storagePermissionChecker.hasStorageAccess()) {
            emit(DuplicateScanState.Error("All-files storage access is required to find duplicates."))
            return@flow
        }

        val root = Environment.getExternalStorageDirectory()
        val files = StorageTreeScanner.walkRegularFiles(
            root = root,
            storageRoot = root,
            minFileSizeBytes = minSizeBytes,
        )

        var lastEmit = 0L
        val groups = findDuplicatesInList(
            files = files,
            onProgress = { checked, path ->
                val now = System.currentTimeMillis()
                if (now - lastEmit >= 150L) {
                    lastEmit = now
                    emit(DuplicateScanState.Scanning(checked, path))
                }
            },
        )
        val totalReclaimable = groups.sumOf { it.reclaimableBytes }
        emit(DuplicateScanState.Result(groups = groups, totalReclaimableBytes = totalReclaimable))
    }.flowOn(ioDispatcher)

    suspend fun findDuplicatesInList(
        files: List<File>,
        onProgress: suspend (Int, String) -> Unit = { _, _ -> },
    ): List<DuplicateGroup> {
        val bySize = files
            .filter { it.isFile && it.canRead() && it.length() > 0L }
            .distinctBy { runCatching { it.canonicalPath }.getOrElse { _ -> it.absolutePath } }
            .groupBy { it.length() }
            .values
            .filter { it.size >= 2 }

        val fullHashBuckets = LinkedHashMap<Pair<Long, String>, MutableList<File>>()
        var checkedCount = 0

        for (sameSizeFiles in bySize) {
            coroutineContext.ensureActive()
            val byPartial = HashMap<String, MutableList<File>>()
            for (file in sameSizeFiles) {
                coroutineContext.ensureActive()
                checkedCount++
                onProgress(checkedCount, file.absolutePath)
                val partial = runCatching { hashCalculator.quickPartialSha256(file) }.getOrNull()
                    ?: continue
                byPartial.getOrPut(partial) { mutableListOf() }.add(file)
            }

            for (partialMatches in byPartial.values) {
                if (partialMatches.size < 2) continue
                for (file in partialMatches) {
                    coroutineContext.ensureActive()
                    val fullSha = runCatching { hashCalculator.sha256(file) }.getOrNull() ?: continue
                    fullHashBuckets
                        .getOrPut(file.length() to fullSha) { mutableListOf() }
                        .add(file)
                }
            }
        }

        return fullHashBuckets.entries
            .filter { it.value.size >= 2 }
            .map { (key, matchingFiles) ->
                val (sizeBytes, sha256) = key
                val ordered = matchingFiles.sortedWith(
                    compareBy<File> { it.lastModified() }.thenBy { it.absolutePath.length },
                )
                DuplicateGroup(
                    sha256 = sha256,
                    sizeBytes = sizeBytes,
                    entries = ordered.mapIndexed { index, file ->
                        DuplicateFileEntry(
                            path = file.absolutePath,
                            name = file.name,
                            sizeBytes = sizeBytes,
                            lastModifiedMs = file.lastModified(),
                            sha256 = sha256,
                            isRecommendedKeep = index == 0,
                        )
                    },
                )
            }
            .sortedByDescending { it.reclaimableBytes }
    }

    companion object {
        const val DEFAULT_MIN_SIZE_BYTES = 1024L
    }
}
