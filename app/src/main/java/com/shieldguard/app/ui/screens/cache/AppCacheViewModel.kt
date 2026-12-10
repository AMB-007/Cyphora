package com.shieldguard.app.ui.screens.cache

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.AdbCacheCleanResult
import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.model.LocalAdbStatus
import com.shieldguard.app.domain.model.ShizukuCacheCleanResult
import com.shieldguard.app.domain.model.ShizukuStatus
import com.shieldguard.app.domain.repository.JunkRepository
import com.shieldguard.app.worker.LocalAdbCacheCleaner
import com.shieldguard.app.worker.ShizukuCacheCleaner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SelectableAppCache(
    val info: AppCacheInfo,
    val isSelected: Boolean,
)

data class AppCacheUiState(
    val hasUsageAccess: Boolean = false,
    val supportsSystemCachePrompt: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
    val systemPromptFreedBytes: Long? = null,
    val localAdbStatus: LocalAdbStatus = LocalAdbStatus.NeedsPairing,
    val isLocalAdbCleaning: Boolean = false,
    val isAdbPairingBusy: Boolean = false,
    val adbPairingError: String? = null,
    val lastAdbResult: AdbCacheCleanResult? = null,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NotInstalled,
    val isShizukuCleaning: Boolean = false,
    val lastShizukuResult: ShizukuCacheCleanResult? = null,
    val isLoading: Boolean = false,
    val appCaches: List<SelectableAppCache> = emptyList(),
    val totalCacheBytes: Long = 0L,
    val selectedCount: Int = 0,
    val selectedCacheBytes: Long = 0L,
    val errorMessage: String? = null,
)

@HiltViewModel
class AppCacheViewModel @Inject constructor(
    private val junkRepository: JunkRepository,
    private val shizukuCacheCleaner: ShizukuCacheCleaner,
    private val localAdbCacheCleaner: LocalAdbCacheCleaner,
) : ViewModel() {

    private data class InternalState(
        val hasUsageAccess: Boolean = false,
        val systemPromptFreedBytes: Long? = null,
        val isLocalAdbCleaning: Boolean = false,
        val isAdbPairingBusy: Boolean = false,
        val adbPairingError: String? = null,
        val lastAdbResult: AdbCacheCleanResult? = null,
        val isShizukuCleaning: Boolean = false,
        val lastShizukuResult: ShizukuCacheCleanResult? = null,
        val isLoading: Boolean = false,
        val rawCaches: List<AppCacheInfo> = emptyList(),
        val deselectedPackages: Set<String> = emptySet(),
        val errorMessage: String? = null,
    )

    private val internalState = MutableStateFlow(
        InternalState(
            hasUsageAccess = junkRepository.hasUsageAccess(),
        ),
    )

    val uiState: StateFlow<AppCacheUiState> = combine(
        internalState,
        shizukuCacheCleaner.status,
        localAdbCacheCleaner.status,
    ) { state, shizukuStatus, adbStatus ->
        val selectable = state.rawCaches.map { info ->
            SelectableAppCache(
                info = info,
                isSelected = info.packageName !in state.deselectedPackages,
            )
        }
        val selected = selectable.filter { it.isSelected }
        AppCacheUiState(
            hasUsageAccess = state.hasUsageAccess,
            supportsSystemCachePrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
            systemPromptFreedBytes = state.systemPromptFreedBytes,
            localAdbStatus = adbStatus,
            isLocalAdbCleaning = state.isLocalAdbCleaning,
            isAdbPairingBusy = state.isAdbPairingBusy,
            adbPairingError = state.adbPairingError,
            lastAdbResult = state.lastAdbResult,
            shizukuStatus = shizukuStatus,
            isShizukuCleaning = state.isShizukuCleaning,
            lastShizukuResult = state.lastShizukuResult,
            isLoading = state.isLoading,
            appCaches = selectable,
            totalCacheBytes = state.rawCaches.sumOf { it.cacheBytes },
            selectedCount = selected.size,
            selectedCacheBytes = selected.sumOf { it.info.cacheBytes },
            errorMessage = state.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppCacheUiState(),
    )

    init {
        shizukuCacheCleaner.ensureInitialized()
        refresh()
    }

    fun refresh() {
        shizukuCacheCleaner.refreshStatus()
        viewModelScope.launch {
            localAdbCacheCleaner.refreshStatus()
        }
        val usageGranted = junkRepository.hasUsageAccess()
        internalState.update {
            it.copy(
                hasUsageAccess = usageGranted,
                errorMessage = null,
            )
        }
        if (!usageGranted) return

        viewModelScope.launch {
            internalState.update { it.copy(isLoading = true) }
            runCatching {
                junkRepository.queryAppCaches()
            }.onSuccess { list ->
                internalState.update {
                    it.copy(
                        isLoading = false,
                        rawCaches = list,
                        deselectedPackages = it.deselectedPackages.intersect(
                            list.map { item -> item.packageName }.toSet(),
                        ),
                    )
                }
            }.onFailure { err ->
                internalState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Failed to query app caches.",
                    )
                }
            }
        }
    }

    fun onSystemCachePromptCompleted(beforeTotalBytes: Long) {
        if (!junkRepository.hasUsageAccess()) {
            refresh()
            return
        }
        viewModelScope.launch {
            val updated = runCatching { junkRepository.queryAppCaches() }.getOrNull()
            if (updated != null) {
                val afterTotal = updated.sumOf { it.cacheBytes }
                val freed = (beforeTotalBytes - afterTotal).coerceAtLeast(0L)
                internalState.update {
                    it.copy(
                        rawCaches = updated,
                        systemPromptFreedBytes = freed,
                    )
                }
            }
        }
    }

    fun dismissSystemPromptBanner() {
        internalState.update { it.copy(systemPromptFreedBytes = null) }
    }

    fun startLocalAdbPairingSession(withNotification: Boolean) {
        internalState.update { it.copy(adbPairingError = null) }
        localAdbCacheCleaner.startPairingSession(postShadeNotification = withNotification)
    }

    fun stopLocalAdbPairingSession() {
        localAdbCacheCleaner.stopPairingSession(cancelNotification = false)
    }

    fun submitLocalAdbPairing(code: String, manualPort: String) {
        if (internalState.value.isAdbPairingBusy) return
        val portNum = manualPort.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
        viewModelScope.launch {
            internalState.update { it.copy(isAdbPairingBusy = true, adbPairingError = null) }
            val result = localAdbCacheCleaner.pairWithCode(
                pairingCode = code,
                overridePort = portNum,
            )
            internalState.update {
                it.copy(
                    isAdbPairingBusy = false,
                    adbPairingError = result.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun clearAllViaLocalAdb() {
        if (internalState.value.isLocalAdbCleaning) return
        viewModelScope.launch {
            internalState.update {
                it.copy(
                    isLocalAdbCleaning = true,
                    lastAdbResult = null,
                    errorMessage = null,
                )
            }
            val result = localAdbCacheCleaner.clearAllAppCachesInstant()
            internalState.update {
                it.copy(
                    isLocalAdbCleaning = false,
                    lastAdbResult = result,
                    errorMessage = if (!result.success) result.message else null,
                )
            }
            refresh()
        }
    }

    fun unpairLocalAdb() {
        viewModelScope.launch {
            localAdbCacheCleaner.unpair()
            internalState.update { it.copy(lastAdbResult = null, adbPairingError = null) }
        }
    }

    fun dismissLocalAdbResult() {
        internalState.update { it.copy(lastAdbResult = null) }
    }

    fun requestShizukuPermission() {
        shizukuCacheCleaner.requestPermission()
    }

    fun openShizukuManager(): Boolean = shizukuCacheCleaner.launchShizukuManagerApp()

    fun clearAllViaShizuku() {
        if (internalState.value.isShizukuCleaning) return
        viewModelScope.launch {
            internalState.update {
                it.copy(
                    isShizukuCleaning = true,
                    lastShizukuResult = null,
                    errorMessage = null,
                )
            }
            val result = shizukuCacheCleaner.clearAllAppCachesInstant()
            internalState.update {
                it.copy(
                    isShizukuCleaning = false,
                    lastShizukuResult = result,
                    errorMessage = if (!result.success) result.message else null,
                )
            }
            refresh()
        }
    }

    fun dismissShizukuResult() {
        internalState.update { it.copy(lastShizukuResult = null) }
    }

    fun togglePackageSelection(packageName: String) {
        internalState.update { state ->
            val updated = if (packageName in state.deselectedPackages) {
                state.deselectedPackages - packageName
            } else {
                state.deselectedPackages + packageName
            }
            state.copy(deselectedPackages = updated)
        }
    }

    fun toggleSelectAll() {
        internalState.update { state ->
            val allSelected = state.rawCaches.isNotEmpty() &&
                state.rawCaches.none { it.packageName in state.deselectedPackages }
            val nextDeselected = if (allSelected) {
                state.rawCaches.map { it.packageName }.toSet()
            } else {
                emptySet()
            }
            state.copy(deselectedPackages = nextDeselected)
        }
    }
}
