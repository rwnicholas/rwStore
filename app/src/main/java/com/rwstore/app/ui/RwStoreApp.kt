package com.rwstore.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rwstore.app.ui.components.AppDetailsSheet
import com.rwstore.app.ui.screens.SettingsScreen
import com.rwstore.app.ui.screens.StoreScreen
import com.rwstore.app.ui.screens.UpdatesScreen

private enum class StoreTab(val title: String) {
    STORE("Store"),
    UPDATES("Updates"),
    SETTINGS("Settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RwStoreApp(viewModel: StoreViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by rememberSaveable { mutableStateOf(StoreTab.STORE) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val updateCount = state.updatesAvailable.size

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (activeTab) {
                            StoreTab.STORE -> "rwStore"
                            StoreTab.UPDATES -> "Updates"
                            StoreTab.SETTINGS -> "Settings"
                        },
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    if (activeTab != StoreTab.SETTINGS && state.settings.githubUsername.isNotBlank()) {
                        IconButton(
                            onClick = { viewModel.refreshCatalog() },
                            enabled = !state.isRefreshing
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh from GitHub"
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = activeTab == StoreTab.STORE,
                    onClick = { activeTab = StoreTab.STORE },
                    icon = { Icon(Icons.Default.Storefront, contentDescription = null) },
                    label = { Text("Store") }
                )
                NavigationBarItem(
                    selected = activeTab == StoreTab.UPDATES,
                    onClick = { activeTab = StoreTab.UPDATES },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (updateCount > 0) {
                                    Badge { Text(updateCount.toString()) }
                                }
                            }
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null)
                        }
                    },
                    label = { Text("Updates") }
                )
                NavigationBarItem(
                    selected = activeTab == StoreTab.SETTINGS,
                    onClick = { activeTab = StoreTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Settings") }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        when (activeTab) {
            StoreTab.STORE -> StoreScreen(
                state = state,
                onRefresh = viewModel::refreshCatalog,
                onSearchChange = viewModel::updateSearchQuery,
                onFilterChange = viewModel::updateFilter,
                onAppClick = viewModel::openAppDetails,
                onInstallOrUpdate = { fullName ->
                    state.apps.firstOrNull { it.app.repoFullName == fullName }?.let {
                        viewModel.downloadAndInstall(it.app)
                    }
                },
                onCancelDownload = viewModel::cancelDownload,
                onOpenApp = viewModel::launchApp,
                onQuickConnect = { user, token ->
                    viewModel.saveSettings(
                        username = user,
                        token = token,
                        includePrereleases = state.settings.includePrereleases,
                        includeForks = state.settings.includeForks
                    )
                },
                modifier = Modifier.padding(innerPadding)
            )

            StoreTab.UPDATES -> UpdatesScreen(
                state = state,
                onRefresh = viewModel::refreshCatalog,
                onAppClick = viewModel::openAppDetails,
                onUpdateApp = { fullName ->
                    state.apps.firstOrNull { it.app.repoFullName == fullName }?.let {
                        viewModel.downloadAndInstall(it.app)
                    }
                },
                onCancelDownload = viewModel::cancelDownload,
                onOpenApp = viewModel::launchApp,
                modifier = Modifier.padding(innerPadding)
            )

            StoreTab.SETTINGS -> SettingsScreen(
                state = state,
                onSaveSettings = viewModel::saveSettings,
                onClearCache = viewModel::clearApkCache,
                modifier = Modifier.padding(innerPadding)
            )
        }
    }

    state.selectedApp?.let { selected ->
        AppDetailsSheet(
            item = selected,
            onDismiss = viewModel::closeAppDetails,
            onInstallOrUpdate = { asset ->
                viewModel.downloadAndInstall(selected.app, asset)
            },
            onOpenApp = viewModel::launchApp,
            onUninstallApp = viewModel::uninstallApp
        )
    }

    if (state.showInstallPermissionDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissInstallPermissionDialog,
            title = { Text("Allow APK installs") },
            text = {
                Text("Android requires permission to install APKs from rwStore. Enable \"Allow from this source\" in Settings, then return to continue.")
            },
            confirmButton = {
                TextButton(onClick = viewModel::openInstallPermissionSettings) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissInstallPermissionDialog) {
                    Text("Cancel")
                }
            }
        )
    }
}
