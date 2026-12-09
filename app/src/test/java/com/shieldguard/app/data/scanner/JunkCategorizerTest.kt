package com.shieldguard.app.data.scanner

import com.shieldguard.app.domain.model.ApkInstallStatus
import com.shieldguard.app.domain.model.JunkCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JunkCategorizerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val fakeInspector = ApkArchiveInspector { file ->
        when {
            file.name.contains("old") -> ApkArchiveMetadata("com.old.app", "1.0", ApkInstallStatus.INSTALLED_SAME_OR_OLDER)
            file.name.contains("new") -> ApkArchiveMetadata("com.new.app", "2.0", ApkInstallStatus.INSTALLED_NEWER_VERSION)
            else -> ApkArchiveMetadata("com.uninstalled.app", "1.0", ApkInstallStatus.NOT_INSTALLED)
        }
    }

    private val categorizer = JunkCategorizer(fakeInspector)

    @Test
    fun `categorizes APKs, temp files, and thumbnail files accurately`() {
        val oldApk = tempFolder.newFile("app_old.apk").apply { writeText("1234") }
        val newApk = tempFolder.newFile("app_new.apk").apply { writeText("12345") }
        val logFile = tempFolder.newFile("crash.LOG").apply { writeText("err") }
        val bakFile = tempFolder.newFile("notes.bak").apply { writeText("bak") }
        val normalPhoto = tempFolder.newFile("vacation.jpg").apply { writeText("img") }
        val thumbFile = tempFolder.newFile("thumb_1.jpg").apply { writeText("thumb") }

        val oldItem = categorizer.categorizeFile(oldApk, isInsideThumbnailsDir = false)
        val newItem = categorizer.categorizeFile(newApk, isInsideThumbnailsDir = false)
        val logItem = categorizer.categorizeFile(logFile, isInsideThumbnailsDir = false)
        val bakItem = categorizer.categorizeFile(bakFile, isInsideThumbnailsDir = false)
        val photoItem = categorizer.categorizeFile(normalPhoto, isInsideThumbnailsDir = false)
        val thumbItem = categorizer.categorizeFile(thumbFile, isInsideThumbnailsDir = true)

        assertNotNull(oldItem)
        assertEquals(JunkCategory.OBSOLETE_APKS, oldItem!!.category)
        assertEquals(ApkInstallStatus.INSTALLED_SAME_OR_OLDER, oldItem.apkStatus)
        assertTrue(oldItem.isSelected)

        assertNotNull(newItem)
        assertEquals(ApkInstallStatus.INSTALLED_NEWER_VERSION, newItem!!.apkStatus)
        assertFalse(newItem.isSelected)

        assertEquals(JunkCategory.TEMP_LOG_BACKUP, logItem?.category)
        assertEquals(JunkCategory.TEMP_LOG_BACKUP, bakItem?.category)
        assertNull(photoItem)
        assertEquals(JunkCategory.THUMBNAILS, thumbItem?.category)
    }

    @Test
    fun `computes empty folders bottom-up while protecting standard and nomedia folders`() {
        val root = tempFolder.root
        val dcim = File(root, "DCIM").apply { mkdirs() }
        val emptyCustomParent = File(root, "UnusedDir").apply { mkdirs() }
        val emptyCustomChild = File(emptyCustomParent, "NestedEmpty").apply { mkdirs() }
        val nomediaDir = File(root, "HiddenMedia").apply { mkdirs() }

        val records = listOf(
            DirectoryWalkRecord(root, listOf(dcim, emptyCustomParent, nomediaDir), false, false, false),
            DirectoryWalkRecord(dcim, emptyList(), false, false, false),
            DirectoryWalkRecord(emptyCustomParent, listOf(emptyCustomChild), false, false, false),
            DirectoryWalkRecord(emptyCustomChild, emptyList(), false, false, false),
            DirectoryWalkRecord(nomediaDir, emptyList(), true, true, false),
        )

        val emptyFolders = categorizer.computeEmptyFoldersBottomUp(root, records)
        val paths = emptyFolders.map { it.path }.toSet()

        assertTrue(emptyCustomChild.absolutePath in paths)
        assertTrue(emptyCustomParent.absolutePath in paths)
        assertFalse(dcim.absolutePath in paths)
        assertFalse(nomediaDir.absolutePath in paths)
        assertFalse(root.absolutePath in paths)
    }
}
