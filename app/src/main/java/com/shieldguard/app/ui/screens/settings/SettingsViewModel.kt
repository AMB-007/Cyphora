package com.shieldguard.app.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.BuildConfig
import com.shieldguard.app.domain.model.ScheduledScanInterval
import com.shieldguard.app.domain.model.WhitelistApp
import com.shieldguard.app.domain.repository.AppSecurityRepository
import com.shieldguard.app.domain.repository.PreferencesRepository
import com.shieldguard.app.domain.usecase.ManageWhitelistUseCase
import com.shieldguard.app.worker.WorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val realTimeProtectionEnabled: Boolean = false,
    val scheduledScanEnabled: Boolean = false,
    val scheduledInterval: ScheduledScanInterval = ScheduledScanInterval.HOURS_24,
    val whitelistedApps: List<WhitelistApp> = emptyList(),
    val signatureDbVersion: Int = 1,
    val signatureDbUpdatedAt: String = "",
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
    private val appSecurityRepository: AppSecurityRepository,
    private val workScheduler: WorkScheduler,
) : ViewModel() {

    private val dbInfoFlow = MutableStateFlow(1 to "")
    private val _events = MutableSharedFlow<SettingsUiEvent>()
    val events: SharedFlow<SettingsUiEvent> = _events.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.observePreferences(),
        manageWhitelistUseCase.observeWhitelist(),
        dbInfoFlow,
    ) { prefs, whitelist, dbInfo ->
        SettingsUiState(
            realTimeProtectionEnabled = prefs.realTimeProtectionEnabled,
            scheduledScanEnabled = prefs.scheduledScanEnabled,
            scheduledInterval = prefs.scheduledInterval,
            whitelistedApps = whitelist,
            signatureDbVersion = dbInfo.first,
            signatureDbUpdatedAt = dbInfo.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(),
    )

    init {
        viewModelScope.launch {
            runCatching { appSecurityRepository.getSignatureDbInfo() }
                .onSuccess { dbInfoFlow.value = it }
        }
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

    fun removeFromWhitelist(packageName: String) {
        viewModelScope.launch {
            manageWhitelistUseCase.removeFromWhitelist(packageName)
        }
    }
}
