package com.shieldguard.app.ui.screens.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.HealthScore
import com.shieldguard.app.domain.model.ScanHistoryRecord
import com.shieldguard.app.domain.model.ScanResult
import com.shieldguard.app.domain.model.ScheduledScanInterval
import com.shieldguard.app.domain.model.SmartScanPhase
import com.shieldguard.app.domain.model.SmartScanProgress
import com.shieldguard.app.domain.model.StorageBreakdown
import com.shieldguard.app.domain.repository.PreferencesRepository
import com.shieldguard.app.domain.usecase.GetScanHistoryUseCase
import com.shieldguard.app.domain.usecase.GetStorageBreakdownUseCase
import com.shieldguard.app.domain.usecase.RunSmartScanUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DashboardUiState(
    val score: Int? = null,
    val healthScoreBreakdown: HealthScore? = null,
    val lastScanTimestamp: Long? = null,
    val lastAppsScanned: Int = 0,
    val lastThreatsFound: Int = 0,
    val lastJunkBytesFound: Long = 0L,
    val historyCount: Int = 0,
    val realTimeProtectionEnabled: Boolean = false,
    val scheduledScanEnabled: Boolean = false,
    val scheduledInterval: ScheduledScanInterval = ScheduledScanInterval.HOURS_24,
    val isScanning: Boolean = false,
    val scanProgress: SmartScanProgress = SmartScanProgress(SmartScanPhase.IDLE, 0f, ""),
    val lastScanResult: ScanResult? = null,
    val storageBreakdown: StorageBreakdown? = null,
    val errorMessage: String? = null,
)

sealed interface DashboardUiEvent {
    data object ScanCancelled : DashboardUiEvent
    data class ScanError(val message: String) : DashboardUiEvent
}

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    getScanHistoryUseCase: GetScanHistoryUseCase,
    private val runSmartScanUseCase: RunSmartScanUseCase,
    private val getStorageBreakdownUseCase: GetStorageBreakdownUseCase,
) : ViewModel() {

    private data class ScanSessionState(
        val isScanning: Boolean = false,
        val progress: SmartScanProgress = SmartScanProgress(SmartScanPhase.IDLE, 0f, ""),
        val result: ScanResult? = null,
        val storageBreakdown: StorageBreakdown? = null,
        val errorMessage: String? = null,
    )

    private val sessionStateFlow = MutableStateFlow(ScanSessionState())
    private val _events = MutableSharedFlow<DashboardUiEvent>()
    val events: SharedFlow<DashboardUiEvent> = _events.asSharedFlow()

    private var activeScanJob: Job? = null

    val uiState: StateFlow<DashboardUiState> = combine(
        preferencesRepository.observePreferences(),
        getScanHistoryUseCase.observeHistory(),
        sessionStateFlow,
    ) { prefs, history: List<ScanHistoryRecord>, session ->
        DashboardUiState(
            score = prefs.lastKnownHealthScore,
            healthScoreBreakdown = session.result?.healthScore,
            lastScanTimestamp = prefs.lastScanTimestamp,
            lastAppsScanned = prefs.lastAppsScanned,
            lastThreatsFound = prefs.lastThreatsFound,
            lastJunkBytesFound = prefs.lastJunkBytesFound,
            historyCount = history.size,
            realTimeProtectionEnabled = prefs.realTimeProtectionEnabled,
            scheduledScanEnabled = prefs.scheduledScanEnabled,
            scheduledInterval = prefs.scheduledInterval,
            isScanning = session.isScanning,
            scanProgress = session.progress,
            lastScanResult = session.result,
            storageBreakdown = session.storageBreakdown,
            errorMessage = session.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DashboardUiState(),
    )

    init {
        refreshStorageSummary()
    }

    fun refreshStorageSummary() {
        viewModelScope.launch {
            runCatching {
                val latestJunk = uiState.value.lastJunkBytesFound
                getStorageBreakdownUseCase(knownReclaimableJunkBytes = latestJunk)
            }.onSuccess { breakdown ->
                sessionStateFlow.update { it.copy(storageBreakdown = breakdown) }
            }
        }
    }

    fun startSmartScan() {
        if (sessionStateFlow.value.isScanning) return
        activeScanJob?.cancel()
        activeScanJob = viewModelScope.launch {
            sessionStateFlow.update {
                it.copy(
                    isScanning = true,
                    progress = SmartScanProgress(SmartScanPhase.SCANNING_APPS, 0f, ""),
                    errorMessage = null,
                )
            }
            try {
                val result = runSmartScanUseCase { progress ->
                    sessionStateFlow.update { it.copy(progress = progress) }
                }
                val breakdown = runCatching {
                    getStorageBreakdownUseCase(knownReclaimableJunkBytes = result.junkBytesFound)
                }.getOrNull()
                sessionStateFlow.update {
                    it.copy(
                        isScanning = false,
                        result = result,
                        storageBreakdown = breakdown ?: it.storageBreakdown,
                    )
                }
            } catch (ce: CancellationException) {
                sessionStateFlow.update {
                    it.copy(
                        isScanning = false,
                        progress = SmartScanProgress(SmartScanPhase.CANCELLED, 0f, ""),
                    )
                }
                _events.emit(DashboardUiEvent.ScanCancelled)
                throw ce
            } catch (t: Throwable) {
                val msg = t.message ?: "Unexpected error while scanning"
                sessionStateFlow.update {
                    it.copy(
                        isScanning = false,
                        progress = SmartScanProgress(SmartScanPhase.ERROR, 0f, ""),
                        errorMessage = msg,
                    )
                }
                _events.emit(DashboardUiEvent.ScanError(msg))
            }
        }
    }

    fun cancelSmartScan() {
        activeScanJob?.cancel()
        activeScanJob = null
    }

    fun dismissError() {
        sessionStateFlow.update { it.copy(errorMessage = null) }
    }
}
