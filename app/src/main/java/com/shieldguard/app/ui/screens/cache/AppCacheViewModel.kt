package com.shieldguard.app.ui.screens.cache

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.AppCacheInfo
import com.shieldguard.app.domain.repository.JunkRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Result summary displayed after returning from Android's `ACTION_CLEAR_APP_CACHE` dialog. */
data class SystemCachePromptOutcome(
    val freedBytes: Long,
    val wasCanceled: Boolean,
)

data class AppCacheUiState(
    val hasUsageAccess: Boolean = false,
    val hasStorageAccess: Boolean = false,
    val supportsSystemCachePrompt: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
    val systemPromptOutcome: SystemCachePromptOutcome? = null,
    val isLoading: Boolean = false,
    val appCaches: List<AppCacheInfo> = emptyList(),
    val totalCacheBytes: Long = 0L,
    val errorMessage: String? = null,
)

@HiltViewModel
class AppCacheViewModel @Inject constructor(
    private val junkRepository: JunkRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AppCacheUiState(
            hasUsageAccess = junkRepository.hasUsageAccess(),
            hasStorageAccess = junkRepository.hasStorageAccess(),
        ),
    )
    val uiState: StateFlow<AppCacheUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        val usageGranted = junkRepository.hasUsageAccess()
        val storageGranted = junkRepository.hasStorageAccess()
        _uiState.update {
            it.copy(
                hasUsageAccess = usageGranted,
                hasStorageAccess = storageGranted,
                errorMessage = null,
            )
        }
        if (!usageGranted) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            runCatching {
                junkRepository.queryAppCaches()
            }.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        appCaches = list,
                        totalCacheBytes = list.sumOf { item -> item.cacheBytes },
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Failed to query app caches.",
                    )
                }
            }
        }
    }

    fun onSystemCachePromptCompleted(beforeTotalBytes: Long, wasCanceled: Boolean) {
        val usageGranted = junkRepository.hasUsageAccess()
        val storageGranted = junkRepository.hasStorageAccess()
        if (!usageGranted) {
            _uiState.update {
                it.copy(
                    hasUsageAccess = false,
                    hasStorageAccess = storageGranted,
                    systemPromptOutcome = SystemCachePromptOutcome(
                        freedBytes = 0L,
                        wasCanceled = wasCanceled,
                    ),
                )
            }
            return
        }

        viewModelScope.launch {
            val updated = runCatching { junkRepository.queryAppCaches() }.getOrNull()
            if (updated != null) {
                val afterTotal = updated.sumOf { it.cacheBytes }
                val freed = (beforeTotalBytes - afterTotal).coerceAtLeast(0L)
                _uiState.update {
                    it.copy(
                        hasUsageAccess = true,
                        hasStorageAccess = storageGranted,
                        appCaches = updated,
                        totalCacheBytes = afterTotal,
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
        _uiState.update { it.copy(systemPromptOutcome = null) }
    }
}
