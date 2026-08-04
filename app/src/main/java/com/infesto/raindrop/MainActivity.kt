package com.infesto.raindrop

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

class MainActivity : ComponentActivity() {
    private val homeButtonPressedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val activityResumedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var wasJustStarted = false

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
        
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                AppListScreen(homeButtonPressedFlow, activityResumedFlow)
            }
        }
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
fun AppListScreen(homeButtonPressedFlow: SharedFlow<Unit>, activityResumedFlow: SharedFlow<Unit>) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    
    var allApps by remember { mutableStateOf(listOf<AppInfo>()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var isSearchVisible by rememberSaveable { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    var showDefaultLauncherDialog by rememberSaveable { mutableStateOf(false) }

    val filteredApps = remember(allApps, searchQuery) {
        if (searchQuery.isEmpty()) {
            emptyList()
        } else {
            allApps
                .filter { it.label.contains(searchQuery, ignoreCase = true) }
                .sortedWith(
                    compareByDescending<AppInfo> { it.label.startsWith(searchQuery, ignoreCase = true) }
                        .thenBy { it.label.lowercase() }
                )
                .take(5)
        }
    }

    LaunchedEffect(Unit) {
        allApps = getInstalledApps(context)
        if (!isDefaultLauncher(context)) {
            showDefaultLauncherDialog = true
        }
    }

    LaunchedEffect(homeButtonPressedFlow) {
        homeButtonPressedFlow.collect {
            isSearchVisible = !isSearchVisible
            if (!isSearchVisible) {
                searchQuery = ""
                keyboardController?.hide()
            }
        }
    }

    LaunchedEffect(activityResumedFlow) {
        activityResumedFlow.collect {
            if (isSearchVisible) {
                // Focus and keyboard are handled by SearchBox's internal LaunchedEffect(Unit)
                // but when returning to home, the SearchBox is already present.
                // We re-focus here to ensure the keyboard pops up on resume.
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    if (showDefaultLauncherDialog) {
        DefaultLauncherDialog(onDismiss = { showDefaultLauncherDialog = false })
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val innerPadding = WindowInsets.systemBars.asPaddingValues()
        
        // Crossfade between the normal grouped list and the search results
        Crossfade(
            targetState = isSearchVisible,
            animationSpec = tween(durationMillis = 300),
            label = "AppListFade"
        ) { searchActive ->
            if (searchActive) {
                // Search View: Only displays apps if there is an active query
                AppList(
                    apps = filteredApps,
                    innerPadding = innerPadding,
                    isSearchVisible = true,
                    isSearching = searchQuery.isNotEmpty(),
                    onAppClick = { app ->
                        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                        if (intent != null) {
                            context.startActivity(intent)
                        }
                    }
                )
            } else {
                // Normal View: Displays the full categorized app list
                AppList(
                    apps = allApps,
                    innerPadding = innerPadding,
                    isSearchVisible = false,
                    isSearching = false,
                    onAppClick = { app ->
                        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                        if (intent != null) {
                            context.startActivity(intent)
                        }
                    }
                )
            }
        }

        // Search box slides and fades in/out from the top
        AnimatedVisibility(
            visible = isSearchVisible,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
        ) {
            SearchBox(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                focusRequester = focusRequester,
                innerPadding = innerPadding
            )
        }
    }
}
