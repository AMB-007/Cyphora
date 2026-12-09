package com.shieldguard.app.data.scanner

import android.os.Environment
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.JunkCategory
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.LargeFileItem
import com.shieldguard.app.domain.model.LargeFileKind
import com.shieldguard.app.domain.model.LargeFileScanState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@Singleton
class LargeFileScanner @Inject constructor(
    private val storagePermissionChecker: StoragePermissionChecker,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    fun scan(minSizeBytes: Long = DEFAULT_MIN_LARGE_FILE_BYTES): Flow<LargeFileScanState> = flow {
        if (!storagePermissionChecker.hasStorageAccess()) {
            emit(LargeFileScanState.Error("All-files storage access is required to explore large files."))
            return@flow
        }

        val root = Environment.getExternalStorageDirectory()
        var lastEmit = 0L
        var checked = 0

        val files = StorageTreeScanner.walkRegularFiles(
            root = root,
            storageRoot = root,
            minFileSizeBytes = minSizeBytes,
            onDirectory = { dir ->
                checked++
                val now = System.currentTimeMillis()
                if (now - lastEmit >= 150L) {
                    lastEmit = now
                    // flow builder cannot call suspend emit inside sync callback; progress updated per root pass
                }
            },
        )
        coroutineContext.ensureActive()
        emit(LargeFileScanState.Scanning(files.size, root.absolutePath))

        val largeItems = categorizeLargeFiles(files, root, minSizeBytes)
        val total = largeItems.sumOf { it.item.sizeBytes }
        emit(LargeFileScanState.Result(items = largeItems, totalBytes = total))
    }.flowOn(ioDispatcher)

    fun categorizeLargeFiles(
        files: List<File>,
        storageRoot: File,
        minSizeBytes: Long = DEFAULT_MIN_LARGE_FILE_BYTES,
    ): List<LargeFileItem> {
        val rootPrefix = storageRoot.absolutePath.trimEnd('/') + "/"
        return files
            .asSequence()
            .filter { it.isFile && it.length() >= minSizeBytes }
            .distinctBy { runCatching { it.canonicalPath }.getOrElse { _ -> it.absolutePath } }
            .map { file ->
                val size = file.length()
                val parentPath = file.parentFile?.absolutePath.orEmpty()
                val relFolder = parentPath.removePrefix(rootPrefix).ifBlank { "/" }
                LargeFileItem(
                    item = JunkItem(
                        path = file.absolutePath,
                        name = file.name,
                        category = JunkCategory.LARGE_FILES,
                        sizeBytes = size,
                        lastModifiedMs = file.lastModified(),
                        isSelected = false,
                    ),
                    kind = classifyKind(file.name),
                    folderDisplay = relFolder,
                )
            }
            .sortedByDescending { it.item.sizeBytes }
            .toList()
    }

    private fun classifyKind(fileName: String): LargeFileKind {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "mp4", "mkv", "mov", "avi", "webm", "3gp" -> LargeFileKind.VIDEO
            "apk", "apks", "xapk", "zip", "rar", "7z", "tar", "gz", "iso" -> LargeFileKind.ARCHIVE_APK
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "txt" -> LargeFileKind.DOCUMENT
            "mp3", "flac", "wav", "m4a", "aac", "ogg" -> LargeFileKind.AUDIO
            "jpg", "jpeg", "png", "webp", "heic", "raw", "dng" -> LargeFileKind.IMAGE
            else -> LargeFileKind.OTHER
        }
    }

    companion object {
        const val DEFAULT_MIN_LARGE_FILE_BYTES = 25L * 1024L * 1024L
    }
}
