package com.shieldguard.app.ui.screens.hubs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shieldguard.app.R
import com.shieldguard.app.ui.screens.appscan.AppScanScreen
import com.shieldguard.app.ui.screens.appscan.TrustedAppsScreen
import com.shieldguard.app.ui.screens.auditor.PermissionAuditorScreen
import com.shieldguard.app.ui.screens.cache.AppCacheScreen
import com.shieldguard.app.ui.screens.history.ScanHistoryScreen
import com.shieldguard.app.ui.screens.junk.JunkCleanerScreen
import com.shieldguard.app.ui.screens.settings.SettingsScreen

@Composable
fun SegmentedPillSwitcher(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(index) },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SecurityHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    snackbarHostState: SnackbarHostState,
) {
    val tabs = listOf(
        stringResource(R.string.hub_security_tab_scan),
        stringResource(R.string.hub_security_tab_auditor),
        stringResource(R.string.hub_security_tab_trusted),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        SegmentedPillSwitcher(
            tabs = tabs,
            selectedIndex = selectedTab.coerceIn(0, 2),
            onSelect = onSelectTab,
        )
        Box(modifier = Modifier.weight(1f)) {
            when (selectedTab.coerceIn(0, 2)) {
                0 -> AppScanScreen(snackbarHostState = snackbarHostState)
                1 -> PermissionAuditorScreen()
                else -> TrustedAppsScreen()
            }
        }
    }
}

@Composable
fun OptimizerHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
) {
    val tabs = listOf(
        stringResource(R.string.hub_optimizer_tab_cache),
        stringResource(R.string.hub_optimizer_tab_junk),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        SegmentedPillSwitcher(
            tabs = tabs,
            selectedIndex = selectedTab.coerceIn(0, 1),
            onSelect = onSelectTab,
        )
        Box(modifier = Modifier.weight(1f)) {
            when (selectedTab.coerceIn(0, 1)) {
                0 -> AppCacheScreen()
                else -> JunkCleanerScreen()
            }
        }
    }
}

@Composable
fun ControlHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    snackbarHostState: SnackbarHostState,
) {
    val tabs = listOf(
        stringResource(R.string.hub_control_tab_settings),
        stringResource(R.string.hub_control_tab_history),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        SegmentedPillSwitcher(
            tabs = tabs,
            selectedIndex = selectedTab.coerceIn(0, 1),
            onSelect = onSelectTab,
        )
        Box(modifier = Modifier.weight(1f)) {
            when (selectedTab.coerceIn(0, 1)) {
                0 -> SettingsScreen(snackbarHostState = snackbarHostState)
                else -> ScanHistoryScreen()
            }
        }
    }
}
