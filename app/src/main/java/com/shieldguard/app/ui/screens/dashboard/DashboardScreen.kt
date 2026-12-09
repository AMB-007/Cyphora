package com.shieldguard.app.ui.screens.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoFixHigh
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.shieldguard.app.ui.components.HealthGauge
import com.shieldguard.app.ui.components.ScanCTA
import com.shieldguard.app.ui.components.formatBytes
import com.shieldguard.app.ui.components.formatDateTime
import com.shieldguard.app.ui.theme.StatusPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    isWideScreen: Boolean,
    snackbarHostState: SnackbarHostState,
    onNavigateToAppScan: () -> Unit,
    onNavigateToOneClickCache: () -> Unit,
    onNavigateToJunkCleaner: () -> Unit,
    onNavigateToPermissionAuditor: () -> Unit,
    onNavigateToScanHistory: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val isDark = isSystemInDarkTheme()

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

    val statusText = when {
        state.score == null -> stringResource(R.string.dashboard_never_scanned)
        state.score!! >= 80 -> stringResource(R.string.dashboard_status_healthy)
        state.score!! >= 50 -> stringResource(R.string.dashboard_status_attention)
        else -> stringResource(R.string.dashboard_status_critical)
    }
    val statusColor = when {
        state.score == null -> MaterialTheme.colorScheme.outline
        state.score!! >= 80 -> if (isDark) StatusPalette.HealthyGreenDark else StatusPalette.HealthyGreen
        state.score!! >= 50 -> if (isDark) StatusPalette.AttentionAmberDark else StatusPalette.AttentionAmber
        else -> if (isDark) StatusPalette.CriticalRedDark else StatusPalette.CriticalRed
    }

    val columns = if (isWideScreen) 2 else 1

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Horizontal Hero Security Banner + Smart Scan CTA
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
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        HealthGauge(
                            score = state.score,
                            diameter = 132.dp,
                            compact = true,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = statusColor.copy(alpha = 0.15f),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = state.lastScanTimestamp?.let { ts ->
                                    stringResource(
                                        R.string.dashboard_last_scan_prefix,
                                        formatDateTime(context, ts),
                                    )
                                } ?: stringResource(R.string.dashboard_empty_banner_title),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            state.healthScoreBreakdown?.let { breakdown ->
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (breakdown.threatPenalty > 0) {
                                        Text(
                                            text = stringResource(
                                                R.string.dashboard_penalty_threats,
                                                breakdown.threatPenalty,
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                    if (breakdown.junkPenalty > 0) {
                                        Text(
                                            text = stringResource(
                                                R.string.dashboard_penalty_junk,
                                                breakdown.junkPenalty,
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                    if (breakdown.stalenessPenalty > 0) {
                                        Text(
                                            text = stringResource(
                                                R.string.dashboard_penalty_stale,
                                                breakdown.stalenessPenalty,
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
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
                                        MaterialTheme.colorScheme.tertiary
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

        // Structured Spotlight Action Deck
        item {
            SpotlightActionRow(
                title = stringResource(R.string.dashboard_card_cache),
                subtitle = stringResource(R.string.dashboard_card_cache_sub),
                icon = Icons.Rounded.AutoFixHigh,
                accentColor = MaterialTheme.colorScheme.secondary,
                onClick = onNavigateToOneClickCache,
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
            SpotlightActionRow(
                title = stringResource(R.string.dashboard_card_junk),
                subtitle = junkSub,
                icon = Icons.Rounded.CleaningServices,
                accentColor = MaterialTheme.colorScheme.tertiary,
                onClick = onNavigateToJunkCleaner,
            )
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
            SpotlightActionRow(
                title = stringResource(R.string.dashboard_card_app_scan),
                subtitle = appSub,
                icon = Icons.Rounded.Security,
                accentColor = MaterialTheme.colorScheme.primary,
                onClick = onNavigateToAppScan,
            )
        }

        item {
            SpotlightActionRow(
                title = stringResource(R.string.dashboard_card_auditor),
                subtitle = stringResource(R.string.dashboard_card_auditor_sub),
                icon = Icons.Rounded.AdminPanelSettings,
                accentColor = MaterialTheme.colorScheme.secondary,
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
            SpotlightActionRow(
                title = stringResource(R.string.dashboard_card_history),
                subtitle = historySub,
                icon = Icons.Rounded.History,
                accentColor = MaterialTheme.colorScheme.primary,
                onClick = onNavigateToScanHistory,
            )
        }
    }
}

@Composable
private fun SpotlightActionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
) {
    OutlinedCard(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accentColor.copy(alpha = 0.14f),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
