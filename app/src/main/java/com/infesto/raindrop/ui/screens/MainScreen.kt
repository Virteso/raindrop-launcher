package com.infesto.raindrop.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.ui.components.AppList
import com.infesto.raindrop.ui.components.FavoritesHome
import com.infesto.raindrop.ui.components.LetterHeaderHeight
import com.infesto.raindrop.ui.components.LocalListStyle
import com.infesto.raindrop.ui.components.SearchBox
import com.infesto.raindrop.ui.components.SETTINGS_MARK
import com.infesto.raindrop.ui.components.SideIndex
import com.infesto.raindrop.ui.components.listStartPadding
import com.infesto.raindrop.ui.components.SideIndexWidth
import com.infesto.raindrop.ui.components.headerIndices
import com.infesto.raindrop.ui.popups.AppContextMenu
import com.infesto.raindrop.ui.popups.FolderContextMenu
import com.infesto.raindrop.ui.popups.FolderDialog
import com.infesto.raindrop.ui.popups.NameDialog
import com.infesto.raindrop.ui.popups.FolderPickerDialog
import com.infesto.raindrop.ui.components.FavoritesPositionEdit
import com.infesto.raindrop.ui.popups.HomeAnchorRange
import com.infesto.raindrop.ui.popups.HomeSideInsetRange
import com.infesto.raindrop.ui.popups.HomeMenu
import com.infesto.raindrop.ui.theme.LocalLauncherColors
import com.infesto.raindrop.util.openAppSettings
import com.infesto.raindrop.util.uninstallApp
import com.infesto.raindrop.viewmodel.LauncherViewModel

/** Pending folder-name prompt: either creating a folder (optionally for an app) or renaming one. */
private sealed interface FolderNameRequest {
    data class Create(val packageName: String?, val hideFromList: Boolean) : FolderNameRequest
    data class Rename(val folderId: String, val currentName: String) : FolderNameRequest
}

/** Favorites position: [anchor] is a fraction of the screen height, [sideInset] is in dp. */
private data class HomePosition(val anchor: Float, val sideInset: Float)

/** First entry of the side index: jumps back to favorites (the home screen). */
internal const val FAVORITES_MARK = "★"

private fun launchApp(context: Context, app: AppInfo) {
    val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
    if (intent != null) context.startActivity(intent)
}

/**
 * One of the launcher's views (favorites, A-Z list, search), kept composed while hidden. Fades on
 * switch, or switches in the same frame when [instant].
 */
@Composable
private fun LauncherView(visible: Boolean, instant: Boolean, content: @Composable () -> Unit) {
    val target = if (visible) 1f else 0f
    val fade = remember { Animatable(target) }
    LaunchedEffect(visible) {
        if (instant) fade.snapTo(target) else fade.animateTo(target, tween(durationMillis = 300))
    }
    Box(
        Modifier
            .fillMaxSize()
            // The shown view on top, so it gets the touches
            .zIndex(if (visible) 2f else 0f)
            // The effect above starts a frame late, so an instant switch is applied here directly
            .graphicsLayer { alpha = if (instant) target else fade.value }
    ) { content() }
}

@Composable
fun MainScreen(
    viewModel: LauncherViewModel,
    focusRequester: FocusRequester
) {
    val context = LocalContext.current
    val state by viewModel.currentState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val allApps by viewModel.allApps.collectAsStateWithLifecycle()
    val favoriteItems by viewModel.favoriteItems.collectAsStateWithLifecycle()
    val filteredSearchApps by viewModel.filteredSearchApps.collectAsStateWithLifecycle()
    val alphabeticalItems by viewModel.alphabeticalItems.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val hidden by viewModel.hidden.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val savedAnchor by viewModel.homeAnchor.collectAsStateWithLifecycle()
    val savedSideInset by viewModel.homeSideInset.collectAsStateWithLifecycle()
    val showFavoriteLabels by viewModel.showFavoriteLabels.collectAsStateWithLifecycle()
    val showHomeIndex by viewModel.showHomeIndex.collectAsStateWithLifecycle()
    val showHomeClock by viewModel.showHomeClock.collectAsStateWithLifecycle()
    val showHomeMedia by viewModel.showHomeMedia.collectAsStateWithLifecycle()

    val searchItems = remember(filteredSearchApps) { filteredSearchApps.map { LauncherItem.App(it) } }
    val appsByPackage = remember(allApps) { allApps.associateBy { it.packageName } }
    // Every folder is in the A-Z list, so resolve folders from there to always get fresh contents
    val folderItemsById = remember(alphabeticalItems) {
        alphabeticalItems.filterIsInstance<LauncherItem.Folder>().associateBy { it.folder.id }
    }

    var selectedAppForMenu by remember { mutableStateOf<AppInfo?>(null) }
    var selectedFolderIdForMenu by remember { mutableStateOf<String?>(null) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var appForFolderPicker by remember { mutableStateOf<AppInfo?>(null) }
    var folderNameRequest by remember { mutableStateOf<FolderNameRequest?>(null) }
    var appToRename by remember { mutableStateOf<AppInfo?>(null) }
    var showHomeMenu by remember { mutableStateOf(false) }
    // Non-null while editing the favorites position: the unsaved draft
    var draftPosition by remember { mutableStateOf<HomePosition?>(null) }
    val savedPosition = HomePosition(savedAnchor, savedSideInset)
    val position = draftPosition ?: savedPosition
    val innerPadding = WindowInsets.systemBars.asPaddingValues()

    /**
     * Fraction of the screen height (from the top) where the first favorite starts, and where the
     * first app of a letter is placed when scrubbing.
     */
    val anchorFraction = position.anchor
    val mirrored = LocalListStyle.current.mirrored
    val listStartPadding = listStartPadding(position.sideInset)

    // Leaving the home screen (e.g. home button -> search) cancels position editing
    LaunchedEffect(state) { if (state != LauncherState.MAIN) draftPosition = null }
    // This screen stays composed (hidden) under the settings screens: close its popups when one opens
    LaunchedEffect(state.isLauncherView) {
        if (!state.isLauncherView) {
            showHomeMenu = false
            openFolderId = null
            selectedAppForMenu = null
            selectedFolderIdForMenu = null
            appForFolderPicker = null
            folderNameRequest = null
            appToRename = null
        }
    }
    BackHandler(enabled = draftPosition != null) { draftPosition = null }
    // Position editing requested from elsewhere (home screen settings)
    val editRequested by viewModel.homePositionEditRequested.collectAsStateWithLifecycle()
    LaunchedEffect(editRequested) {
        if (editRequested) {
            draftPosition = savedPosition
            viewModel.homePositionEditStarted()
        }
    }

    // Favorites (home) and the A-Z list are separate views; the side index switches between them
    val allAppsListState = rememberLazyListState()
    val letterGroups by viewModel.letterGroups.collectAsStateWithLifecycle()
    val letterHeaderIndices = remember(letterGroups) { headerIndices(letterGroups) }
    // Favorites, the letters, then the settings section at the end of the list
    val indexLetters = remember(letterGroups) {
        listOf(FAVORITES_MARK) + letterGroups.map { it.first } + SETTINGS_MARK
    }
    var scrubLetter by remember { mutableStateOf<String?>(null) }
    // Derived: only changes when scrubbing starts/ends, not per letter (no recomposition per letter)
    val isScrubbing by remember { derivedStateOf { scrubLetter != null } }
    // While scrubbing, the shown view follows the letter directly (same frame), not the view model
    // state, which arrives a frame later. Derived: only changes when crossing the favorites mark.
    val scrubView by remember {
        derivedStateOf {
            scrubLetter?.let { if (it == FAVORITES_MARK) LauncherState.MAIN else LauncherState.ALL_APPS }
        }
    }
    val shownState = scrubView ?: state
    var screenHeight by remember { mutableIntStateOf(0) }
    // Must match AppList's top content padding (non-search)
    val density = LocalDensity.current
    val listTopPaddingPx = with(density) { (innerPadding.calculateTopPadding() + 16.dp).roundToPx() }
    val anchorY = (screenHeight * anchorFraction).toInt()
    // Space above the first letter so that, unscrolled, its first app sits at the anchor too
    // (the same place scrubbing puts every letter's first app)
    val allAppsLeadingSpace = with(density) {
        val headerHeightPx = (LetterHeaderHeight * LocalListStyle.current.appScale).roundToPx()
        (anchorY - listTopPaddingPx - headerHeightPx).coerceAtLeast(0).toDp()
    }

    val onAppClick: (AppInfo) -> Unit = { launchApp(context, it) }
    val onAppLongClick: (AppInfo) -> Unit = { selectedAppForMenu = it }
    val onFolderClick: (LauncherItem.Folder) -> Unit = { openFolderId = it.folder.id }
    val onFolderLongClick: (LauncherItem.Folder) -> Unit = { selectedFolderIdForMenu = it.folder.id }

    if (showHomeMenu) {
        HomeMenu(
            onDismiss = { showHomeMenu = false },
            onEditPosition = { draftPosition = savedPosition },
            onHomeSettings = { viewModel.setLauncherState(LauncherState.HOME_SETTINGS) },
            onLauncherSettings = { viewModel.setLauncherState(LauncherState.SETTINGS) }
        )
    }

    openFolderId?.let { id ->
        val folder = folderItemsById[id]
        if (folder == null) {
            openFolderId = null
        } else {
            FolderDialog(
                folder = folder,
                onDismiss = { openFolderId = null },
                onAppClick = { app ->
                    openFolderId = null
                    launchApp(context, app)
                },
                onAppLongClick = onAppLongClick
            )
        }
    }

    selectedAppForMenu?.let { app ->
        val currentFolder = folders.firstOrNull { app.packageName in it.packageNames }
        AppContextMenu(
            app = app,
            isFavorite = app.packageName in favorites,
            isHidden = app.packageName in hidden,
            currentFolderName = currentFolder?.name,
            onDismiss = { selectedAppForMenu = null },
            onSettings = { openAppSettings(context, app.packageName) },
            onUninstall = { uninstallApp(context, app.packageName) },
            onToggleFavorite = { viewModel.toggleFavorite(app.packageName) },
            onToggleHidden = { viewModel.toggleHidden(app.packageName) },
            onAddToFolder = { appForFolderPicker = app },
            onRemoveFromFolder = { viewModel.removeFromFolder(app.packageName) },
            onRename = { appToRename = app },
            onLauncherSettings = { viewModel.setLauncherState(LauncherState.SETTINGS) }
        )
    }

    selectedFolderIdForMenu?.let { id ->
        val folder = folderItemsById[id]
        if (folder == null) {
            selectedFolderIdForMenu = null
        } else {
            FolderContextMenu(
                folder = folder,
                isFavorite = folder.key in favorites,
                onDismiss = { selectedFolderIdForMenu = null },
                onRename = { folderNameRequest = FolderNameRequest.Rename(id, folder.label) },
                onToggleFavorite = { viewModel.toggleFavorite(folder.key) },
                onDelete = { viewModel.deleteFolder(id) },
                onLauncherSettings = { viewModel.setLauncherState(LauncherState.SETTINGS) }
            )
        }
    }

    appForFolderPicker?.let { app ->
        FolderPickerDialog(
            app = app,
            folders = folders,
            appsByPackage = appsByPackage,
            isAppHidden = app.packageName in hidden,
            onDismiss = { appForFolderPicker = null },
            onFolderSelected = { folderId, hide ->
                appForFolderPicker = null
                viewModel.addToFolder(folderId, app.packageName, hide)
            },
            onNewFolder = { hide ->
                appForFolderPicker = null
                folderNameRequest = FolderNameRequest.Create(app.packageName, hide)
            }
        )
    }

    folderNameRequest?.let { request ->
        val isRename = request is FolderNameRequest.Rename
        NameDialog(
            title = if (isRename) "Rename folder" else "New folder",
            initialName = (request as? FolderNameRequest.Rename)?.currentName ?: "",
            confirmLabel = if (isRename) "Rename" else "Create",
            onDismiss = { folderNameRequest = null },
            onConfirm = { name ->
                folderNameRequest = null
                when (request) {
                    is FolderNameRequest.Create ->
                        viewModel.createFolder(name, request.packageName, request.hideFromList)
                    is FolderNameRequest.Rename -> viewModel.renameFolder(request.folderId, name)
                }
            }
        )
    }

    appToRename?.let { app ->
        NameDialog(
            title = "Rename app",
            initialName = app.label,
            confirmLabel = "Rename",
            onDismiss = { appToRename = null },
            onConfirm = { name ->
                appToRename = null
                viewModel.renameApp(app.packageName, name)
            },
            // Clearing the field restores the app's own name, shown as the hint
            placeholder = viewModel.originalLabel(app.packageName) ?: app.label,
            allowBlank = true
        )
    }

    Box(modifier = Modifier
        .fillMaxSize()
        .onSizeChanged { screenHeight = it.height }
    ) {
        // Optional black layer behind the app list and search results (fades with the views).
        // Applied before AppList's own modifiers, so it's full-screen and outside the edge fade.
        val listBackground = Modifier.background(LocalLauncherColors.current.listBackground)
        // Mirroring = laying the launcher views out right-to-left: alphabet on the left, icons on
        // the right. The search box and popups stay as they are.
        val layoutDirection = if (mirrored) LayoutDirection.Rtl else LocalLayoutDirection.current
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            // All views stay composed, only hidden: switching never has to build a view (the A-Z
            // list especially), so it shows in the same frame. Scrubbing switches instantly.
            Box(Modifier.fillMaxSize()) {
                LauncherView(visible = shownState == LauncherState.SEARCH, instant = isScrubbing) {
                    AppList(
                        items = searchItems,
                        innerPadding = innerPadding,
                        isSearchActive = true,
                        onAppClick = onAppClick,
                        onAppLongClick = onAppLongClick,
                        modifier = listBackground
                    )
                }
                LauncherView(visible = shownState == LauncherState.ALL_APPS, instant = isScrubbing) {
                    AppList(
                        items = alphabeticalItems,
                        groups = letterGroups,
                        innerPadding = innerPadding,
                        isSearchActive = false,
                        onAppClick = onAppClick,
                        onAppLongClick = onAppLongClick,
                        onFolderClick = onFolderClick,
                        onFolderLongClick = onFolderLongClick,
                        listState = allAppsListState,
                        // Lambda: read only while drawing, so scrubbing doesn't recompose this screen
                        activeLetter = { scrubLetter },
                        startPadding = listStartPadding,
                        endPadding = SideIndexWidth,
                        leadingSpace = allAppsLeadingSpace,
                        onLauncherSettings = { viewModel.setLauncherState(LauncherState.SETTINGS) },
                        onLauncherInfo = { openAppSettings(context, context.packageName) },
                        modifier = listBackground
                    )
                }
                LauncherView(visible = shownState == LauncherState.MAIN, instant = isScrubbing) {
                    FavoritesHome(
                        items = favoriteItems,
                        topFraction = anchorFraction,
                        startPadding = listStartPadding,
                        endPadding = SideIndexWidth,
                        onAppClick = onAppClick,
                        onAppLongClick = onAppLongClick,
                        onFolderClick = onFolderClick,
                        onFolderLongClick = onFolderLongClick,
                        onBackgroundLongPress = { if (draftPosition == null) showHomeMenu = true },
                        showLabels = showFavoriteLabels,
                        showClock = showHomeClock,
                        showMedia = showHomeMedia,
                        edit = draftPosition?.let { draft ->
                            FavoritesPositionEdit(
                                onMoveBy = { dx, dy ->
                                    val current = draftPosition ?: draft
                                    // The side inset grows away from the start edge, which is the
                                    // right edge when mirrored
                                    val sideDelta = with(density) { (if (mirrored) -dx else dx).toDp().value }
                                    draftPosition = HomePosition(
                                        anchor = (current.anchor + dy / screenHeight.coerceAtLeast(1))
                                            .coerceIn(HomeAnchorRange),
                                        sideInset = (current.sideInset + sideDelta).coerceIn(HomeSideInsetRange)
                                    )
                                },
                                onAccept = {
                                    viewModel.setHomePosition(draft.anchor, draft.sideInset)
                                    draftPosition = null
                                },
                                // The draft starts at the saved position, so moved == differs from it
                                onReset = if (draft != savedPosition) ({ draftPosition = savedPosition }) else null
                            )
                        }
                    )
                }
                // Below the shown view, above the hidden ones: touches the shown view doesn't take
                // stop here instead of reaching an invisible view (siblings don't share touches)
                Box(Modifier.fillMaxSize().zIndex(1f).pointerInput(Unit) {})
            }

            // Outside the views so a drag isn't interrupted when the index switches views
            if (draftPosition == null && (state == LauncherState.MAIN || state == LauncherState.ALL_APPS)) {
                SideIndex(
                    lettersVisible = showHomeIndex || state != LauncherState.MAIN,
                    letters = indexLetters,
                    // Starts on the favorites' top edge, leaving the area above free like on the home screen
                    top = with(density) { anchorY.toDp() },
                    bottom = innerPadding.calculateBottomPadding() + 16.dp,
                    onLetterSelected = { index ->
                        scrubLetter = indexLetters[index]
                        if (index == 0) {
                            if (state != LauncherState.MAIN) viewModel.setLauncherState(LauncherState.MAIN)
                        } else {
                            // Put the letter's (or settings section's) first entry (header + 1) at a fixed height. A negative offset
                            // moves it down; the list clamps at its start/end when it's too short.
                            allAppsListState.requestScrollToItem(
                                index = letterHeaderIndices[index - 1] + 1,
                                scrollOffset = listTopPaddingPx - anchorY
                            )
                            if (state != LauncherState.ALL_APPS) viewModel.setLauncherState(LauncherState.ALL_APPS)
                        }
                    },
                    onScrubEnd = { scrubLetter = null }
                )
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
