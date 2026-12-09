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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.shieldguard.app.ui.screens.dashboard.DashboardScreen
import com.shieldguard.app.ui.screens.hubs.ControlHubScreen
import com.shieldguard.app.ui.screens.hubs.OptimizerHubScreen
import com.shieldguard.app.ui.screens.hubs.SecurityHubScreen

enum class CyphoraHub(
    val route: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val navLabelRes: Int,
    val icon: ImageVector,
) {
    Shield(
        route = "shield",
        titleRes = R.string.dashboard_title,
        navLabelRes = R.string.nav_dashboard,
        icon = Icons.Rounded.Shield,
    ),
    Security(
        route = "security",
        titleRes = R.string.hub_security_title,
        navLabelRes = R.string.nav_security,
        icon = Icons.Rounded.Security,
    ),
    Optimizer(
        route = "optimizer",
        titleRes = R.string.hub_optimizer_title,
        navLabelRes = R.string.nav_optimizer,
        icon = Icons.Rounded.AutoFixHigh,
    ),
    Control(
        route = "control",
        titleRes = R.string.hub_control_title,
        navLabelRes = R.string.nav_control,
        icon = Icons.Rounded.Tune,
    ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CyphoraAppRoot() {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentHub = CyphoraHub.entries.firstOrNull { it.route == currentDestination?.route }
        ?: CyphoraHub.Shield

    var securityTab by rememberSaveable { mutableIntStateOf(0) }
    var optimizerTab by rememberSaveable { mutableIntStateOf(0) }
    var controlTab by rememberSaveable { mutableIntStateOf(0) }

    fun navigateToHub(hub: CyphoraHub) {
        navController.navigate(hub.route) {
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
                                        imageVector = currentHub.icon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(6.dp),
                                    )
                                }
                                Text(
                                    text = stringResource(currentHub.titleRes),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        },
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                }
            },
            bottomBar = {
                if (!isWideScreen) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            tonalElevation = 6.dp,
                            shadowElevation = 8.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                windowInsets = WindowInsets(0, 0, 0, 0),
                            ) {
                                CyphoraHub.entries.forEach { hub ->
                                    val selected = currentDestination?.hierarchy?.any {
                                        it.route == hub.route
                                    } == true
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToHub(hub) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                        icon = {
                                            Icon(imageVector = hub.icon, contentDescription = null)
                                        },
                                        label = {
                                            Text(text = stringResource(hub.navLabelRes))
                                        },
                                    )
                                }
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
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        CyphoraHub.entries.forEach { hub ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == hub.route
                            } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToHub(hub) },
                                icon = {
                                    Icon(imageVector = hub.icon, contentDescription = null)
                                },
                                label = {
                                    Text(text = stringResource(hub.navLabelRes))
                                },
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = CyphoraHub.Shield.route,
                    modifier = Modifier.weight(1f),
                ) {
                    composable(CyphoraHub.Shield.route) {
                        DashboardScreen(
                            isWideScreen = isWideScreen,
                            snackbarHostState = snackbarHostState,
                            onNavigateToAppScan = {
                                securityTab = 0
                                navigateToHub(CyphoraHub.Security)
                            },
                            onNavigateToOneClickCache = {
                                optimizerTab = 0
                                navigateToHub(CyphoraHub.Optimizer)
                            },
                            onNavigateToJunkCleaner = {
                                optimizerTab = 1
                                navigateToHub(CyphoraHub.Optimizer)
                            },
                            onNavigateToPermissionAuditor = {
                                securityTab = 1
                                navigateToHub(CyphoraHub.Security)
                            },
                            onNavigateToScanHistory = {
                                controlTab = 1
                                navigateToHub(CyphoraHub.Control)
                            },
                        )
                    }
                    composable(CyphoraHub.Security.route) {
                        SecurityHubScreen(
                            selectedTab = securityTab,
                            onSelectTab = { securityTab = it },
                            snackbarHostState = snackbarHostState,
                        )
                    }
                    composable(CyphoraHub.Optimizer.route) {
                        OptimizerHubScreen(
                            selectedTab = optimizerTab,
                            onSelectTab = { optimizerTab = it },
                        )
                    }
                    composable(CyphoraHub.Control.route) {
                        ControlHubScreen(
                            selectedTab = controlTab,
                            onSelectTab = { controlTab = it },
                            snackbarHostState = snackbarHostState,
                        )
                    }
                }
            }
        }
    }
}
