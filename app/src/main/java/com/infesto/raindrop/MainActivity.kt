package com.infesto.raindrop

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlin.time.Duration.Companion.milliseconds

class MainActivity : ComponentActivity() {
    // Flow to handle Home button presses when the activity is already running
    private val homeButtonPressedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    // Flow to handle when the activity returns to the foreground
    private val activityResumedFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    // Flag to track if the activity was just started from the background.
    // This helps us distinguish between "returning home" and "toggling search while already home".
    private var wasJustStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        // Ensure the window itself remains transparent to show the wallpaper
        window.setBackgroundDrawableResource(android.R.color.transparent)
        
        // Disable contrast enforcement to allow full transparency over wallpaper
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme()
            ) {
                AppListScreen(homeButtonPressedFlow, activityResumedFlow)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Activity is being started or restarted from the background
        wasJustStarted = true
    }

    override fun onResume() {
        super.onResume()
        // Activity is now in the foreground and ready for interaction.
        // We reset the flag here because onNewIntent is delivered before onResume when returning home.
        wasJustStarted = false
        activityResumedFlow.tryEmit(Unit)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        
        // Detect if the intent was triggered by the Home button
        if (intent.hasCategory(Intent.CATEGORY_HOME) && !wasJustStarted) {
            // If wasJustStarted is true, it means the Home button was used to return to the launcher
            // from another app. If it's false, the user was already on the Home screen.
            homeButtonPressedFlow.tryEmit(Unit)
        }
    }
}

@Composable
fun AppListScreen(homeButtonPressedFlow: SharedFlow<Unit>, activityResumedFlow: SharedFlow<Unit>) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    
    // State for the full list of apps and the current filtered view
    var allApps by remember { mutableStateOf(listOf<AppInfo>()) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    
    // UI state for search visibility and default launcher check
    var isSearchVisible by rememberSaveable { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    var showDefaultLauncherDialog by rememberSaveable { mutableStateOf(false) }

    // Filter apps based on search query whenever the query or the app list changes
    val filteredApps = remember(allApps, searchQuery) {
        if (searchQuery.isEmpty()) {
            allApps
        } else {
            allApps.filter { it.label.contains(searchQuery, ignoreCase = true) }
        }
    }

    // Load installed apps when the screen is first created
    LaunchedEffect(Unit) {
        allApps = getInstalledApps(context)
        // Check if we are the default launcher and prompt if not
        if (!isDefaultLauncher(context)) {
            showDefaultLauncherDialog = true
        }
    }

    // Handle home button toggling search
    LaunchedEffect(homeButtonPressedFlow) {
        homeButtonPressedFlow.collect {
            isSearchVisible = !isSearchVisible
            if (!isSearchVisible) {
                // Clear search and hide keyboard when manually closing
                searchQuery = ""
                keyboardController?.hide()
            }
        }
    }

    // Manage keyboard and focus when search becomes visible
    LaunchedEffect(isSearchVisible) {
        if (isSearchVisible) {
            delay(100.milliseconds)
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    // Re-show keyboard if returning to the app while search was already open
    LaunchedEffect(activityResumedFlow) {
        activityResumedFlow.collect {
            if (isSearchVisible) {
                delay(100.milliseconds)
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    // Dialog to guide user to set this app as the default launcher
    if (showDefaultLauncherDialog) {
        AlertDialog(
            onDismissRequest = { showDefaultLauncherDialog = false },
            title = { Text("Set as Default Launcher") },
            text = { Text("Raindrop Launcher is not currently set as your default home app. Would you like to set it now?") },
            confirmButton = {
                TextButton(onClick = {
                    showDefaultLauncherDialog = false
                    try {
                        context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                    } catch (_: Exception) {
                        val intent = Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_HOME)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    }
                }) {
                    Text("Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDefaultLauncherDialog = false }) {
                    Text("Later")
                }
            }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        val innerPadding = WindowInsets.systemBars.asPaddingValues()
        val topFade = 0.1f
        val bottomFade = 0.1f
        
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            topFade to Color.Black,
                            1f - bottomFade to Color.Black,
                            1f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + (if (isSearchVisible) 60.dp else 0.dp),
                bottom = innerPadding.calculateBottomPadding() + 16.dp
            )
        ) {
            items(filteredApps) { app ->
                AppItem(app = app) {
                    val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                    if (intent != null) {
                        context.startActivity(intent)
                    }
                }
            }
        }

        if (isSearchVisible) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = innerPadding.calculateTopPadding())
                    .focusRequester(focusRequester),
                placeholder = { Text("Search apps...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.Black.copy(alpha = 0.7f),
                    unfocusedContainerColor = Color.Black.copy(alpha = 0.5f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedPlaceholderColor = Color.Gray,
                    unfocusedPlaceholderColor = Color.Gray,
                    focusedLeadingIconColor = Color.White,
                    unfocusedLeadingIconColor = Color.White,
                    focusedTrailingIconColor = Color.White,
                    unfocusedTrailingIconColor = Color.White
                )
            )
        }
    }
}

@Composable
fun AppItem(app: AppInfo, onClick: () -> Unit) {
    // A single row in the app list showing an icon and a label
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        app.icon?.let { drawable ->
            // Convert drawable to bitmap and remember it to avoid re-conversion on every recomposition
            val bitmap = remember(drawable) { drawableToBitmap(drawable) }
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = app.label,
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

/**
 * Fetches all installed apps that have a launcher activity and sorts them by label.
 */
private fun getInstalledApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    val mainIntent = Intent(Intent.ACTION_MAIN, null)
    mainIntent.addCategory(Intent.CATEGORY_LAUNCHER)

    val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
    return resolveInfos.map {
        AppInfo(
            label = it.loadLabel(pm).toString(),
            packageName = it.activityInfo.packageName,
            icon = it.loadIcon(pm)
        )
    }.sortedBy { it.label.lowercase() }
}

/**
 * Converts a Drawable into a Bitmap for display in a Compose Image.
 */
private fun drawableToBitmap(drawable: Drawable): Bitmap {
    if (drawable is BitmapDrawable) {
        return drawable.bitmap
    }
    val bitmap = createBitmap(
        drawable.intrinsicWidth.coerceAtLeast(1),
        drawable.intrinsicHeight.coerceAtLeast(1),
        Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}

/**
 * Checks if this application is currently set as the default home app.
 */
private fun isDefaultLauncher(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_HOME)
    }
    val resolveInfo = context.packageManager.resolveActivity(intent, 0)
    return resolveInfo?.activityInfo?.packageName == context.packageName
}
