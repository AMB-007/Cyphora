package com.shieldguard.app.data.scanner

import com.shieldguard.app.domain.model.JunkCategory
import com.shieldguard.app.domain.model.JunkItem
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SafeFileDeleterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `deletes only allowed scanned files and nested empty folders bottom-up`() = runTest {
        val root = tempFolder.newFolder("storage_root")
        val nestedParent = File(root, "Unused").apply { mkdirs() }
        val nestedChild = File(nestedParent, "Sub").apply { mkdirs() }
        val tempFile = File(nestedChild, "stale.tmp").apply { writeText("12345") }
        val unscannedFile = File(root, "keep_me.tmp").apply { writeText("secret") }
        val protectedDir = File(root, "DCIM").apply { mkdirs() }

        val deleter = SafeFileDeleter(
            mediaScanNotifier = MediaScanNotifier { },
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

        val items = listOf(
            JunkItem(tempFile.absolutePath, tempFile.name, JunkCategory.TEMP_LOG_BACKUP, 5L, 0L),
            JunkItem(nestedParent.absolutePath, nestedParent.name, JunkCategory.EMPTY_FOLDERS, 0L, 0L),
            JunkItem(nestedChild.absolutePath, nestedChild.name, JunkCategory.EMPTY_FOLDERS, 0L, 0L),
            JunkItem(unscannedFile.absolutePath, unscannedFile.name, JunkCategory.TEMP_LOG_BACKUP, 6L, 0L),
            JunkItem(protectedDir.absolutePath, protectedDir.name, JunkCategory.EMPTY_FOLDERS, 0L, 0L),
        )

        val allowedPaths = setOf(
            tempFile.absolutePath,
            nestedParent.absolutePath,
            nestedChild.absolutePath,
            protectedDir.absolutePath, // Even if somehow present, protected dir guard must reject
        )

        val report = deleter.delete(
            storageRoot = root,
            itemsToDelete = items,
            allowedScannedPaths = allowedPaths,
        )

        assertFalse(tempFile.exists())
        assertFalse(nestedChild.exists())
        assertFalse(nestedParent.exists())
        assertTrue(unscannedFile.exists())
        assertTrue(protectedDir.exists())
        assertEquals(5L, report.freedBytes)
        assertEquals(3, report.deletedCount)
        assertEquals(2, report.failedItems.size)
        assertTrue(unscannedFile.absolutePath in report.failedItems)
        assertTrue(protectedDir.absolutePath in report.failedItems)
    }

    @Test
    fun `rejects paths outside storage root`() = runTest {
        val root = tempFolder.newFolder("root")
        val outsideFile = tempFolder.newFile("outside.tmp").apply { writeText("99") }
        val traversalPath = File(root, "../outside.tmp").absolutePath

        val deleter = SafeFileDeleter(
            mediaScanNotifier = MediaScanNotifier { },
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

        val report = deleter.delete(
            storageRoot = root,
            itemsToDelete = listOf(
                JunkItem(traversalPath, "outside.tmp", JunkCategory.TEMP_LOG_BACKUP, 2L, 0L),
            ),
            allowedScannedPaths = setOf(traversalPath),
        )

        assertTrue(outsideFile.exists())
        assertEquals(0, report.deletedCount)
        assertEquals(listOf(traversalPath), report.failedItems)
    }
}
