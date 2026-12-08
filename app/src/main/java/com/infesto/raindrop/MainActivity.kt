package com.infesto.raindrop

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.view.WindowCompat
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.data.models.SystemBarIcons
import com.infesto.raindrop.ui.components.DefaultLauncherDialog
import com.infesto.raindrop.ui.components.LocalListStyle
import com.infesto.raindrop.ui.screens.AlphabetSettingsScreen
import com.infesto.raindrop.ui.screens.AppSettingsScreen
import com.infesto.raindrop.ui.screens.ClockSettingsScreen
import com.infesto.raindrop.ui.screens.ThemeSettingsScreen
import com.infesto.raindrop.ui.screens.HomeSettingsScreen
import com.infesto.raindrop.ui.screens.MainScreen
import com.infesto.raindrop.ui.screens.ManageFavoritesScreen
import com.infesto.raindrop.ui.screens.ManageHiddenScreen
import com.infesto.raindrop.ui.screens.SettingsScreen
import com.infesto.raindrop.ui.theme.LauncherTheme
import com.infesto.raindrop.util.isDefaultLauncher
import com.infesto.raindrop.viewmodel.LauncherViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

private const val HOME_SETTINGS_STATE_KEY = "home_settings"

class MainActivity : ComponentActivity() {
    private val homeButtonPressedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val activityResumedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var wasJustStarted = false
    /** Current system bar icon choice (dark icons or light), re-applied on resume. */
    private var darkSystemBarIcons = false

    /** Sets the status/navigation bar icon color (the bars themselves stay transparent). */
    private fun applySystemBarIcons() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = darkSystemBarIcons
            isAppearanceLightNavigationBars = darkSystemBarIcons
        }
    }
    
    private val viewModel: LauncherViewModel by viewModels()

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Refresh the app list in the ViewModel whenever a package is added, removed or changed
            viewModel.refreshApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawableResource(android.R.color.transparent)

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        // Register for package changes (install/uninstall/update)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, filter)
        
        setContent {
            val theme by viewModel.theme.collectAsStateWithLifecycle()
            val state by viewModel.currentState.collectAsStateWithLifecycle()
            val darkIcons = when (theme.systemBarIcons) {
                SystemBarIcons.DEVICE -> !isSystemInDarkTheme()
                SystemBarIcons.LIGHT -> true
                SystemBarIcons.DARK -> false
            }
            // Also re-applied on every view change, in case the system adjusted the icons meanwhile
            LaunchedEffect(darkIcons, state) {
                darkSystemBarIcons = darkIcons
                applySystemBarIcons()
            }
            LauncherTheme(theme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground
                ) {
                    LauncherApp(homeButtonPressedFlow, activityResumedFlow, viewModel)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(packageReceiver)
    }

    override fun onStart() {
        super.onStart()
        wasJustStarted = true
    }

    override fun onResume() {
        super.onResume()
        applySystemBarIcons()
        wasJustStarted = false
        activityResumedFlow.tryEmit(Unit)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) && !wasJustStarted) {
            homeButtonPressedFlow.tryEmit(Unit)
        }
    }
}

@Composable
fun LauncherApp(
    homeButtonPressedFlow: SharedFlow<Unit>,
    activityResumedFlow: SharedFlow<Unit>,
    viewModel: LauncherViewModel
) {
    val state by viewModel.currentState.collectAsStateWithLifecycle()
    val listStyle by viewModel.listStyle.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }
    var showDefaultLauncherDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!isDefaultLauncher(viewModel.getApplication())) {
            showDefaultLauncherDialog = true
        }
    }

    LaunchedEffect(homeButtonPressedFlow) {
        homeButtonPressedFlow.collect {
            viewModel.handleHomeButton()
        }
    }

    LaunchedEffect(activityResumedFlow) {
        activityResumedFlow.collect {
            if (state == LauncherState.SEARCH) {
                focusRequester.requestFocus()
            }
        }
    }

    // System back replaces on-screen back buttons. Screens that need their own back behaviour
    // (e.g. cancelling position editing) register a BackHandler later, which takes priority.
    BackHandler(enabled = state != LauncherState.MAIN) {
        viewModel.setLauncherState(
            when (state) {
                LauncherState.MANAGE_FAVORITES, LauncherState.MANAGE_HIDDEN, LauncherState.THEME_SETTINGS,
                LauncherState.ALPHABET_SETTINGS, LauncherState.APP_SETTINGS ->
                    LauncherState.SETTINGS
                LauncherState.CLOCK_SETTINGS -> viewModel.clockSettingsParent
                else -> LauncherState.MAIN
            }
        )
    }

    if (showDefaultLauncherDialog) {
        DefaultLauncherDialog(onDismiss = { showDefaultLauncherDialog = false })
    }

    // Keeps the home screen settings' unsaved changes while its clock settings are open; they're
    // dropped once both are left
    val savedStates = rememberSaveableStateHolder()
    LaunchedEffect(state) {
        if (state != LauncherState.HOME_SETTINGS && state != LauncherState.CLOCK_SETTINGS) {
            savedStates.removeState(HOME_SETTINGS_STATE_KEY)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // The launcher stays composed (only hidden) under the settings screens, so leaving settings
        // doesn't rebuild it, and the A-Z list keeps its scroll position
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (state.isLauncherView) 1f else 0f }) {
            // Only the launcher itself is styled; settings screens keep the default look
            CompositionLocalProvider(LocalListStyle provides listStyle) {
                MainScreen(
                    viewModel = viewModel,
                    focusRequester = focusRequester
                )
            }
        }
        // Keeps touches the settings screen doesn't take from reaching the hidden launcher
        // (siblings don't share touches)
        if (!state.isLauncherView) Box(Modifier.fillMaxSize().pointerInput(Unit) {})
        when (state) {
            LauncherState.SETTINGS -> SettingsScreen(viewModel = viewModel)
            LauncherState.HOME_SETTINGS -> savedStates.SaveableStateProvider(HOME_SETTINGS_STATE_KEY) {
                HomeSettingsScreen(viewModel = viewModel)
            }
            LauncherState.THEME_SETTINGS -> ThemeSettingsScreen(viewModel = viewModel)
            LauncherState.ALPHABET_SETTINGS -> AlphabetSettingsScreen(viewModel = viewModel)
            LauncherState.APP_SETTINGS -> AppSettingsScreen(viewModel = viewModel)
            LauncherState.CLOCK_SETTINGS -> ClockSettingsScreen(viewModel = viewModel)
            LauncherState.MANAGE_FAVORITES -> ManageFavoritesScreen(viewModel = viewModel)
            LauncherState.MANAGE_HIDDEN -> ManageHiddenScreen(viewModel = viewModel)
            LauncherState.MAIN, LauncherState.ALL_APPS, LauncherState.SEARCH -> {}
        }
    }
}
