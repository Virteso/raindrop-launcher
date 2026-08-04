package com.infesto.raindrop.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.ui.components.AppList
import com.infesto.raindrop.ui.components.SearchBox
import com.infesto.raindrop.ui.popups.AppContextMenu
import com.infesto.raindrop.util.openAppSettings
import com.infesto.raindrop.util.uninstallApp
import com.infesto.raindrop.viewmodel.LauncherViewModel

@Composable
fun MainScreen(
    viewModel: LauncherViewModel,
    focusRequester: FocusRequester
) {
    val context = LocalContext.current
    val state by viewModel.currentState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val favoriteApps by viewModel.favoriteApps.collectAsStateWithLifecycle()
    val filteredSearchApps by viewModel.filteredSearchApps.collectAsStateWithLifecycle()
    val alphabeticalApps by viewModel.alphabeticalApps.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val hidden by viewModel.hidden.collectAsStateWithLifecycle()

    var selectedAppForMenu by remember { mutableStateOf<AppInfo?>(null) }
    val innerPadding = WindowInsets.systemBars.asPaddingValues()

    selectedAppForMenu?.let { app ->
        AppContextMenu(
            app = app,
            isFavorite = app.packageName in favorites,
            isHidden = app.packageName in hidden,
            onDismiss = { selectedAppForMenu = null },
            onSettings = { openAppSettings(context, app.packageName) },
            onUninstall = { uninstallApp(context, app.packageName) },
            onToggleFavorite = { viewModel.toggleFavorite(app.packageName) },
            onToggleHidden = { viewModel.toggleHidden(app.packageName) },
            onLauncherSettings = { viewModel.setLauncherState(LauncherState.SETTINGS) }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Crossfade(
            targetState = state,
            animationSpec = tween(durationMillis = 300),
            label = "ScreenTransition"
        ) { currentState ->
            when (currentState) {
                LauncherState.SEARCH -> {
                    AppList(
                        apps = filteredSearchApps,
                        innerPadding = innerPadding,
                        showHeaders = false,
                        isSearchActive = true,
                        onAppClick = { app ->
                            val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                            if (intent != null) context.startActivity(intent)
                        },
                        onAppLongClick = { selectedAppForMenu = it }
                    )
                }
                LauncherState.ALL_APPS -> {
                    AppList(
                        apps = alphabeticalApps,
                        innerPadding = innerPadding,
                        showHeaders = true,
                        isSearchActive = false,
                        onAppClick = { app ->
                            val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                            if (intent != null) context.startActivity(intent)
                        },
                        onAppLongClick = { selectedAppForMenu = it }
                    )
                }
                LauncherState.MAIN -> {
                    AppList(
                        apps = favoriteApps,
                        innerPadding = innerPadding,
                        showHeaders = false,
                        isSearchActive = false,
                        onAppClick = { app ->
                            val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                            if (intent != null) context.startActivity(intent)
                        },
                        onAppLongClick = { selectedAppForMenu = it },
                        footer = {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                TextButton(onClick = { viewModel.setLauncherState(LauncherState.ALL_APPS) }) {
                                    Text("Show All Apps")
                                }
                            }
                        }
                    )
                }
                else -> {}
            }
        }

        SearchBox(
            query = searchQuery,
            onQueryChange = { viewModel.setSearchQuery(it) },
            focusRequester = focusRequester,
            innerPadding = innerPadding,
            isVisible = state == LauncherState.SEARCH
        )
    }
}
