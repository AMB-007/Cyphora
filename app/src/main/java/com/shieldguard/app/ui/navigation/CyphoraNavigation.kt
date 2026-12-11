package com.shieldguard.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.shieldguard.app.ui.components.CyphoraBrandMark
import com.shieldguard.app.ui.screens.dashboard.DashboardScreen
import com.shieldguard.app.ui.screens.hubs.ControlHubScreen
import com.shieldguard.app.ui.screens.hubs.OptimizerHubScreen
import com.shieldguard.app.ui.screens.hubs.SecurityHubScreen
import com.shieldguard.app.ui.theme.LocalCyphoraColors

enum class CyphoraHub(
    val route: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val navLabelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    Overview(
        route = "overview",
        titleRes = R.string.dashboard_title,
        navLabelRes = R.string.nav_dashboard,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
    ),
    Security(
        route = "security",
        titleRes = R.string.hub_security_title,
        navLabelRes = R.string.nav_security,
        selectedIcon = Icons.Filled.Security,
        unselectedIcon = Icons.Outlined.Security,
    ),
    Storage(
        route = "storage",
        titleRes = R.string.hub_optimizer_title,
        navLabelRes = R.string.nav_optimizer,
        selectedIcon = Icons.Filled.SdStorage,
        unselectedIcon = Icons.Outlined.SdStorage,
    ),
    Settings(
        route = "settings",
        titleRes = R.string.hub_control_title,
        navLabelRes = R.string.nav_control,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
    ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CyphoraAppRoot(
    pendingApkUri: String? = null,
    onConsumePendingApkUri: () -> Unit = {},
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val semantics = LocalCyphoraColors.current

    val securityTab = rememberSaveable { mutableIntStateOf(0) }
    val storageTab = rememberSaveable { mutableIntStateOf(0) }
    val settingsTab = rememberSaveable { mutableIntStateOf(0) }

    val navigateToHub: (CyphoraHub) -> Unit = { hub ->
        navController.navigate(hub.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(pendingApkUri) {
        if (!pendingApkUri.isNullOrBlank()) {
            securityTab.intValue = 1
            navigateToHub(CyphoraHub.Security)
        }
    }

    val currentHub = CyphoraHub.entries.firstOrNull { hub ->
        currentDestination?.hierarchy?.any { it.route == hub.route } == true
    } ?: CyphoraHub.Overview

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground,
                        ),
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (currentHub == CyphoraHub.Overview) {
                                    CyphoraBrandMark(size = 26.dp)
                                }
                                Text(
                                    text = stringResource(currentHub.titleRes),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                )
                            }
                        },
                        actions = {
                            if (currentHub == CyphoraHub.Overview) {
                                Surface(
                                    modifier = Modifier.padding(end = 14.dp),
                                    shape = RoundedCornerShape(20.dp),
                                    color = semantics.healthy.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, semantics.healthy.copy(alpha = 0.28f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = semantics.healthy,
                                        )
                                        Text(
                                            text = stringResource(R.string.dashboard_offline_pill),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = semantics.healthy,
                                        )
                                    }
                                }
                            }
                        },
                    )
                    HorizontalDivider(color = semantics.hairline)
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    Column {
                        HorizontalDivider(color = semantics.hairline)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            modifier = Modifier.navigationBarsPadding(),
                        ) {
                            CyphoraHub.entries.forEach { hub ->
                                val selected = currentHub == hub
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToHub(hub) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) hub.selectedIcon else hub.unselectedIcon,
                                            contentDescription = null,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(hub.navLabelRes),
                                            maxLines = 1,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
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
                if (useNavRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        CyphoraHub.entries.forEach { hub ->
                            val selected = currentHub == hub
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToHub(hub) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) hub.selectedIcon else hub.unselectedIcon,
                                        contentDescription = null,
                                    )
                                },
                                label = { Text(text = stringResource(hub.navLabelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                ),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = CyphoraHub.Overview.route,
                    ) {
                        composable(CyphoraHub.Overview.route) {
                            DashboardScreen(
                                onOpenAppScan = {
                                    securityTab.intValue = 0
                                    navigateToHub(CyphoraHub.Security)
                                },
                                onOpenApkInspector = {
                                    securityTab.intValue = 1
                                    navigateToHub(CyphoraHub.Security)
                                },
                                onOpenPermissionAuditor = {
                                    securityTab.intValue = 2
                                    navigateToHub(CyphoraHub.Security)
                                },
                                onOpenDormantApps = {
                                    securityTab.intValue = 3
                                    navigateToHub(CyphoraHub.Security)
                                },
                                onOpenCacheCleaner = {
                                    storageTab.intValue = 0
                                    navigateToHub(CyphoraHub.Storage)
                                },
                                onOpenJunkCleaner = {
                                    storageTab.intValue = 1
                                    navigateToHub(CyphoraHub.Storage)
                                },
                                onOpenHistory = {
                                    settingsTab.intValue = 1
                                    navigateToHub(CyphoraHub.Settings)
                                },
                                snackbarHostState = snackbarHostState,
                            )
                        }

                        composable(CyphoraHub.Security.route) {
                            SecurityHubScreen(
                                selectedTab = securityTab.intValue,
                                onSelectTab = { securityTab.intValue = it },
                                pendingApkUri = pendingApkUri,
                                onConsumePendingApkUri = onConsumePendingApkUri,
                                snackbarHostState = snackbarHostState,
                            )
                        }

                        composable(CyphoraHub.Storage.route) {
                            OptimizerHubScreen(
                                selectedTab = storageTab.intValue,
                                onSelectTab = { storageTab.intValue = it },
                                snackbarHostState = snackbarHostState,
                            )
                        }

                        composable(CyphoraHub.Settings.route) {
                            ControlHubScreen(
                                selectedTab = settingsTab.intValue,
                                onSelectTab = { settingsTab.intValue = it },
                                snackbarHostState = snackbarHostState,
                            )
                        }
                    }
                }
            }
        }
    }
}
