package com.infesto.raindrop

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.ui.components.DefaultLauncherDialog
import com.infesto.raindrop.ui.screens.MainScreen
import com.infesto.raindrop.ui.screens.ManageFavoritesScreen
import com.infesto.raindrop.ui.screens.ManageHiddenScreen
import com.infesto.raindrop.ui.screens.SettingsScreen
import com.infesto.raindrop.util.isDefaultLauncher
import com.infesto.raindrop.viewmodel.LauncherViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

class MainActivity : ComponentActivity() {
    private val homeButtonPressedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val activityResumedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var wasJustStarted = false
    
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
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Transparent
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

    if (showDefaultLauncherDialog) {
        DefaultLauncherDialog(onDismiss = { showDefaultLauncherDialog = false })
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (state) {
            LauncherState.SETTINGS -> SettingsScreen(viewModel = viewModel)
            LauncherState.MANAGE_FAVORITES -> ManageFavoritesScreen(viewModel = viewModel)
            LauncherState.MANAGE_HIDDEN -> ManageHiddenScreen(viewModel = viewModel)
            else -> {
                MainScreen(
                    viewModel = viewModel,
                    focusRequester = focusRequester
                )
            }
        }
    }
}
