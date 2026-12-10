package com.shieldguard.app.ui.screens.cache

import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.DuplicateScanState
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.JunkScanState
import com.shieldguard.app.domain.model.LargeFileScanState
import com.shieldguard.app.domain.model.MessengerMediaScanState
import com.shieldguard.app.domain.model.StorageBreakdown
import com.shieldguard.app.domain.repository.JunkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppCacheViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `refresh loads app cache list and tracks usage and storage permissions`() = runTest {
        val fakeRepo = FakeJunkRepository(
            usageAccess = true,
            storageAccess = true,
            caches = listOf(
                AppCacheInfo("com.alpha", "Alpha", cacheBytes = 500L, appBytes = 1_000L, dataBytes = 200L),
                AppCacheInfo("com.beta", "Beta", cacheBytes = 300L, appBytes = 900L, dataBytes = 100L),
            ),
        )

        val vm = AppCacheViewModel(fakeRepo)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.hasUsageAccess)
        assertTrue(state.hasStorageAccess)
        assertEquals(2, state.appCaches.size)
        assertEquals(800L, state.totalCacheBytes)
    }

    @Test
    fun `onSystemCachePromptCompleted computes freed bytes when cache shrinks`() = runTest {
        val fakeRepo = FakeJunkRepository(
            usageAccess = true,
            storageAccess = true,
            caches = listOf(
                AppCacheInfo("com.alpha", "Alpha", cacheBytes = 600_000L, appBytes = 1_000L, dataBytes = 200L),
            ),
        )

        val vm = AppCacheViewModel(fakeRepo)
        advanceUntilIdle()

        fakeRepo.caches = listOf(
            AppCacheInfo("com.alpha", "Alpha", cacheBytes = 100_000L, appBytes = 1_000L, dataBytes = 200L),
        )
        vm.onSystemCachePromptCompleted(beforeTotalBytes = 600_000L, wasCanceled = false)
        advanceUntilIdle()

        val outcome = vm.uiState.value.systemPromptOutcome!!
        assertFalse(outcome.wasCanceled)
        assertEquals(500_000L, outcome.freedBytes)
        assertEquals(100_000L, vm.uiState.value.totalCacheBytes)
    }

    @Test
    fun `canceled system prompt with zero freed sets wasCanceled and dismiss clears banner`() = runTest {
        val fakeRepo = FakeJunkRepository(
            usageAccess = true,
            storageAccess = true,
            caches = listOf(
                AppCacheInfo("com.alpha", "Alpha", cacheBytes = 400_000L, appBytes = 1_000L, dataBytes = 200L),
            ),
        )

        val vm = AppCacheViewModel(fakeRepo)
        advanceUntilIdle()

        vm.onSystemCachePromptCompleted(beforeTotalBytes = 400_000L, wasCanceled = true)
        advanceUntilIdle()

        val outcome = vm.uiState.value.systemPromptOutcome!!
        assertTrue(outcome.wasCanceled)
        assertEquals(0L, outcome.freedBytes)

        vm.dismissSystemPromptBanner()
        assertNull(vm.uiState.value.systemPromptOutcome)
    }

    private class FakeJunkRepository(
        var usageAccess: Boolean,
        var storageAccess: Boolean,
        var caches: List<AppCacheInfo>,
    ) : JunkRepository {
        override fun scanJunk(): Flow<JunkScanState> = emptyFlow()
        override fun scanDuplicates(minSizeBytes: Long): Flow<DuplicateScanState> = emptyFlow()
        override fun scanLargeFiles(minSizeBytes: Long): Flow<LargeFileScanState> = emptyFlow()
        override fun scanMessengerMedia(): Flow<MessengerMediaScanState> = emptyFlow()
        override suspend fun deleteSelectedJunk(items: List<JunkItem>): DeleteReport =
            DeleteReport(0L, 0, emptyList())

        override fun getLatestScannedItems(): List<JunkItem> = emptyList()
        override fun hasStorageAccess(): Boolean = storageAccess
        override fun hasUsageAccess(): Boolean = usageAccess
        override suspend fun queryAppCaches(): List<AppCacheInfo> = caches
        override suspend fun getStorageBreakdown(
            knownAppCaches: List<AppCacheInfo>?,
            knownReclaimableJunkBytes: Long,
        ): StorageBreakdown = StorageBreakdown(0L, 0L, 0L, 0L, 0L, 0L, 0L, false)
    }
}
