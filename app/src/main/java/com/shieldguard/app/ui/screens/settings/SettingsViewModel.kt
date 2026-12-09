package com.shieldguard.app.ui.screens.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.BuildConfig
import com.shieldguard.app.di.IoDispatcher
import com.shieldguard.app.domain.model.BundleImportResult
import com.shieldguard.app.domain.model.ScheduledScanInterval
import com.shieldguard.app.domain.model.ThreatIntelStatus
import com.shieldguard.app.domain.model.WhitelistApp
import com.shieldguard.app.domain.repository.PreferencesRepository
import com.shieldguard.app.domain.usecase.ManageThreatIntelUseCase
import com.shieldguard.app.domain.usecase.ManageWhitelistUseCase
import com.shieldguard.app.worker.WorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class SettingsUiState(
    val realTimeProtectionEnabled: Boolean = false,
    val scheduledScanEnabled: Boolean = false,
    val scheduledInterval: ScheduledScanInterval = ScheduledScanInterval.HOURS_24,
    val useDynamicColor: Boolean = false,
    val whitelistedApps: List<WhitelistApp> = emptyList(),
    val threatIntelStatus: ThreatIntelStatus? = null,
    val bundleImportResult: BundleImportResult? = null,
    val isImportingBundle: Boolean = false,
    val appVersionName: String = BuildConfig.VERSION_NAME,
    val applicationId: String = BuildConfig.APPLICATION_ID,
)

sealed interface SettingsUiEvent {
    data object ProtectionServiceFailed : SettingsUiEvent
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val manageWhitelistUseCase: ManageWhitelistUseCase,
    private val manageThreatIntelUseCase: ManageThreatIntelUseCase,
    private val workScheduler: WorkScheduler,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private data class BundleMetaState(
        val status: ThreatIntelStatus? = null,
        val importResult: BundleImportResult? = null,
        val isImporting: Boolean = false,
    )

    private val bundleMetaFlow = MutableStateFlow(BundleMetaState())
    private val _events = MutableSharedFlow<SettingsUiEvent>()
    val events: SharedFlow<SettingsUiEvent> = _events.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.observePreferences(),
        manageWhitelistUseCase.observeWhitelist(),
        bundleMetaFlow,
    ) { prefs, whitelist, bundleMeta ->
        SettingsUiState(
            realTimeProtectionEnabled = prefs.realTimeProtectionEnabled,
            scheduledScanEnabled = prefs.scheduledScanEnabled,
            scheduledInterval = prefs.scheduledInterval,
            useDynamicColor = prefs.useDynamicColor,
            whitelistedApps = whitelist,
            threatIntelStatus = bundleMeta.status,
            bundleImportResult = bundleMeta.importResult,
            isImportingBundle = bundleMeta.isImporting,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(),
    )

    init {
        refreshThreatIntelStatus()
    }

    fun refreshThreatIntelStatus() {
        viewModelScope.launch {
            runCatching { manageThreatIntelUseCase.getStatus() }
                .onSuccess { status ->
                    bundleMetaFlow.value = bundleMetaFlow.value.copy(status = status)
                }
        }
    }

    fun importSignedBundleUri(context: Context, uri: Uri) {
        if (bundleMetaFlow.value.isImporting) return
        viewModelScope.launch {
            bundleMetaFlow.value = bundleMetaFlow.value.copy(
                isImporting = true,
                importResult = null,
            )
            val result = withContext(ioDispatcher) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                        it.readText()
                    } ?: error("Unable to open selected bundle file.")
                    manageThreatIntelUseCase.importBundle(raw)
                }.getOrElse { err ->
                    BundleImportResult(
                        success = false,
                        errorMessage = err.message ?: "Failed to read bundle file.",
                    )
                }
            }
            val updatedStatus = if (result.success) {
                runCatching { manageThreatIntelUseCase.getStatus() }.getOrNull()
                    ?: bundleMetaFlow.value.status
            } else {
                bundleMetaFlow.value.status
            }
            bundleMetaFlow.value = BundleMetaState(
                status = updatedStatus,
                importResult = result,
                isImporting = false,
            )
        }
    }

    fun dismissBundleImportResult() {
        bundleMetaFlow.value = bundleMetaFlow.value.copy(importResult = null)
    }

    fun setRealTimeProtection(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                val started = workScheduler.startProtectionService()
                if (started) {
                    preferencesRepository.setRealTimeProtection(true)
                } else {
                    preferencesRepository.setRealTimeProtection(false)
                    _events.emit(SettingsUiEvent.ProtectionServiceFailed)
                }
            } else {
                workScheduler.stopProtectionService()
                preferencesRepository.setRealTimeProtection(false)
            }
        }
    }

    fun setScheduledScanEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setScheduledScanEnabled(enabled)
            if (enabled) {
                workScheduler.schedulePeriodicScan(uiState.value.scheduledInterval)
            } else {
                workScheduler.cancelPeriodicScan()
            }
        }
    }

    fun setScheduledInterval(interval: ScheduledScanInterval) {
        viewModelScope.launch {
            preferencesRepository.setScheduledInterval(interval)
            if (uiState.value.scheduledScanEnabled) {
                workScheduler.schedulePeriodicScan(interval)
            }
        }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setUseDynamicColor(enabled)
        }
    }

    fun removeFromWhitelist(packageName: String) {
        viewModelScope.launch {
            manageWhitelistUseCase.removeFromWhitelist(packageName)
        }
    }
}
