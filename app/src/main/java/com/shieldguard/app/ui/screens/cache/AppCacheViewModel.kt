package com.shieldguard.app.ui.screens.cache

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

data class AppCacheUiState(
    val hasUsageAccess: Boolean = false,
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
        AppCacheUiState(hasUsageAccess = junkRepository.hasUsageAccess()),
    )
    val uiState: StateFlow<AppCacheUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        val granted = junkRepository.hasUsageAccess()
        _uiState.update { it.copy(hasUsageAccess = granted, errorMessage = null) }
        if (!granted) return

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
}
