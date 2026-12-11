package com.shieldguard.app.ui.screens.cache

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.repository.JunkRepository
import com.shieldguard.app.worker.CacheCleanerCoordinator
import com.shieldguard.app.worker.CacheCleaningState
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

data class SystemCachePromptOutcome(
    val freedBytes: Long,
    val wasCanceled: Boolean,
)

data class AppCacheUiState(
    val hasUsageAccess: Boolean = false,
    val hasStorageAccess: Boolean = false,
    val isAssistantEnabled: Boolean = false,
    val supportsSystemCachePrompt: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
    val cleaningState: CacheCleaningState = CacheCleaningState.Idle,
    val systemPromptOutcome: SystemCachePromptOutcome? = null,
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
    private val coordinator: CacheCleanerCoordinator,
) : ViewModel() {

    private data class InternalState(
        val hasUsageAccess: Boolean = false,
        val hasStorageAccess: Boolean = false,
        val isAssistantEnabled: Boolean = false,
        val systemPromptOutcome: SystemCachePromptOutcome? = null,
        val isLoading: Boolean = false,
        val rawCaches: List<AppCacheInfo> = emptyList(),
        val deselectedPackages: Set<String> = emptySet(),
        val errorMessage: String? = null,
    )

    private val internalState = MutableStateFlow(
        InternalState(
            hasUsageAccess = junkRepository.hasUsageAccess(),
            hasStorageAccess = junkRepository.hasStorageAccess(),
            isAssistantEnabled = coordinator.isAccessibilityAssistantEnabled(),
        ),
    )

    val uiState: StateFlow<AppCacheUiState> = combine(
        internalState,
        coordinator.state,
    ) { state, cleaningState ->
        val selectable = state.rawCaches.map { info ->
            SelectableAppCache(
                info = info,
                isSelected = info.packageName !in state.deselectedPackages,
            )
        }
        val selected = selectable.filter { it.isSelected }
        AppCacheUiState(
            hasUsageAccess = state.hasUsageAccess,
            hasStorageAccess = state.hasStorageAccess,
            isAssistantEnabled = state.isAssistantEnabled,
            supportsSystemCachePrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
            cleaningState = cleaningState,
            systemPromptOutcome = state.systemPromptOutcome,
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
        refresh()
    }

    fun refresh() {
        val usageGranted = junkRepository.hasUsageAccess()
        val storageGranted = junkRepository.hasStorageAccess()
        val assistantEnabled = coordinator.isAccessibilityAssistantEnabled()
        internalState.update {
            it.copy(
                hasUsageAccess = usageGranted,
                hasStorageAccess = storageGranted,
                isAssistantEnabled = assistantEnabled,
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

    fun startAutoCleanSelected() {
        val selectedApps = uiState.value.appCaches
            .filter { it.isSelected && it.info.cacheBytes > 0L }
            .map { it.info }
        if (selectedApps.isEmpty()) return
        coordinator.startCleaning(selectedApps)
    }

    fun cancelAutoClean() {
        coordinator.cancelCleaning()
    }

    fun dismissCompletedBanner() {
        coordinator.dismissCompleted()
        refresh()
    }

    fun onSystemCachePromptCompleted(beforeTotalBytes: Long, wasCanceled: Boolean) {
        val usageGranted = junkRepository.hasUsageAccess()
        val storageGranted = junkRepository.hasStorageAccess()
        if (!usageGranted) {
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
                        hasUsageAccess = true,
                        hasStorageAccess = storageGranted,
                        rawCaches = updated,
                        systemPromptOutcome = SystemCachePromptOutcome(
                            freedBytes = freed,
                            wasCanceled = wasCanceled && freed == 0L,
                        ),
                    )
                }
            } else {
                refresh()
            }
        }
    }

    fun dismissSystemPromptBanner() {
        internalState.update { it.copy(systemPromptOutcome = null) }
    }
}
