package com.shieldguard.app.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.ScanHistoryRecord
import com.shieldguard.app.domain.usecase.GetScanHistoryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ScanHistoryUiState(
    val records: List<ScanHistoryRecord> = emptyList(),
)

@HiltViewModel
class ScanHistoryViewModel @Inject constructor(
    private val getScanHistoryUseCase: GetScanHistoryUseCase,
) : ViewModel() {

    val uiState: StateFlow<ScanHistoryUiState> = getScanHistoryUseCase.observeHistory()
        .map { ScanHistoryUiState(records = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ScanHistoryUiState(),
        )

    fun deleteItem(id: Long) {
        viewModelScope.launch {
            getScanHistoryUseCase.deleteHistoryItem(id)
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            getScanHistoryUseCase.clearHistory()
        }
    }
}
