package com.shieldguard.app.ui.screens.appscan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.AppScanProgress
import com.shieldguard.app.domain.model.ScanHistoryRecord
import com.shieldguard.app.domain.model.ScanType
import com.shieldguard.app.domain.model.ThreatFinding
import com.shieldguard.app.domain.model.WhitelistApp
import com.shieldguard.app.domain.repository.JunkRepository
import com.shieldguard.app.domain.repository.PreferencesRepository
import com.shieldguard.app.domain.usecase.CalculateHealthScoreUseCase
import com.shieldguard.app.domain.usecase.GetScanHistoryUseCase
import com.shieldguard.app.domain.usecase.ManageWhitelistUseCase
import com.shieldguard.app.domain.usecase.ScanAppsUseCase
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

data class AppScanUiState(
    val isScanning: Boolean = false,
    val hasCompletedScan: Boolean = false,
    val appsScanned: Int = 0,
    val progress: AppScanProgress = AppScanProgress(0, 0, "", 0),
    val findings: List<ThreatFinding> = emptyList(),
    val whitelistedApps: List<WhitelistApp> = emptyList(),
    val errorMessage: String? = null,
)

sealed interface AppScanUiEvent {
    data class Whitelisted(val appLabel: String) : AppScanUiEvent
    data class Error(val message: String) : AppScanUiEvent
}

@HiltViewModel
class AppScanViewModel @Inject constructor(
    private val scanAppsUseCase: ScanAppsUseCase,
    private val manageWhitelistUseCase: ManageWhitelistUseCase,
    private val calculateHealthScoreUseCase: CalculateHealthScoreUseCase,
    private val getScanHistoryUseCase: GetScanHistoryUseCase,
    private val preferencesRepository: PreferencesRepository,
    private val junkRepository: JunkRepository,
) : ViewModel() {

    private data class ScanSessionState(
        val isScanning: Boolean = false,
        val hasCompletedScan: Boolean = false,
        val appsScanned: Int = 0,
        val progress: AppScanProgress = AppScanProgress(0, 0, "", 0),
        val findings: List<ThreatFinding> = emptyList(),
        val errorMessage: String? = null,
    )

    private val sessionStateFlow = MutableStateFlow(ScanSessionState())
    private val _events = MutableSharedFlow<AppScanUiEvent>()
    val events: SharedFlow<AppScanUiEvent> = _events.asSharedFlow()

    private var scanJob: Job? = null

    val uiState: StateFlow<AppScanUiState> = combine(
        sessionStateFlow,
        manageWhitelistUseCase.observeWhitelist(),
    ) { session, whitelist ->
        AppScanUiState(
            isScanning = session.isScanning,
            hasCompletedScan = session.hasCompletedScan,
            appsScanned = session.appsScanned,
            progress = session.progress,
            findings = session.findings,
            whitelistedApps = whitelist,
            errorMessage = session.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppScanUiState(),
    )

    fun startScan() {
        if (sessionStateFlow.value.isScanning) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val startMs = System.currentTimeMillis()
            sessionStateFlow.update {
                it.copy(
                    isScanning = true,
                    progress = AppScanProgress(0, 0, "", 0),
                    errorMessage = null,
                )
            }
            try {
                val output = scanAppsUseCase { progress ->
                    sessionStateFlow.update { it.copy(progress = progress) }
                }
                sessionStateFlow.update {
                    it.copy(
                        isScanning = false,
                        hasCompletedScan = true,
                        appsScanned = output.appsScanned,
                        findings = output.findings,
                    )
                }

                val completedMs = System.currentTimeMillis()
                val whitelisted = manageWhitelistUseCase.getWhitelistedPackageNames()
                val junkBytes = junkRepository.getLatestScannedItems().sumOf { it.sizeBytes }
                val score = calculateHealthScoreUseCase(
                    findings = output.findings,
                    whitelistedPackages = whitelisted,
                    junkBytes = junkBytes,
                    lastScanTimestampMs = completedMs,
                    nowMs = completedMs,
                )
                getScanHistoryUseCase.saveHistory(
                    ScanHistoryRecord(
                        timestamp = completedMs,
                        type = ScanType.APP_SCAN,
                        durationMs = (completedMs - startMs).coerceAtLeast(1L),
                        appsScanned = output.appsScanned,
                        threatsFound = output.findings.size,
                        junkBytesFound = junkBytes,
                        junkBytesCleaned = 0L,
                        score = score.score,
                    ),
                )
                preferencesRepository.updateLastScanSummary(
                    timestamp = completedMs,
                    score = score.score,
                    appsScanned = output.appsScanned,
                    threatsFound = output.findings.size,
                    junkBytesFound = junkBytes,
                )
            } catch (ce: CancellationException) {
                sessionStateFlow.update { it.copy(isScanning = false) }
                throw ce
            } catch (t: Throwable) {
                val msg = t.message ?: "App scan failed"
                sessionStateFlow.update { it.copy(isScanning = false, errorMessage = msg) }
                _events.emit(AppScanUiEvent.Error(msg))
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
    }

    fun whitelistPackage(finding: ThreatFinding) {
        viewModelScope.launch {
            runCatching {
                manageWhitelistUseCase.addToWhitelist(finding.packageName, finding.appLabel)
            }.onSuccess {
                sessionStateFlow.update { state ->
                    state.copy(
                        findings = state.findings.filterNot { it.packageName == finding.packageName },
                    )
                }
                _events.emit(AppScanUiEvent.Whitelisted(finding.appLabel))
            }.onFailure { err ->
                _events.emit(AppScanUiEvent.Error(err.message ?: "Unable to whitelist app."))
            }
        }
    }

    fun removeFromWhitelist(packageName: String) {
        viewModelScope.launch {
            runCatching { manageWhitelistUseCase.removeFromWhitelist(packageName) }
        }
    }

    fun notifyActionError(message: String) {
        viewModelScope.launch {
            _events.emit(AppScanUiEvent.Error(message))
        }
    }

    fun recheckPackageAfterUninstall(packageName: String) {
        viewModelScope.launch {
            val updatedForPkg = runCatching {
                scanAppsUseCase.scanSinglePackage(packageName)
            }.getOrDefault(emptyList())

            sessionStateFlow.update { state ->
                val merged = state.findings
                    .filterNot { it.packageName == packageName }
                    .plus(updatedForPkg)
                    .sortedByDescending { it.severity.scorePenalty }
                state.copy(findings = merged)
            }
        }
    }
}
