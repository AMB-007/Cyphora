package com.shieldguard.app.ui.screens.optimizerextras

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.DeleteReport
import com.shieldguard.app.domain.model.DuplicateGroup
import com.shieldguard.app.domain.model.DuplicateScanState
import com.shieldguard.app.domain.model.JunkCategory
import com.shieldguard.app.domain.model.JunkItem
import com.shieldguard.app.domain.model.LargeFileItem
import com.shieldguard.app.domain.model.LargeFileKind
import com.shieldguard.app.domain.model.LargeFileScanState
import com.shieldguard.app.domain.model.MessengerCategory
import com.shieldguard.app.domain.model.MessengerMediaItem
import com.shieldguard.app.domain.model.MessengerMediaScanState
import com.shieldguard.app.domain.model.StorageBreakdown
import com.shieldguard.app.domain.repository.JunkRepository
import com.shieldguard.app.domain.usecase.DeleteJunkUseCase
import com.shieldguard.app.domain.usecase.GetStorageBreakdownUseCase
import com.shieldguard.app.domain.usecase.ScanDuplicatesUseCase
import com.shieldguard.app.domain.usecase.ScanLargeFilesUseCase
import com.shieldguard.app.domain.usecase.ScanMessengerMediaUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OptimizerExtrasUiState(
    val hasStorageAccess: Boolean = false,
    val storageBreakdown: StorageBreakdown? = null,
    val duplicateState: DuplicateScanState = DuplicateScanState.Idle,
    val selectedDuplicatePaths: Set<String> = emptySet(),
    val largeFileState: LargeFileScanState = LargeFileScanState.Idle,
    val largeKindFilter: LargeFileKind? = null,
    val selectedLargePaths: Set<String> = emptySet(),
    val messengerState: MessengerMediaScanState = MessengerMediaScanState.Idle,
    val messengerFilter: MessengerCategory? = null,
    val selectedMessengerPaths: Set<String> = emptySet(),
    val isDeleting: Boolean = false,
    val lastDeleteReport: DeleteReport? = null,
    val errorMessage: String? = null,
) {
    val selectedDuplicateBytes: Long
        get() = (duplicateState as? DuplicateScanState.Result)
            ?.groups
            ?.flatMap { it.entries }
            ?.filter { it.path in selectedDuplicatePaths }
            ?.sumOf { it.sizeBytes }
            ?: 0L

    val selectedLargeBytes: Long
        get() = (largeFileState as? LargeFileScanState.Result)
            ?.items
            ?.filter { it.item.path in selectedLargePaths }
            ?.sumOf { it.item.sizeBytes }
            ?: 0L

    val selectedMessengerBytes: Long
        get() = (messengerState as? MessengerMediaScanState.Result)
            ?.items
            ?.filter { it.item.path in selectedMessengerPaths }
            ?.sumOf { it.item.sizeBytes }
            ?: 0L
}

@HiltViewModel
class OptimizerExtrasViewModel @Inject constructor(
    private val junkRepository: JunkRepository,
    private val getStorageBreakdownUseCase: GetStorageBreakdownUseCase,
    private val scanDuplicatesUseCase: ScanDuplicatesUseCase,
    private val scanLargeFilesUseCase: ScanLargeFilesUseCase,
    private val scanMessengerMediaUseCase: ScanMessengerMediaUseCase,
    private val deleteJunkUseCase: DeleteJunkUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OptimizerExtrasUiState(hasStorageAccess = junkRepository.hasStorageAccess()),
    )
    val uiState: StateFlow<OptimizerExtrasUiState> = _uiState.asStateFlow()

    private var duplicateJob: Job? = null
    private var largeFileJob: Job? = null
    private var messengerJob: Job? = null

    init {
        refreshStorageBreakdown()
    }

    fun refreshStorageBreakdown(
        knownReclaimableJunkBytes: Long = 0L,
    ) {
        val granted = junkRepository.hasStorageAccess()
        _uiState.update { it.copy(hasStorageAccess = granted) }
        viewModelScope.launch {
            runCatching {
                getStorageBreakdownUseCase(knownReclaimableJunkBytes = knownReclaimableJunkBytes)
            }.onSuccess { breakdown ->
                _uiState.update { it.copy(storageBreakdown = breakdown) }
            }
        }
    }

    fun scanDuplicates() {
        if (!junkRepository.hasStorageAccess()) {
            refreshStorageBreakdown()
            return
        }
        duplicateJob?.cancel()
        duplicateJob = viewModelScope.launch {
            _uiState.update { it.copy(lastDeleteReport = null, errorMessage = null) }
            try {
                scanDuplicatesUseCase().collect { state ->
                    if (state is DuplicateScanState.Result) {
                        val recommendedDeletePaths = state.groups
                            .flatMap { g -> g.entries.filterNot { e -> e.isRecommendedKeep }.map { e -> e.path } }
                            .toSet()
                        _uiState.update {
                            it.copy(
                                duplicateState = state,
                                selectedDuplicatePaths = recommendedDeletePaths,
                            )
                        }
                    } else {
                        _uiState.update { it.copy(duplicateState = state) }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(duplicateState = DuplicateScanState.Error(t.message ?: "Duplicate scan failed"))
                }
            }
        }
    }

    fun toggleDuplicateSelection(path: String) {
        _uiState.update { state ->
            val updated = if (path in state.selectedDuplicatePaths) {
                state.selectedDuplicatePaths - path
            } else {
                state.selectedDuplicatePaths + path
            }
            state.copy(selectedDuplicatePaths = updated)
        }
    }

    fun selectAllRecommendedDuplicateCopies() {
        val result = _uiState.value.duplicateState as? DuplicateScanState.Result ?: return
        val recommended = result.groups
            .flatMap { g -> g.entries.filterNot { it.isRecommendedKeep }.map { it.path } }
            .toSet()
        _uiState.update { state ->
            val allSelected = recommended.isNotEmpty() && recommended.all { it in state.selectedDuplicatePaths }
            state.copy(selectedDuplicatePaths = if (allSelected) emptySet() else recommended)
        }
    }

    fun deleteSelectedDuplicates() {
        val result = _uiState.value.duplicateState as? DuplicateScanState.Result ?: return
        val selected = _uiState.value.selectedDuplicatePaths
        val toDelete = result.groups.flatMap { g ->
            g.entries.filter { it.path in selected }.map { e ->
                JunkItem(
                    path = e.path,
                    name = e.name,
                    category = JunkCategory.DUPLICATE_FILES,
                    sizeBytes = e.sizeBytes,
                    lastModifiedMs = e.lastModifiedMs,
                    isSelected = true,
                )
            }
        }
        if (toDelete.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            val report = deleteJunkUseCase(toDelete)
            val failed = report.failedItems.toSet()
            val deleted = toDelete.map { it.path }.filterNot { it in failed }.toSet()
            val updatedGroups = result.groups.mapNotNull { g ->
                val remaining = g.entries.filterNot { it.path in deleted }
                if (remaining.size >= 2) g.copy(entries = remaining) else null
            }
            val newTotal = updatedGroups.sumOf { it.reclaimableBytes }
            _uiState.update {
                it.copy(
                    isDeleting = false,
                    lastDeleteReport = report,
                    duplicateState = DuplicateScanState.Result(updatedGroups, newTotal),
                    selectedDuplicatePaths = it.selectedDuplicatePaths - deleted,
                )
            }
            refreshStorageBreakdown()
        }
    }

    fun scanLargeFiles() {
        if (!junkRepository.hasStorageAccess()) {
            refreshStorageBreakdown()
            return
        }
        largeFileJob?.cancel()
        largeFileJob = viewModelScope.launch {
            _uiState.update { it.copy(lastDeleteReport = null, errorMessage = null) }
            try {
                scanLargeFilesUseCase().collect { state ->
                    if (state is LargeFileScanState.Result) {
                        _uiState.update {
                            it.copy(
                                largeFileState = state,
                                selectedLargePaths = emptySet(),
                            )
                        }
                    } else {
                        _uiState.update { it.copy(largeFileState = state) }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(largeFileState = LargeFileScanState.Error(t.message ?: "Large file scan failed"))
                }
            }
        }
    }

    fun setLargeKindFilter(kind: LargeFileKind?) {
        _uiState.update { it.copy(largeKindFilter = kind) }
    }

    fun toggleLargeSelection(path: String) {
        _uiState.update { state ->
            val updated = if (path in state.selectedLargePaths) {
                state.selectedLargePaths - path
            } else {
                state.selectedLargePaths + path
            }
            state.copy(selectedLargePaths = updated)
        }
    }

    fun deleteSelectedLargeFiles() {
        val result = _uiState.value.largeFileState as? LargeFileScanState.Result ?: return
        val selected = _uiState.value.selectedLargePaths
        val toDelete = result.items.filter { it.item.path in selected }.map { it.item }
        if (toDelete.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            val report = deleteJunkUseCase(toDelete)
            val failed = report.failedItems.toSet()
            val deleted = toDelete.map { it.path }.filterNot { it in failed }.toSet()
            val remaining = result.items.filterNot { it.item.path in deleted }
            _uiState.update {
                it.copy(
                    isDeleting = false,
                    lastDeleteReport = report,
                    largeFileState = LargeFileScanState.Result(remaining, remaining.sumOf { x -> x.item.sizeBytes }),
                    selectedLargePaths = it.selectedLargePaths - deleted,
                )
            }
            refreshStorageBreakdown()
        }
    }

    fun scanMessengerMedia() {
        if (!junkRepository.hasStorageAccess()) {
            refreshStorageBreakdown()
            return
        }
        messengerJob?.cancel()
        messengerJob = viewModelScope.launch {
            _uiState.update { it.copy(lastDeleteReport = null, errorMessage = null) }
            try {
                scanMessengerMediaUseCase().collect { state ->
                    if (state is MessengerMediaScanState.Result) {
                        val preselected = state.items.filter { it.item.isSelected }.map { it.item.path }.toSet()
                        _uiState.update {
                            it.copy(
                                messengerState = state,
                                selectedMessengerPaths = preselected,
                            )
                        }
                    } else {
                        _uiState.update { it.copy(messengerState = state) }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(messengerState = MessengerMediaScanState.Error(t.message ?: "Messenger scan failed"))
                }
            }
        }
    }

    fun setMessengerFilter(category: MessengerCategory?) {
        _uiState.update { it.copy(messengerFilter = category) }
    }

    fun toggleMessengerSelection(path: String) {
        _uiState.update { state ->
            val updated = if (path in state.selectedMessengerPaths) {
                state.selectedMessengerPaths - path
            } else {
                state.selectedMessengerPaths + path
            }
            state.copy(selectedMessengerPaths = updated)
        }
    }

    fun toggleSelectVisibleMessengerItems() {
        val result = _uiState.value.messengerState as? MessengerMediaScanState.Result ?: return
        val filter = _uiState.value.messengerFilter
        val visiblePaths = result.items
            .filter { filter == null || it.category == filter }
            .map { it.item.path }
            .toSet()
        _uiState.update { state ->
            val allSelected = visiblePaths.isNotEmpty() && visiblePaths.all { it in state.selectedMessengerPaths }
            val next = if (allSelected) {
                state.selectedMessengerPaths - visiblePaths
            } else {
                state.selectedMessengerPaths + visiblePaths
            }
            state.copy(selectedMessengerPaths = next)
        }
    }

    fun deleteSelectedMessengerMedia() {
        val result = _uiState.value.messengerState as? MessengerMediaScanState.Result ?: return
        val selected = _uiState.value.selectedMessengerPaths
        val toDelete = result.items.filter { it.item.path in selected }.map { it.item }
        if (toDelete.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            val report = deleteJunkUseCase(toDelete)
            val failed = report.failedItems.toSet()
            val deleted = toDelete.map { it.path }.filterNot { it in failed }.toSet()
            val remaining = result.items.filterNot { it.item.path in deleted }
            _uiState.update {
                it.copy(
                    isDeleting = false,
                    lastDeleteReport = report,
                    messengerState = MessengerMediaScanState.Result(remaining, remaining.sumOf { x -> x.item.sizeBytes }),
                    selectedMessengerPaths = it.selectedMessengerPaths - deleted,
                )
            }
            refreshStorageBreakdown()
        }
    }

    fun dismissDeleteReport() {
        _uiState.update { it.copy(lastDeleteReport = null) }
    }
}
