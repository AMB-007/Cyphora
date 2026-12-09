package com.shieldguard.app.data.scanner

import android.os.Environment
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.JunkCategory
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.MessengerCategory
import com.shieldguard.app.domain.model.MessengerMediaItem
import com.shieldguard.app.domain.model.MessengerMediaScanState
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
 * Inspects standard shared-storage WhatsApp, WhatsApp Business, and Telegram media directories
 * (including `.Statuses`, Sent media copies, Voice Notes, Images/Videos, and Documents).
 */
@Singleton
class MessengerMediaScanner @Inject constructor(
    private val storagePermissionChecker: StoragePermissionChecker,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    fun scan(): Flow<MessengerMediaScanState> = flow {
        if (!storagePermissionChecker.hasStorageAccess()) {
            emit(MessengerMediaScanState.Error("All-files storage access is required to scan messenger media."))
            return@flow
        }

        val root = Environment.getExternalStorageDirectory()
        val collected = scanStorageRoot(root) { path, count ->
            emit(MessengerMediaScanState.Scanning(currentPath = path, itemsFound = count))
        }
        val totalBytes = collected.sumOf { it.item.sizeBytes }
        emit(MessengerMediaScanState.Result(items = collected, totalBytes = totalBytes))
    }.flowOn(ioDispatcher)

    suspend fun scanStorageRoot(
        storageRoot: File,
        onDirectoryUpdate: suspend (String, Int) -> Unit = { _, _ -> },
    ): List<MessengerMediaItem> {
        val candidateDirs = buildCandidateDirectoryList(storageRoot)
        val items = ArrayList<MessengerMediaItem>()
        val seenPaths = HashSet<String>()
        var lastEmitMs = 0L

        for ((dir, defaultCategory) in candidateDirs) {
            coroutineContext.ensureActive()
            if (!dir.exists() || !dir.isDirectory || StorageTreeScanner.isSymlink(dir)) continue

            val stack = ArrayDeque<File>()
            stack.addLast(dir)
            while (stack.isNotEmpty()) {
                coroutineContext.ensureActive()
                val current = stack.removeLast()
                if (StorageTreeScanner.isSymlink(current)) continue
                if (JunkCategorizer.isRestrictedAndroidSystemSubtree(storageRoot, current)) continue

                val now = System.currentTimeMillis()
                if (now - lastEmitMs >= 150L) {
                    lastEmitMs = now
                    onDirectoryUpdate(current.absolutePath, items.size)
                }

                val children = runCatching { current.listFiles() }.getOrNull() ?: continue
                for (child in children) {
                    coroutineContext.ensureActive()
                    if (StorageTreeScanner.isSymlink(child)) continue
                    if (child.isDirectory) {
                        stack.addLast(child)
                    } else if (child.isFile) {
                        if (child.name == ".nomedia") continue
                        val key = runCatching { child.canonicalPath }.getOrElse { child.absolutePath }
                        if (!seenPaths.add(key)) continue
                        val resolvedCategory = resolveSubfolderCategory(child, defaultCategory)
                        val defaultSelected = resolvedCategory == MessengerCategory.WHATSAPP_STATUSES ||
                            resolvedCategory == MessengerCategory.WHATSAPP_SENT
                        items += MessengerMediaItem(
                            item = JunkItem(
                                path = child.absolutePath,
                                name = child.name,
                                category = JunkCategory.MESSENGER_MEDIA,
                                sizeBytes = child.length(),
                                lastModifiedMs = child.lastModified(),
                                isSelected = defaultSelected,
                            ),
                            category = resolvedCategory,
                        )
                    }
                }
            }
        }

        return items.sortedByDescending { it.item.sizeBytes }
    }

    private fun resolveSubfolderCategory(
        file: File,
        fallback: MessengerCategory,
    ): MessengerCategory {
        val fullPath = file.absolutePath.replace('\\', '/')
        return when {
            fullPath.contains("/Sent/", ignoreCase = true) -> MessengerCategory.WHATSAPP_SENT
            fullPath.contains("/.Statuses", ignoreCase = true) -> MessengerCategory.WHATSAPP_STATUSES
            fullPath.contains("Voice Notes", ignoreCase = true) -> MessengerCategory.WHATSAPP_VOICE
            else -> fallback
        }
    }

    private fun buildCandidateDirectoryList(storageRoot: File): List<Pair<File, MessengerCategory>> {
        val whatsappRoots = listOf(
            File(storageRoot, "WhatsApp/Media"),
            File(storageRoot, "Android/media/com.whatsapp/WhatsApp/Media"),
            File(storageRoot, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media"),
            File(storageRoot, "WhatsApp Business/Media"),
        )
        val telegramMediaRoots = listOf(
            File(storageRoot, "Telegram/Telegram Images"),
            File(storageRoot, "Telegram/Telegram Video"),
            File(storageRoot, "Telegram/Telegram Audio"),
            File(storageRoot, "Android/media/org.telegram.messenger/Telegram/Telegram Images"),
            File(storageRoot, "Android/media/org.telegram.messenger/Telegram/Telegram Video"),
            File(storageRoot, "Android/media/org.telegram.messenger/Telegram/Telegram Audio"),
            File(storageRoot, "Pictures/Telegram"),
            File(storageRoot, "Movies/Telegram"),
        )
        val telegramDocRoots = listOf(
            File(storageRoot, "Telegram/Telegram Documents"),
            File(storageRoot, "Android/media/org.telegram.messenger/Telegram/Telegram Documents"),
            File(storageRoot, "Download/Telegram"),
            File(storageRoot, "Documents/Telegram"),
        )

        return buildList {
            for (waMedia in whatsappRoots) {
                add(File(waMedia, ".Statuses") to MessengerCategory.WHATSAPP_STATUSES)
                add(File(waMedia, "WhatsApp Voice Notes") to MessengerCategory.WHATSAPP_VOICE)
                add(File(waMedia, "WhatsApp Business Voice Notes") to MessengerCategory.WHATSAPP_VOICE)
                add(waMedia to MessengerCategory.WHATSAPP_MEDIA)
            }
            for (tgMedia in telegramMediaRoots) {
                add(tgMedia to MessengerCategory.TELEGRAM_MEDIA)
            }
            for (tgDoc in telegramDocRoots) {
                add(tgDoc to MessengerCategory.TELEGRAM_DOCUMENTS)
            }
        }
    }
}
