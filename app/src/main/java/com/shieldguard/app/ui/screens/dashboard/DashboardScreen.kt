package com.shieldguard.app.ui.screens.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldguard.app.R
import com.shieldguard.app.ui.components.FeatureCard
import com.shieldguard.app.ui.components.HealthGauge
import com.shieldguard.app.ui.components.ScanCTA
import com.shieldguard.app.ui.components.formatBytes
import com.shieldguard.app.ui.components.formatDateTime
import com.shieldguard.app.ui.theme.LocalCyphoraColors

@Composable
fun DashboardScreen(
    onOpenAppScan: () -> Unit,
    onOpenApkInspector: () -> Unit,
    onOpenCacheCleaner: () -> Unit,
    onOpenJunkCleaner: () -> Unit,
    onOpenPermissionAuditor: () -> Unit,
    onOpenDormantApps: () -> Unit,
    onOpenHistory: () -> Unit,
    snackbarHostState: SnackbarHostState,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val semantics = LocalCyphoraColors.current

    LaunchedEffect(Unit) {
        viewModel.refreshStorageSummary()
        viewModel.events.collect { event ->
            when (event) {
                DashboardUiEvent.ScanCancelled -> {
                    snackbarHostState.showSnackbar(resources.getString(R.string.dashboard_scan_cancelled))
                }
                is DashboardUiEvent.ScanError -> {
                    snackbarHostState.showSnackbar(
                        resources.getString(R.string.dashboard_scan_error, event.message),
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Calm architectural Health & Smart Scan card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantics.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HealthGauge(
                            score = uiState.score,
                            diameter = 120.dp,
                            strokeWidth = 9.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.dashboard_score_label),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val lastScanText = uiState.lastScanTimestamp?.let { formatDateTime(it) }
                                ?: stringResource(R.string.dashboard_never_scanned)
                            Text(
                                text = stringResource(R.string.dashboard_last_scan_prefix, lastScanText),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (uiState.lastScanTimestamp != null) {
                                Text(
                                    text = stringResource(
                                        R.string.dashboard_summary_counts,
                                        uiState.lastAppsScanned,
                                        uiState.lastThreatsFound,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (uiState.lastThreatsFound > 0) semantics.critical else semantics.healthy,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.dashboard_card_junk_sub,
                                        formatBytes(context, uiState.lastJunkBytesFound),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.dashboard_empty_banner_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = semantics.hairline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (uiState.realTimeProtectionEnabled) {
                                stringResource(R.string.dashboard_shield_on)
                            } else {
                                stringResource(R.string.dashboard_shield_off)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (uiState.realTimeProtectionEnabled) {
                                semantics.healthy
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        val scheduleLabel = if (uiState.scheduledScanEnabled) {
                            val cadence = when (uiState.scheduledInterval) {
                                com.shieldguard.app.domain.model.ScheduledScanInterval.HOURS_12 -> "12h"
                                com.shieldguard.app.domain.model.ScheduledScanInterval.HOURS_24 -> "24h"
                                com.shieldguard.app.domain.model.ScheduledScanInterval.WEEKLY -> "7d"
                            }
                            stringResource(R.string.dashboard_schedule_on, cadence)
                        } else {
                            stringResource(R.string.dashboard_schedule_off)
                        }
                        Text(
                            text = scheduleLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    ScanCTA(
                        isScanning = uiState.isScanning,
                        progress = uiState.scanProgress,
                        onStartScan = viewModel::startSmartScan,
                        onStopScan = viewModel::cancelSmartScan,
                    )
                }
            }
        }

        // 2. Clean Device Storage Meter
        uiState.storageBreakdown?.takeIf { it.totalBytes > 0L }?.let { breakdown ->
            item {
                val usedFraction = (breakdown.usedBytes.toFloat() / breakdown.totalBytes.toFloat())
                    .coerceIn(0.02f, 1f)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantics.hairline),
                    onClick = onOpenCacheCleaner,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.dashboard_storage_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(
                                    R.string.donut_capacity_header,
                                    formatBytes(context, breakdown.usedBytes),
                                    formatBytes(context, breakdown.totalBytes),
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(semantics.chartFree),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(usedFraction)
                                    .height(8.dp)
                                    .background(semantics.chartApps),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (breakdown.hasUsageBreakdown) {
                                    stringResource(
                                        R.string.dashboard_storage_caches_hint,
                                        formatBytes(context, breakdown.appCachesBytes),
                                    )
                                } else {
                                    stringResource(R.string.dashboard_storage_free_hint, formatBytes(context, breakdown.freeBytes))
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(R.string.dashboard_open_storage),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        // 3. Flush Grouped Tools Section
        item {
            Text(
                text = stringResource(R.string.dashboard_tools_section),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantics.hairline),
            ) {
                Column {
                    FeatureCard(
                        title = stringResource(R.string.dashboard_card_app_scan),
                        subtitle = if (uiState.lastScanTimestamp != null) {
                            stringResource(R.string.dashboard_card_app_scan_sub, uiState.lastAppsScanned, uiState.lastThreatsFound)
                        } else {
                            stringResource(R.string.dashboard_card_app_scan_sub_empty)
                        },
                        icon = Icons.Outlined.Security,
                        accentColor = if (uiState.lastThreatsFound > 0) semantics.critical else semantics.healthy,
                        onClick = onOpenAppScan,
                    )
                    HorizontalDivider(color = semantics.hairline)
                    FeatureCard(
                        title = stringResource(R.string.dashboard_card_apk_check),
                        subtitle = stringResource(R.string.dashboard_card_apk_check_sub),
                        icon = Icons.Outlined.FileOpen,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenApkInspector,
                    )
                    HorizontalDivider(color = semantics.hairline)
                    FeatureCard(
                        title = stringResource(R.string.dashboard_card_cache),
                        subtitle = stringResource(R.string.dashboard_card_cache_sub),
                        icon = Icons.Outlined.CleaningServices,
                        accentColor = semantics.info,
                        onClick = onOpenCacheCleaner,
                    )
                    HorizontalDivider(color = semantics.hairline)
                    FeatureCard(
                        title = stringResource(R.string.dashboard_card_junk),
                        subtitle = if (uiState.lastScanTimestamp != null) {
                            stringResource(R.string.dashboard_card_junk_sub, formatBytes(context, uiState.lastJunkBytesFound))
                        } else {
                            stringResource(R.string.dashboard_card_junk_sub_empty)
                        },
                        icon = Icons.Outlined.DeleteSweep,
                        accentColor = semantics.healthy,
                        onClick = onOpenJunkCleaner,
                    )
                    HorizontalDivider(color = semantics.hairline)
                    FeatureCard(
                        title = stringResource(R.string.dashboard_card_auditor),
                        subtitle = stringResource(R.string.dashboard_card_auditor_sub),
                        icon = Icons.Outlined.AdminPanelSettings,
                        accentColor = semantics.attention,
                        onClick = onOpenPermissionAuditor,
                    )
                    HorizontalDivider(color = semantics.hairline)
                    FeatureCard(
                        title = stringResource(R.string.dashboard_card_dormant),
                        subtitle = stringResource(R.string.dashboard_card_dormant_sub),
                        icon = Icons.Outlined.HourglassEmpty,
                        accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = onOpenDormantApps,
                    )
                    HorizontalDivider(color = semantics.hairline)
                    FeatureCard(
                        title = stringResource(R.string.dashboard_card_history),
                        subtitle = if (uiState.historyCount > 0) {
                            pluralStringResource(R.plurals.dashboard_card_history_sub, uiState.historyCount, uiState.historyCount)
                        } else {
                            stringResource(R.string.dashboard_card_history_sub_empty)
                        },
                        icon = Icons.Outlined.History,
                        accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = onOpenHistory,
                    )
                }
            }
        }
    }
}
