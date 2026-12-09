package com.shieldguard.app.ui.screens.auditor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldguard.app.domain.model.AuditedAppPermission
import com.shieldguard.app.domain.model.DangerousPermissionGroup
import com.shieldguard.app.domain.repository.AppSecurityRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PermissionAuditorUiState(
    val isLoading: Boolean = true,
    val selectedFilter: DangerousPermissionGroup? = null,
    val apps: List<AuditedAppPermission> = emptyList(),
    val errorMessage: String? = null,
)

@HiltViewModel
class PermissionAuditorViewModel @Inject constructor(
    private val appSecurityRepository: AppSecurityRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val isLoadingFlow = MutableStateFlow(true)
    private val allAuditedFlow = MutableStateFlow<List<AuditedAppPermission>>(emptyList())
    private val errorFlow = MutableStateFlow<String?>(null)
    private val selectedFilterNameFlow = savedStateHandle.getStateFlow<String?>(KEY_SELECTED_FILTER, null)

    val uiState: StateFlow<PermissionAuditorUiState> = combine(
        isLoadingFlow,
        allAuditedFlow,
        selectedFilterNameFlow,
        errorFlow,
    ) { loading, apps, filterName, error ->
        val filter = filterName?.let { name ->
            runCatching { DangerousPermissionGroup.valueOf(name) }.getOrNull()
        }
        val filtered = if (filter == null) {
            apps
        } else {
            apps.filter { filter in it.grantedGroups }
        }
        PermissionAuditorUiState(
            isLoading = loading,
            selectedFilter = filter,
            apps = filtered,
            errorMessage = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PermissionAuditorUiState(),
    )

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            isLoadingFlow.value = true
            errorFlow.value = null
            runCatching {
                appSecurityRepository.auditInstalledAppPermissions()
            }.onSuccess { result ->
                allAuditedFlow.value = result
            }.onFailure { err ->
                errorFlow.value = err.message ?: "Unable to audit installed app permissions."
            }
            isLoadingFlow.value = false
        }
    }

    fun selectFilter(group: DangerousPermissionGroup?) {
        savedStateHandle[KEY_SELECTED_FILTER] = group?.name
    }

    companion object {
        private const val KEY_SELECTED_FILTER = "selected_permission_filter"
    }
}
