package com.shieldguard.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.shieldguard.app.R
import com.shieldguard.app.ui.screens.appscan.AppScanScreen
import com.shieldguard.app.ui.screens.auditor.PermissionAuditorScreen
import com.shieldguard.app.ui.screens.cache.AppCacheScreen
import com.shieldguard.app.ui.screens.dashboard.DashboardScreen
import com.shieldguard.app.ui.screens.history.ScanHistoryScreen
import com.shieldguard.app.ui.screens.junk.JunkCleanerScreen
import com.shieldguard.app.ui.screens.settings.SettingsScreen

enum class CyphoraRoute(
    val route: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val navLabelRes: Int? = null,
    val icon: ImageVector? = null,
) {
    Dashboard(
        route = "dashboard",
        titleRes = R.string.dashboard_title,
        navLabelRes = R.string.nav_dashboard,
        icon = Icons.Rounded.Shield,
    ),
    AppScan(
        route = "app_scan",
        titleRes = R.string.app_scan_title,
        navLabelRes = R.string.nav_app_scan,
        icon = Icons.Rounded.Security,
    ),
    JunkCleaner(
        route = "junk_cleaner",
        titleRes = R.string.junk_title,
        navLabelRes = R.string.nav_junk_cleaner,
        icon = Icons.Rounded.CleaningServices,
    ),
    PermissionAuditor(
        route = "permission_auditor",
        titleRes = R.string.auditor_title,
        navLabelRes = R.string.nav_permission_auditor,
        icon = Icons.Rounded.AdminPanelSettings,
    ),
    Settings(
        route = "settings",
        titleRes = R.string.settings_title,
        navLabelRes = R.string.nav_settings,
        icon = Icons.Rounded.Settings,
    ),
    AppCache(
        route = "app_cache",
        titleRes = R.string.cache_title,
    ),
    ScanHistory(
        route = "scan_history",
        titleRes = R.string.history_title,
    ),
}

private val TopLevelRoutes = listOf(
    CyphoraRoute.Dashboard,
    CyphoraRoute.AppScan,
    CyphoraRoute.JunkCleaner,
    CyphoraRoute.PermissionAuditor,
    CyphoraRoute.Settings,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CyphoraAppRoot() {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = CyphoraRoute.entries.firstOrNull { it.route == currentDestination?.route }
        ?: CyphoraRoute.Dashboard
    val isTopLevel = currentRoute in TopLevelRoutes

    fun navigateTopLevel(target: CyphoraRoute) {
        navController.navigate(target.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                        title = {
                            if (currentRoute == CyphoraRoute.Dashboard) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shield,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(6.dp),
                                        )
                                    }
                                    Text(
                                        text = stringResource(currentRoute.titleRes),
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(currentRoute.titleRes),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        },
                        navigationIcon = {
                            if (!isTopLevel) {
                                IconButton(onClick = { navController.popBackStack() }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(R.string.nav_back),
                                    )
                                }
                            }
                        },
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                }
            },
            bottomBar = {
                if (!isWideScreen && isTopLevel) {
                    Column {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            TopLevelRoutes.forEach { dest ->
                                val selected = currentDestination?.hierarchy?.any {
                                    it.route == dest.route
                                } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(dest) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    icon = {
                                        dest.icon?.let { Icon(imageVector = it, contentDescription = null) }
                                    },
                                    label = {
                                        dest.navLabelRes?.let { Text(text = stringResource(it)) }
                                    },
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (isWideScreen && isTopLevel) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        TopLevelRoutes.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == dest.route
                            } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest) },
                                icon = {
                                    dest.icon?.let { Icon(imageVector = it, contentDescription = null) }
                                },
                                label = {
                                    dest.navLabelRes?.let { Text(text = stringResource(it)) }
                                },
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = CyphoraRoute.Dashboard.route,
                    modifier = Modifier.weight(1f),
                ) {
                    composable(CyphoraRoute.Dashboard.route) {
                        DashboardScreen(
                            isWideScreen = isWideScreen,
                            snackbarHostState = snackbarHostState,
                            onNavigateToAppScan = { navigateTopLevel(CyphoraRoute.AppScan) },
                            onNavigateToJunkCleaner = { navigateTopLevel(CyphoraRoute.JunkCleaner) },
                            onNavigateToPermissionAuditor = {
                                navigateTopLevel(CyphoraRoute.PermissionAuditor)
                            },
                            onNavigateToScanHistory = {
                                navController.navigate(CyphoraRoute.ScanHistory.route)
                            },
                        )
                    }
                    composable(CyphoraRoute.AppScan.route) {
                        AppScanScreen(snackbarHostState = snackbarHostState)
                    }
                    composable(CyphoraRoute.JunkCleaner.route) {
                        JunkCleanerScreen(
                            onOpenAppCacheInspector = {
                                navController.navigate(CyphoraRoute.AppCache.route)
                            },
                        )
                    }
                    composable(CyphoraRoute.PermissionAuditor.route) {
                        PermissionAuditorScreen()
                    }
                    composable(CyphoraRoute.Settings.route) {
                        SettingsScreen(snackbarHostState = snackbarHostState)
                    }
                    composable(CyphoraRoute.AppCache.route) {
                        AppCacheScreen()
                    }
                    composable(CyphoraRoute.ScanHistory.route) {
                        ScanHistoryScreen()
                    }
                }
            }
        }
    }
}
