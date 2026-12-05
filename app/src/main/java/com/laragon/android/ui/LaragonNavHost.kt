package com.laragon.android.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.laragon.android.ui.i18n.StringsCatalog
import com.laragon.android.ui.screens.DashboardScreen
import com.laragon.android.ui.screens.DatabaseScreen
import com.laragon.android.ui.screens.SettingsScreen
import com.laragon.android.ui.screens.SitesScreen
import com.laragon.android.ui.screens.ToolsScreen

private enum class LaragonRoute(val route: String, val icon: ImageVector) {
    DASHBOARD("dashboard", Icons.Outlined.Dashboard),
    SITES("sites", Icons.Outlined.Folder),
    DATABASE("database", Icons.Outlined.Storage),
    TOOLS("tools", Icons.Outlined.Build),
    SETTINGS("settings", Icons.Outlined.Settings)
}

@Composable
fun LaragonNavHost(
    vm: LaragonViewModel,
    onStartAllRequested: () -> Unit,
    onRequestPublicStorage: () -> Unit
) {
    val navController = rememberNavController()
    val settings by vm.settings.collectAsState()
    val strings = StringsCatalog.forLang(settings.language)
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.snackbar.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                LaragonRoute.entries.forEach { dest ->
                    val label = when (dest) {
                        LaragonRoute.DASHBOARD -> strings.navDashboard
                        LaragonRoute.SITES -> strings.navSites
                        LaragonRoute.DATABASE -> strings.navDatabase
                        LaragonRoute.TOOLS -> strings.navTools
                        LaragonRoute.SETTINGS -> strings.navSettings
                    }
                    NavigationBarItem(
                        selected = currentRoute == dest.route,
                        onClick = { navigateTab(dest.route) },
                        icon = { Icon(dest.icon, contentDescription = label) },
                        label = { Text(label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = LaragonRoute.DASHBOARD.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(LaragonRoute.DASHBOARD.route) {
                DashboardScreen(
                    vm = vm,
                    strings = strings,
                    onStartAllRequested = onStartAllRequested,
                    onRequestPublicStorage = onRequestPublicStorage,
                    onNavigateToWebRoot = {
                        vm.requestSitesSubTab(1)
                        navigateTab(LaragonRoute.SITES.route)
                    },
                    onNavigateToDatabase = {
                        navigateTab(LaragonRoute.DATABASE.route)
                    },
                    onNavigateToTerminal = {
                        vm.requestToolsSubTab(0)
                        navigateTab(LaragonRoute.TOOLS.route)
                    }
                )
            }
            composable(LaragonRoute.SITES.route) {
                SitesScreen(vm = vm, strings = strings)
            }
            composable(LaragonRoute.DATABASE.route) {
                DatabaseScreen(vm = vm, strings = strings)
            }
            composable(LaragonRoute.TOOLS.route) {
                ToolsScreen(vm = vm, strings = strings)
            }
            composable(LaragonRoute.SETTINGS.route) {
                SettingsScreen(
                    vm = vm,
                    strings = strings,
                    onRequestPublicStorage = onRequestPublicStorage
                )
            }
        }
    }
}
