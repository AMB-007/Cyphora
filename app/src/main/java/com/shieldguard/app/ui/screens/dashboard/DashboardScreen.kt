package com.shieldguard.app.ui.screens.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldguard.app.R
import com.shieldguard.app.domain.model.ScheduledScanInterval
import com.shieldguard.app.ui.components.FeatureCard
import com.shieldguard.app.ui.components.HealthGauge
import com.shieldguard.app.ui.components.ScanCTA
import com.shieldguard.app.ui.components.formatBytes
import com.shieldguard.app.ui.components.formatDateTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    isWideScreen: Boolean,
    snackbarHostState: SnackbarHostState,
    onNavigateToAppScan: () -> Unit,
    onNavigateToJunkCleaner: () -> Unit,
    onNavigateToPermissionAuditor: () -> Unit,
    onNavigateToScanHistory: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current

    val cancelledMsg = stringResource(R.string.dashboard_scan_cancelled)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                DashboardUiEvent.ScanCancelled -> snackbarHostState.showSnackbar(cancelledMsg)
                is DashboardUiEvent.ScanError ->
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.dashboard_scan_error, event.message),
                    )
            }
        }
    }

    val columns = if (isWideScreen) 4 else 2

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(columns) }) {
            OutlinedCard(
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HealthGauge(score = state.score)

                    state.lastScanTimestamp?.let { ts ->
                        Text(
                            text = stringResource(
                                R.string.dashboard_last_scan_prefix,
                                formatDateTime(context, ts),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    state.healthScoreBreakdown?.let { breakdown ->
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (breakdown.threatPenalty > 0) {
                                AssistChip(
                                    onClick = onNavigateToAppScan,
                                    label = {
                                        Text(
                                            text = stringResource(
                                                R.string.dashboard_penalty_threats,
                                                breakdown.threatPenalty,
                                            ),
                                        )
                                    },
                                )
                            }
                            if (breakdown.junkPenalty > 0) {
                                AssistChip(
                                    onClick = onNavigateToJunkCleaner,
                                    label = {
                                        Text(
                                            text = stringResource(
                                                R.string.dashboard_penalty_junk,
                                                breakdown.junkPenalty,
                                            ),
                                        )
                                    },
                                )
                            }
                            if (breakdown.stalenessPenalty > 0) {
                                AssistChip(
                                    onClick = {},
                                    label = {
                                        Text(
                                            text = stringResource(
                                                R.string.dashboard_penalty_stale,
                                                breakdown.stalenessPenalty,
                                            ),
                                        )
                                    },
                                )
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AssistChip(
                            onClick = {},
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = if (state.realTimeProtectionEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            },
                            label = {
                                Text(
                                    text = if (state.realTimeProtectionEnabled) {
                                        stringResource(R.string.dashboard_shield_on)
                                    } else {
                                        stringResource(R.string.dashboard_shield_off)
                                    },
                                )
                            },
                        )

                        val cadenceText = when (state.scheduledInterval) {
                            ScheduledScanInterval.HOURS_12 -> stringResource(R.string.interval_12h)
                            ScheduledScanInterval.HOURS_24 -> stringResource(R.string.interval_24h)
                            ScheduledScanInterval.WEEKLY -> stringResource(R.string.interval_weekly)
                        }
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    text = if (state.scheduledScanEnabled) {
                                        stringResource(R.string.dashboard_schedule_on, cadenceText)
                                    } else {
                                        stringResource(R.string.dashboard_schedule_off)
                                    },
                                )
                            },
                        )
                    }

                    ScanCTA(
                        isScanning = state.isScanning,
                        progress = state.scanProgress,
                        onStartScan = viewModel::startSmartScan,
                        onCancelScan = viewModel::cancelSmartScan,
                    )
                }
            }
        }

        if (state.lastScanTimestamp == null && !state.isScanning) {
            item(span = { GridItemSpan(columns) }) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.dashboard_empty_banner_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.dashboard_empty_banner_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        state.errorMessage?.let { errorMsg ->
            item(span = { GridItemSpan(columns) }) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = stringResource(R.string.dashboard_scan_error, errorMsg),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::dismissError) {
                            Text(text = stringResource(R.string.action_close))
                        }
                    }
                }
            }
        }

        item {
            val appSub = if (state.lastScanTimestamp != null) {
                stringResource(
                    R.string.dashboard_card_app_scan_sub,
                    state.lastAppsScanned,
                    state.lastThreatsFound,
                )
            } else {
                stringResource(R.string.dashboard_card_app_scan_sub_empty)
            }
            FeatureCard(
                title = stringResource(R.string.dashboard_card_app_scan),
                subtitle = appSub,
                icon = Icons.Rounded.Security,
                iconTint = MaterialTheme.colorScheme.primary,
                onClick = onNavigateToAppScan,
            )
        }

        item {
            val junkSub = if (state.lastScanTimestamp != null) {
                stringResource(
                    R.string.dashboard_card_junk_sub,
                    formatBytes(context, state.lastJunkBytesFound),
                )
            } else {
                stringResource(R.string.dashboard_card_junk_sub_empty)
            }
            FeatureCard(
                title = stringResource(R.string.dashboard_card_junk),
                subtitle = junkSub,
                icon = Icons.Rounded.CleaningServices,
                iconTint = MaterialTheme.colorScheme.secondary,
                onClick = onNavigateToJunkCleaner,
            )
        }

        item {
            FeatureCard(
                title = stringResource(R.string.dashboard_card_auditor),
                subtitle = stringResource(R.string.dashboard_card_auditor_sub),
                icon = Icons.Rounded.AdminPanelSettings,
                iconTint = MaterialTheme.colorScheme.tertiary,
                onClick = onNavigateToPermissionAuditor,
            )
        }

        item {
            val historySub = if (state.historyCount == 0) {
                stringResource(R.string.dashboard_card_history_sub_empty)
            } else {
                pluralStringResource(
                    R.plurals.dashboard_card_history_sub,
                    state.historyCount,
                    state.historyCount,
                )
            }
            FeatureCard(
                title = stringResource(R.string.dashboard_card_history),
                subtitle = historySub,
                icon = Icons.Rounded.History,
                iconTint = MaterialTheme.colorScheme.primary,
                onClick = onNavigateToScanHistory,
            )
        }
    }
}
