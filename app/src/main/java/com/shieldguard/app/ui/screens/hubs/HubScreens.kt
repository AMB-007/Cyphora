package com.shieldguard.app.ui.screens.hubs

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldguard.app.R
import com.shieldguard.app.ui.components.StorageBreakdownDonutCard
import com.shieldguard.app.ui.components.formatBytes
import com.shieldguard.app.ui.screens.appscan.AppScanScreen
import com.shieldguard.app.ui.screens.auditor.PermissionAuditorScreen
import com.shieldguard.app.ui.screens.cache.AppCacheScreen
import com.shieldguard.app.ui.screens.history.ScanHistoryScreen
import com.shieldguard.app.ui.screens.junk.JunkCleanerScreen
import com.shieldguard.app.ui.screens.optimizerextras.DuplicateFinderScreen
import com.shieldguard.app.ui.screens.optimizerextras.LargeFileExplorerScreen
import com.shieldguard.app.ui.screens.optimizerextras.MessengerCleanerScreen
import com.shieldguard.app.ui.screens.optimizerextras.OptimizerExtrasViewModel
import com.shieldguard.app.ui.screens.securityextras.DormantAppsScreen
import com.shieldguard.app.ui.screens.securityextras.PreInstallApkScreen
import com.shieldguard.app.ui.screens.settings.SettingsScreen
import com.shieldguard.app.ui.theme.LocalCyphoraColors

@Composable
fun SecurityHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    pendingApkUri: String?,
    onConsumePendingApkUri: () -> Unit,
    snackbarHostState: SnackbarHostState,
) {
    val tabTitles = listOf(
        stringResource(R.string.hub_security_tab_scan),
        stringResource(R.string.hub_security_tab_apk),
        stringResource(R.string.hub_security_tab_auditor),
        stringResource(R.string.hub_security_tab_dormant),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedTab.coerceIn(0, tabTitles.lastIndex),
            edgePadding = 16.dp,
            containerColor = MaterialTheme.colorScheme.background,
            divider = { HorizontalDivider(color = LocalCyphoraColors.current.hairline) },
        ) {
            tabTitles.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { onSelectTab(index) },
                    text = { Text(text = title, maxLines = 1) },
                )
            }
        }

        when (selectedTab) {
            0 -> AppScanScreen(snackbarHostState = snackbarHostState)
            1 -> PreInstallApkScreen(
                pendingApkUri = pendingApkUri,
                onConsumePendingApkUri = onConsumePendingApkUri,
            )
            2 -> PermissionAuditorScreen()
            else -> DormantAppsScreen()
        }
    }
}

@Composable
fun OptimizerHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    snackbarHostState: SnackbarHostState,
    extrasViewModel: OptimizerExtrasViewModel = hiltViewModel(),
) {
    val extrasState by extrasViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val semantics = LocalCyphoraColors.current
    var showDonutChart by rememberSaveable { mutableStateOf(false) }

    val tabTitles = listOf(
        stringResource(R.string.hub_optimizer_tab_cache),
        stringResource(R.string.hub_optimizer_tab_junk),
        stringResource(R.string.hub_optimizer_tab_duplicates),
        stringResource(R.string.hub_optimizer_tab_large),
        stringResource(R.string.hub_optimizer_tab_messenger),
    )

    Column(modifier = Modifier.fillMaxSize().animateContentSize()) {
        extrasState.storageBreakdown?.takeIf { it.totalBytes > 0L }?.let { breakdown ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showDonutChart = !showDonutChart }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.donut_capacity_header,
                        formatBytes(context, breakdown.usedBytes),
                        formatBytes(context, breakdown.totalBytes),
                    ),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (showDonutChart) R.string.storage_hide_chart else R.string.storage_view_chart,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(
                        imageVector = if (showDonutChart) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            AnimatedVisibility(visible = showDonutChart) {
                StorageBreakdownDonutCard(
                    breakdown = breakdown,
                    onGrantUsageAccess = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        }
                    },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                )
            }
            HorizontalDivider(color = semantics.hairline)
        }

        PrimaryScrollableTabRow(
            selectedTabIndex = selectedTab.coerceIn(0, tabTitles.lastIndex),
            edgePadding = 16.dp,
            containerColor = MaterialTheme.colorScheme.background,
            divider = { HorizontalDivider(color = semantics.hairline) },
        ) {
            tabTitles.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { onSelectTab(index) },
                    text = { Text(text = title, maxLines = 1) },
                )
            }
        }

        when (selectedTab) {
            0 -> AppCacheScreen()
            1 -> JunkCleanerScreen()
            2 -> DuplicateFinderScreen(
                snackbarHostState = snackbarHostState,
                viewModel = extrasViewModel,
            )
            3 -> LargeFileExplorerScreen(
                snackbarHostState = snackbarHostState,
                viewModel = extrasViewModel,
            )
            else -> MessengerCleanerScreen(
                snackbarHostState = snackbarHostState,
                viewModel = extrasViewModel,
            )
        }
    }
}

@Composable
fun ControlHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    snackbarHostState: SnackbarHostState,
) {
    val tabTitles = listOf(
        stringResource(R.string.hub_control_tab_settings),
        stringResource(R.string.hub_control_tab_history),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(
            selectedTabIndex = selectedTab.coerceIn(0, tabTitles.lastIndex),
            containerColor = MaterialTheme.colorScheme.background,
            divider = { HorizontalDivider(color = LocalCyphoraColors.current.hairline) },
        ) {
            tabTitles.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { onSelectTab(index) },
                    text = { Text(text = title) },
                )
            }
        }

        when (selectedTab) {
            0 -> SettingsScreen(snackbarHostState = snackbarHostState)
            else -> ScanHistoryScreen()
        }
    }
}
