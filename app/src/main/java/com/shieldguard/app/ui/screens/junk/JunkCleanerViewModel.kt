package com.shieldguard.app.ui.screens.junk

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.JunkCategory
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.JunkScanState
import com.shieldguard.app.domain.model.ScanHistoryRecord
import com.shieldguard.app.domain.model.ScanType
import com.shieldguard.app.domain.repository.PreferencesRepository
import com.shieldguard.app.domain.usecase.CalculateHealthScoreUseCase
import com.shieldguard.app.domain.usecase.DeleteJunkUseCase
import com.shieldguard.app.domain.usecase.GetScanHistoryUseCase
import com.shieldguard.app.domain.usecase.ManageWhitelistUseCase
import com.shieldguard.app.domain.usecase.ScanJunkUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class JunkCleanerUiState(
    val hasStorageAccess: Boolean = false,
    val legacyPermissionPermanentlyDenied: Boolean = false,
    val scanState: JunkScanState = JunkScanState.Idle,
    val items: List<JunkItem> = emptyList(),
    val isDeleting: Boolean = false,
    val deleteReport: DeleteReport? = null,
    val errorMessage: String? = null,
) {
    val selectedItems: List<JunkItem>
        get() = items.filter { it.isSelected }

    val selectedCount: Int
        get() = selectedItems.size

    val selectedBytes: Long
        get() = selectedItems.sumOf { it.sizeBytes }
}

@HiltViewModel
class JunkCleanerViewModel @Inject constructor(
    private val scanJunkUseCase: ScanJunkUseCase,
    private val deleteJunkUseCase: DeleteJunkUseCase,
    private val getScanHistoryUseCase: GetScanHistoryUseCase,
    private val manageWhitelistUseCase: ManageWhitelistUseCase,
    private val calculateHealthScoreUseCase: CalculateHealthScoreUseCase,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        JunkCleanerUiState(hasStorageAccess = scanJunkUseCase.hasStorageAccess()),
    )
    val uiState: StateFlow<JunkCleanerUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null

    fun refreshPermissionState() {
        val granted = scanJunkUseCase.hasStorageAccess()
        _uiState.update { state ->
            state.copy(
                hasStorageAccess = granted,
                legacyPermissionPermanentlyDenied = if (granted) false else state.legacyPermissionPermanentlyDenied,
            )
        }
    }

    fun markLegacyPermissionDenied(permanentlyDenied: Boolean) {
        _uiState.update {
            it.copy(
                hasStorageAccess = scanJunkUseCase.hasStorageAccess(),
                legacyPermissionPermanentlyDenied = permanentlyDenied,
            )
        }
    }

    fun startScan() {
        if (!scanJunkUseCase.hasStorageAccess()) {
            refreshPermissionState()
            return
        }
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.update { it.copy(deleteReport = null, errorMessage = null) }
            try {
                scanJunkUseCase().collect { state ->
                    when (state) {
                        is JunkScanState.Result -> {
                            _uiState.update {
                                it.copy(
                                    scanState = state,
                                    items = state.items,
                                )
                            }
                        }
                        else -> {
                            _uiState.update { it.copy(scanState = state) }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(scanState = JunkScanState.Idle) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        scanState = JunkScanState.Error(t.message ?: "Failed to scan storage."),
                    )
                }
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
    }

    fun toggleItemSelection(path: String) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.path == path) item.copy(isSelected = !item.isSelected) else item
                },
            )
        }
    }

    fun toggleCategorySelection(category: JunkCategory) {
        _uiState.update { state ->
            val categoryItems = state.items.filter { it.category == category }
            val allSelected = categoryItems.isNotEmpty() && categoryItems.all { it.isSelected }
            val targetState = !allSelected
            state.copy(
                items = state.items.map { item ->
                    if (item.category == category) item.copy(isSelected = targetState) else item
                },
            )
        }
    }

    fun deleteSelected() {
        val selected = _uiState.value.selectedItems
        if (selected.isEmpty() || _uiState.value.isDeleting) return

        viewModelScope.launch {
            val totalBeforeDelete = _uiState.value.items.sumOf { it.sizeBytes }
            val startMs = System.currentTimeMillis()
            _uiState.update { it.copy(isDeleting = true, errorMessage = null) }

            try {
                val report = deleteJunkUseCase(selected)
                val remainingItems = scanJunkUseCase.getLatestScannedItems()
                val remainingBytes = remainingItems.sumOf { it.sizeBytes }

                val completedMs = System.currentTimeMillis()
                runCatching {
                    val prefs = preferencesRepository.observePreferences().first()
                    val whitelisted = manageWhitelistUseCase.getWhitelistedPackageNames()
                    val updatedScore = calculateHealthScoreUseCase(
                        findings = emptyList(),
                        whitelistedPackages = whitelisted,
                        junkBytes = remainingBytes,
                        lastScanTimestampMs = completedMs,
                        nowMs = completedMs,
                    )

                    getScanHistoryUseCase.saveHistory(
                        ScanHistoryRecord(
                            timestamp = completedMs,
                            type = ScanType.JUNK_SCAN,
                            durationMs = (completedMs - startMs).coerceAtLeast(1L),
                            appsScanned = prefs.lastAppsScanned,
                            threatsFound = prefs.lastThreatsFound,
                            junkBytesFound = totalBeforeDelete,
                            junkBytesCleaned = report.freedBytes,
                            score = updatedScore.score,
                        ),
                    )
                }

                _uiState.update { state ->
                    state.copy(
                        isDeleting = false,
                        items = remainingItems,
                        scanState = JunkScanState.Result(
                            items = remainingItems,
                            totalBytes = remainingBytes,
                            scanDurationMs = (state.scanState as? JunkScanState.Result)?.scanDurationMs ?: 0L,
                        ),
                        deleteReport = report,
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isDeleting = false) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isDeleting = false,
                        errorMessage = t.message ?: "Failed to clean selected files.",
                    )
                }
            }
        }
    }

    fun dismissDeleteReport() {
        _uiState.update { it.copy(deleteReport = null, errorMessage = null) }
    }
}
