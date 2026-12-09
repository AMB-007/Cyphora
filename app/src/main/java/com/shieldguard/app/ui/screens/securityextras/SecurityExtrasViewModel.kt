package com.shieldguard.app.ui.screens.securityextras

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.DormantAppInfo
import com.shieldguard.app.domain.model.PreInstallApkReport
import com.shieldguard.app.domain.repository.JunkRepository
import com.shieldguard.app.domain.usecase.FindDormantAppsUseCase
import com.shieldguard.app.domain.usecase.InspectPreInstallApkUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SecurityExtrasUiState(
    val isInspectingApk: Boolean = false,
    val apkReport: PreInstallApkReport? = null,
    val apkError: String? = null,
    val hasUsageAccess: Boolean = false,
    val selectedInactiveDays: Int = 30,
    val isLoadingDormant: Boolean = false,
    val dormantApps: List<DormantAppInfo> = emptyList(),
    val dormantError: String? = null,
)

@HiltViewModel
class SecurityExtrasViewModel @Inject constructor(
    private val inspectPreInstallApkUseCase: InspectPreInstallApkUseCase,
    private val findDormantAppsUseCase: FindDormantAppsUseCase,
    private val junkRepository: JunkRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SecurityExtrasUiState(hasUsageAccess = junkRepository.hasUsageAccess()),
    )
    val uiState: StateFlow<SecurityExtrasUiState> = _uiState.asStateFlow()

    private var inspectJob: Job? = null
    private var dormantJob: Job? = null

    fun inspectApkUri(uriString: String, displayNameHint: String? = null) {
        inspectJob?.cancel()
        inspectJob = viewModelScope.launch {
            _uiState.update { it.copy(isInspectingApk = true, apkError = null) }
            val result = inspectPreInstallApkUseCase(uriString, displayNameHint)
            result.fold(
                onSuccess = { report ->
                    _uiState.update {
                        it.copy(
                            isInspectingApk = false,
                            apkReport = report,
                            apkError = null,
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isInspectingApk = false,
                            apkError = err.message ?: "Unable to inspect the selected APK.",
                        )
                    }
                },
            )
        }
    }

    fun clearApkReport() {
        _uiState.update { it.copy(apkReport = null, apkError = null) }
    }

    fun refreshDormantApps(minDays: Int = _uiState.value.selectedInactiveDays) {
        val granted = junkRepository.hasUsageAccess()
        _uiState.update {
            it.copy(
                hasUsageAccess = granted,
                selectedInactiveDays = minDays,
                dormantError = null,
            )
        }
        if (!granted) return

        dormantJob?.cancel()
        dormantJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDormant = true) }
            runCatching {
                findDormantAppsUseCase(minDays)
            }.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        isLoadingDormant = false,
                        dormantApps = list,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoadingDormant = false,
                        dormantError = err.message ?: "Unable to query unused apps.",
                    )
                }
            }
        }
    }

    fun onPackageUninstalled(packageName: String) {
        _uiState.update { state ->
            state.copy(
                dormantApps = state.dormantApps.filterNot { it.packageName == packageName },
            )
        }
    }
}
