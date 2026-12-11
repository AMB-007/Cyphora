package com.shieldguard.app.worker

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CacheCleanerCoordinatorTest {

    @Test
    fun `matches Clear Cache labels while strictly rejecting destructive data or storage labels`() {
        assertTrue(CacheCleanerCoordinator.isClearCacheButtonLabel("Clear cache"))
        assertTrue(CacheCleanerCoordinator.isClearCacheButtonLabel("CLEAR CACHE"))
        assertTrue(CacheCleanerCoordinator.isClearCacheButtonLabel("Empty cache"))
        assertTrue(CacheCleanerCoordinator.isClearCacheButtonLabel("Delete cache"))

        assertFalse(CacheCleanerCoordinator.isClearCacheButtonLabel("Clear data"))
        assertFalse(CacheCleanerCoordinator.isClearCacheButtonLabel("Clear storage"))
        assertFalse(CacheCleanerCoordinator.isClearCacheButtonLabel("Clear all data"))
        assertFalse(CacheCleanerCoordinator.isClearCacheButtonLabel("Uninstall"))
        assertFalse(CacheCleanerCoordinator.isClearCacheButtonLabel("Force stop"))
        assertFalse(CacheCleanerCoordinator.isClearCacheButtonLabel(""))
    }

    @Test
    fun `matches Storage entry labels across AOSP, ColorOS, OneUI, and MIUI`() {
        assertTrue(CacheCleanerCoordinator.isStorageEntryLabel("Storage & cache"))
        assertTrue(CacheCleanerCoordinator.isStorageEntryLabel("Storage usage"))
        assertTrue(CacheCleanerCoordinator.isStorageEntryLabel("Storage"))
        assertTrue(CacheCleanerCoordinator.isStorageEntryLabel("Storage and cache"))

        assertFalse(CacheCleanerCoordinator.isStorageEntryLabel("Clear storage"))
        assertFalse(CacheCleanerCoordinator.isStorageEntryLabel("USB storage"))
        assertFalse(CacheCleanerCoordinator.isStorageEntryLabel("Storage permission"))
    }

    @Test
    fun `matches safe cache confirmation buttons and rejects dangerous labels`() {
        assertTrue(CacheCleanerCoordinator.isSafeCacheConfirmButton("OK"))
        assertTrue(CacheCleanerCoordinator.isSafeCacheConfirmButton("Clear"))
        assertTrue(CacheCleanerCoordinator.isSafeCacheConfirmButton("Clear cache"))

        assertFalse(CacheCleanerCoordinator.isSafeCacheConfirmButton("Clear all data"))
        assertFalse(CacheCleanerCoordinator.isSafeCacheConfirmButton("Delete data"))
        assertFalse(CacheCleanerCoordinator.isSafeCacheConfirmButton("Uninstall"))
    }

    @Test
    fun `matches MIUI two-step Clear data trigger only on exact label`() {
        assertTrue(CacheCleanerCoordinator.isMiuiTwoStepClearTrigger("Clear data"))
        assertTrue(CacheCleanerCoordinator.isMiuiTwoStepClearTrigger("  CLEAR DATA "))

        assertFalse(CacheCleanerCoordinator.isMiuiTwoStepClearTrigger("Clear all data"))
        assertFalse(CacheCleanerCoordinator.isMiuiTwoStepClearTrigger("Delete all data"))
        assertFalse(CacheCleanerCoordinator.isMiuiTwoStepClearTrigger("Clear cache"))
    }
}
