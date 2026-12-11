package com.shieldguard.app.ui.screens.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
        // 1. Vault Health & Smart Scan Hero Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantics.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HealthGauge(
                            score = uiState.score,
                            diameter = 118.dp,
                            strokeWidth = 9.dp,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.dashboard_score_label),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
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
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusChip(
                            label = if (uiState.realTimeProtectionEnabled) {
                                stringResource(R.string.dashboard_shield_on)
                            } else {
                                stringResource(R.string.dashboard_shield_off)
                            },
                            active = uiState.realTimeProtectionEnabled,
                            activeColor = semantics.healthy,
                            modifier = Modifier.weight(1f),
                        )
                        val scheduleLabel = if (uiState.scheduledScanEnabled) {
                            val cadence = when (uiState.scheduledInterval) {
                                ScheduledScanInterval.HOURS_12 -> "12h"
                                ScheduledScanInterval.HOURS_24 -> "24h"
                                ScheduledScanInterval.WEEKLY -> "7d"
                            }
                            stringResource(R.string.dashboard_schedule_on, cadence)
                        } else {
                            stringResource(R.string.dashboard_schedule_off)
                        }
                        StatusChip(
                            label = scheduleLabel,
                            active = uiState.scheduledScanEnabled,
                            activeColor = semantics.info,
                            modifier = Modifier.weight(1f),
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

        // 2. Segmented Internal Storage Summary Bar
        uiState.storageBreakdown?.takeIf { it.totalBytes > 0L }?.let { breakdown ->
            item {
                val totalF = breakdown.totalBytes.coerceAtLeast(1L).toFloat()
                val appsWeight = if (breakdown.hasUsageBreakdown) {
                    (breakdown.appsAndDataBytes / totalF).coerceAtLeast(0f)
                } else {
                    (breakdown.usedBytes / totalF).coerceAtLeast(0f)
                }
                val cachesWeight = if (breakdown.hasUsageBreakdown) {
                    (breakdown.appCachesBytes / totalF).coerceAtLeast(0f)
                } else {
                    0f
                }
                val otherWeight = if (breakdown.hasUsageBreakdown) {
                    ((breakdown.mediaAndOtherBytes + breakdown.reclaimableJunkBytes) / totalF).coerceAtLeast(0f)
                } else {
                    0f
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantics.hairline),
                    onClick = onOpenCacheCleaner,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.dashboard_storage_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(semantics.chartFree),
                        ) {
                            if (appsWeight > 0.005f) {
                                Box(
                                    modifier = Modifier
                                        .weight(appsWeight)
                                        .height(8.dp)
                                        .background(semantics.chartApps),
                                )
                            }
                            if (cachesWeight > 0.005f) {
                                Box(
                                    modifier = Modifier
                                        .weight(cachesWeight)
                                        .height(8.dp)
                                        .background(semantics.chartCaches),
                                )
                            }
                            if (otherWeight > 0.005f) {
                                Box(
                                    modifier = Modifier
                                        .weight(otherWeight)
                                        .height(8.dp)
                                        .background(semantics.chartMedia),
                                )
                            }
                            val freeWeight = (1f - appsWeight - cachesWeight - otherWeight).coerceAtLeast(0.01f)
                            Spacer(modifier = Modifier.weight(freeWeight))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (breakdown.hasUsageBreakdown) {
                                    stringResource(
                                        R.string.dashboard_storage_caches_hint,
                                        formatBytes(context, breakdown.appCachesBytes),
                                    )
                                } else {
                                    stringResource(
                                        R.string.dashboard_storage_free_hint,
                                        formatBytes(context, breakdown.freeBytes),
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (breakdown.hasUsageBreakdown && breakdown.appCachesBytes > 0L) {
                                    semantics.attention
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                text = stringResource(R.string.dashboard_open_storage),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        // 3. 2x2 Quick Action Tiles for Core Tasks
        item {
            Text(
                text = stringResource(R.string.dashboard_quick_actions),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickActionTile(
                        title = stringResource(R.string.dashboard_card_app_scan),
                        subtitle = if (uiState.lastScanTimestamp != null) {
                            stringResource(R.string.dashboard_card_app_scan_sub, uiState.lastAppsScanned, uiState.lastThreatsFound)
                        } else {
                            stringResource(R.string.dashboard_card_app_scan_sub_empty)
                        },
                        icon = Icons.Outlined.Security,
                        accent = if (uiState.lastThreatsFound > 0) semantics.critical else semantics.healthy,
                        onClick = onOpenAppScan,
                        modifier = Modifier.weight(1f),
                    )
                    QuickActionTile(
                        title = stringResource(R.string.dashboard_card_cache),
                        subtitle = uiState.storageBreakdown?.takeIf { it.hasUsageBreakdown }?.let {
                            stringResource(R.string.dashboard_storage_caches_hint, formatBytes(context, it.appCachesBytes))
                        } ?: stringResource(R.string.dashboard_card_cache_sub),
                        icon = Icons.Outlined.CleaningServices,
                        accent = semantics.attention,
                        onClick = onOpenCacheCleaner,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickActionTile(
                        title = stringResource(R.string.dashboard_card_junk),
                        subtitle = if (uiState.lastScanTimestamp != null) {
                            stringResource(R.string.dashboard_card_junk_sub, formatBytes(context, uiState.lastJunkBytesFound))
                        } else {
                            stringResource(R.string.dashboard_card_junk_sub_empty)
                        },
                        icon = Icons.Outlined.DeleteSweep,
                        accent = semantics.healthy,
                        onClick = onOpenJunkCleaner,
                        modifier = Modifier.weight(1f),
                    )
                    QuickActionTile(
                        title = stringResource(R.string.dashboard_card_apk_check),
                        subtitle = stringResource(R.string.dashboard_card_apk_check_sub),
                        icon = Icons.Outlined.FileOpen,
                        accent = semantics.info,
                        onClick = onOpenApkInspector,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 4. Privacy & Audit Utilities
        item {
            Text(
                text = stringResource(R.string.dashboard_utilities_section),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantics.hairline),
            ) {
                Column {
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
                        accentColor = semantics.info,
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

@Composable
private fun StatusChip(
    label: String,
    active: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (active) activeColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (active) activeColor.copy(alpha = 0.28f) else LocalCyphoraColors.current.hairline,
        ),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = if (active) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LocalCyphoraColors.current.hairline),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.14f),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
