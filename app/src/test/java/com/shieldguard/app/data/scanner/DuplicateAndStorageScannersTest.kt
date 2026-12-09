package com.shieldguard.app.data.scanner

import com.shieldguard.app.domain.model.LargeFileKind
import com.shieldguard.app.domain.model.MessengerCategory
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DuplicateAndStorageScannersTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `duplicate scanner matches byte-identical files and keeps oldest copy`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val hashCalculator = HashCalculator(dispatcher)
        val permChecker = StoragePermissionChecker(org.robolectric.RuntimeEnvironment.getApplication())
        val scanner = DuplicateFileScanner(hashCalculator, permChecker, dispatcher)

        val dir = tempFolder.newFolder("dups")
        val contentA = ByteArray(24_000) { (it % 199).toByte() }
        // Different middle byte -> same size and same 8KB head/tail, must NOT be grouped
        val contentMiddleDiff = contentA.copyOf().apply { this[12_000] = (this[12_000] + 1).toByte() }

        val oldest = File(dir, "photo_original.jpg").apply {
            writeBytes(contentA)
            setLastModified(1_000_000L)
        }
        val copy = File(dir, "photo_copy.jpg").apply {
            writeBytes(contentA)
            setLastModified(2_000_000L)
        }
        val falsePositiveTailMatch = File(dir, "diff_middle.jpg").apply {
            writeBytes(contentMiddleDiff)
            setLastModified(3_000_000L)
        }

        val groups = scanner.findDuplicatesInList(listOf(copy, oldest, falsePositiveTailMatch))
        assertEquals(1, groups.size)
        val group = groups.single()
        assertEquals(2, group.entries.size)
        assertTrue(group.entries.first().isRecommendedKeep)
        assertEquals(oldest.absolutePath, group.entries.first().path)
        assertFalse(group.entries.last().isRecommendedKeep)
        assertEquals(copy.absolutePath, group.entries.last().path)
    }

    @Test
    fun `messenger media scanner separates Statuses Sent copies Voice Notes and Telegram docs`() = runTest {
        val root = tempFolder.newFolder("storage_root")
        val waStatus = File(root, "WhatsApp/Media/.Statuses").apply { mkdirs() }
        val waSent = File(root, "WhatsApp/Media/WhatsApp Images/Sent").apply { mkdirs() }
        val waVoice = File(root, "WhatsApp/Media/WhatsApp Voice Notes").apply { mkdirs() }
        val tgDocs = File(root, "Telegram/Telegram Documents").apply { mkdirs() }

        File(waStatus, "status1.mp4").writeBytes(ByteArray(1200))
        File(waSent, "IMG-sent.jpg").writeBytes(ByteArray(800))
        File(waVoice, "PTT-voice.opus").writeBytes(ByteArray(500))
        File(tgDocs, "report.pdf").writeBytes(ByteArray(2000))

        val checker = StoragePermissionChecker(org.robolectric.RuntimeEnvironment.getApplication())
        val messengerScanner = MessengerMediaScanner(checker, StandardTestDispatcher(testScheduler))
        val items = messengerScanner.scanStorageRoot(root)

        assertEquals(4, items.size)
        assertTrue(items.any { it.category == MessengerCategory.WHATSAPP_STATUSES && it.item.isSelected })
        assertTrue(items.any { it.category == MessengerCategory.WHATSAPP_SENT && it.item.isSelected })
        assertTrue(items.any { it.category == MessengerCategory.WHATSAPP_VOICE && !it.item.isSelected })
        assertTrue(items.any { it.category == MessengerCategory.TELEGRAM_DOCUMENTS && !it.item.isSelected })
    }

    @Test
    fun `large file scanner filters by threshold and sorts descending`() {
        val root = tempFolder.newFolder("large_root")
        val small = File(root, "small.txt").apply { writeBytes(ByteArray(100)) }
        val video = File(root, "movie.mp4").apply { writeBytes(ByteArray(4000)) }
        val archive = File(root, "backup.zip").apply { writeBytes(ByteArray(2000)) }

        val checker = StoragePermissionChecker(org.robolectric.RuntimeEnvironment.getApplication())
        val scanner = LargeFileScanner(checker, StandardTestDispatcher())
        val items = scanner.categorizeLargeFiles(listOf(small, archive, video), root, minSizeBytes = 1000L)

        assertEquals(2, items.size)
        assertEquals(LargeFileKind.VIDEO, items[0].kind)
        assertEquals(LargeFileKind.ARCHIVE_APK, items[1].kind)
    }
}
