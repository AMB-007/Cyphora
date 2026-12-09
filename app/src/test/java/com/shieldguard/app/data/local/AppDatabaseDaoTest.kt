package com.shieldguard.app.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppDatabaseDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var whitelistDao: WhitelistDao
    private lateinit var scanHistoryDao: ScanHistoryDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        whitelistDao = db.whitelistDao()
        scanHistoryDao = db.scanHistoryDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun whitelistDao_insertsQueriesAndDeletes() = runTest {
        whitelistDao.insert(WhitelistEntity("com.trusted.one", "Trusted One", 100L))
        whitelistDao.insert(WhitelistEntity("com.trusted.two", "Trusted Two", 200L))

        val list = whitelistDao.observeAll().first()
        assertEquals(2, list.size)
        assertEquals("com.trusted.two", list.first().packageName)

        whitelistDao.deleteByPackageName("com.trusted.one")
        val remaining = whitelistDao.getAllPackageNames()
        assertEquals(listOf("com.trusted.two"), remaining)
    }

    @Test
    fun scanHistoryDao_ordersDescendingDeletesAndClears() = runTest {
        val firstId = scanHistoryDao.insert(
            ScanHistoryEntity(
                timestamp = 1_000L,
                type = "SMART_SCAN",
                durationMs = 500L,
                appsScanned = 20,
                threatsFound = 1,
                junkBytesFound = 1024L,
                junkBytesCleaned = 0L,
                score = 95,
            ),
        )
        scanHistoryDao.insert(
            ScanHistoryEntity(
                timestamp = 2_000L,
                type = "APP_SCAN",
                durationMs = 300L,
                appsScanned = 20,
                threatsFound = 0,
                junkBytesFound = 0L,
                junkBytesCleaned = 0L,
                score = 100,
            ),
        )

        val rows = scanHistoryDao.observeAll().first()
        assertEquals(2, rows.size)
        assertEquals(2_000L, rows.first().timestamp)

        scanHistoryDao.deleteById(firstId)
        assertEquals(1, scanHistoryDao.observeAll().first().size)

        scanHistoryDao.clearAll()
        assertTrue(scanHistoryDao.observeAll().first().isEmpty())
    }
}
