package com.shieldguard.app.ui.screens.cache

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

data class AppCacheUiState(
    val hasUsageAccess: Boolean = false,
    val isAssistantEnabled: Boolean = false,
    val isLoading: Boolean = false,
    val appCaches: List<SelectableAppCache> = emptyList(),
    val totalCacheBytes: Long = 0L,
    val selectedCount: Int = 0,
    val selectedCacheBytes: Long = 0L,
    val cleaningState: CacheCleaningState = CacheCleaningState.Idle,
    val errorMessage: String? = null,
)

@HiltViewModel
class AppCacheViewModel @Inject constructor(
    private val junkRepository: JunkRepository,
    private val cacheCleanerCoordinator: CacheCleanerCoordinator,
) : ViewModel() {

    private data class InternalState(
        val hasUsageAccess: Boolean = false,
        val isAssistantEnabled: Boolean = false,
        val isLoading: Boolean = false,
        val rawCaches: List<AppCacheInfo> = emptyList(),
        val deselectedPackages: Set<String> = emptySet(),
        val errorMessage: String? = null,
    )

    private val internalState = MutableStateFlow(
        InternalState(
            hasUsageAccess = junkRepository.hasUsageAccess(),
            isAssistantEnabled = cacheCleanerCoordinator.isAccessibilityAssistantEnabled(),
        ),
    )

    val uiState: StateFlow<AppCacheUiState> = combine(
        internalState,
        cacheCleanerCoordinator.state,
    ) { state, cleanState ->
        val selectable = state.rawCaches.map { info ->
            SelectableAppCache(
                info = info,
                isSelected = info.packageName !in state.deselectedPackages,
            )
        }
        val selected = selectable.filter { it.isSelected }
        AppCacheUiState(
            hasUsageAccess = state.hasUsageAccess,
            isAssistantEnabled = state.isAssistantEnabled,
            isLoading = state.isLoading,
            appCaches = selectable,
            totalCacheBytes = state.rawCaches.sumOf { it.cacheBytes },
            selectedCount = selected.size,
            selectedCacheBytes = selected.sumOf { it.info.cacheBytes },
            cleaningState = cleanState,
            errorMessage = state.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppCacheUiState(),
    )

    init {
        refresh()
        viewModelScope.launch {
            cacheCleanerCoordinator.state.collect { cleanState ->
                if (cleanState is CacheCleaningState.Completed) {
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        val usageGranted = junkRepository.hasUsageAccess()
        val assistantEnabled = cacheCleanerCoordinator.isAccessibilityAssistantEnabled()
        internalState.update {
            it.copy(
                hasUsageAccess = usageGranted,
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

    fun startOneClickClean() {
        val selected = uiState.value.appCaches
            .filter { it.isSelected }
            .map { it.info }
        if (selected.isEmpty()) return
        cacheCleanerCoordinator.startBulkClean(selected)
    }

    fun stopOneClickClean() {
        cacheCleanerCoordinator.stopBulkClean()
    }

    fun dismissCompletedBanner() {
        cacheCleanerCoordinator.dismissCompleted()
    }
}
