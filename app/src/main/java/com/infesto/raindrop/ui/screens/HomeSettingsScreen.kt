package com.infesto.raindrop.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.saveable.rememberSaveable
import com.infesto.raindrop.ui.components.LauncherIcons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.infesto.raindrop.util.hasMediaAccess
import com.infesto.raindrop.util.openMediaAccessSettings
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.ui.components.FavoritesHome
import com.infesto.raindrop.ui.components.LocalListStyle
import com.infesto.raindrop.ui.components.listStartPadding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.infesto.raindrop.ui.components.SETTINGS_MARK
import com.infesto.raindrop.ui.components.SideIndex
import com.infesto.raindrop.ui.components.SideIndexWidth
import com.infesto.raindrop.ui.components.groupByLetter
import com.infesto.raindrop.viewmodel.LauncherViewModel
import kotlin.math.roundToInt

@Composable
fun HomeSettingsScreen(viewModel: LauncherViewModel) {
    val savedAnchor by viewModel.homeAnchor.collectAsStateWithLifecycle()
    val savedSideInset by viewModel.homeSideInset.collectAsStateWithLifecycle()
    val listStyle by viewModel.listStyle.collectAsStateWithLifecycle()
    val savedShowLabels by viewModel.showFavoriteLabels.collectAsStateWithLifecycle()
    val savedShowIndex by viewModel.showHomeIndex.collectAsStateWithLifecycle()
    val savedShowClock by viewModel.showHomeClock.collectAsStateWithLifecycle()
    val savedShowMedia by viewModel.showHomeMedia.collectAsStateWithLifecycle()
    // Drafts: shown in the preview, only saved when accepted. The position is edited on the home screen itself.
    // Saveable so they survive a visit to the clock settings.
    var showLabels by rememberSaveable(savedShowLabels) { mutableStateOf(savedShowLabels) }
    var showIndex by rememberSaveable(savedShowIndex) { mutableStateOf(savedShowIndex) }
    var showClock by rememberSaveable(savedShowClock) { mutableStateOf(savedShowClock) }
    var showMedia by rememberSaveable(savedShowMedia) { mutableStateOf(savedShowMedia) }
    val changed = showLabels != savedShowLabels || showIndex != savedShowIndex || showClock != savedShowClock ||
        showMedia != savedShowMedia
    val context = LocalContext.current
    // Rechecked on return from the system settings, where access is granted
    var mediaAccess by remember { mutableStateOf(hasMediaAccess(context)) }
    LifecycleResumeEffect(Unit) {
        mediaAccess = hasMediaAccess(context)
        onPauseOrDispose {}
    }
    val favoriteItems by viewModel.favoriteItems.collectAsStateWithLifecycle()
    val alphabeticalItems by viewModel.alphabeticalItems.collectAsStateWithLifecycle()
    val indexLetters = remember(alphabeticalItems) {
        listOf(FAVORITES_MARK) + groupByLetter(alphabeticalItems) { it.label }.map { it.first } + SETTINGS_MARK
    }

    SettingsScaffold(
        title = "Home Screen",
        // Reset on the left (only once something changed), accept on the right.
        // System back leaves without saving.
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            ) {
                if (changed) {
                    FilledTonalIconButton(onClick = {
                        showLabels = savedShowLabels
                        showIndex = savedShowIndex
                        showClock = savedShowClock
                        showMedia = savedShowMedia
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset changes")
                    }
                }
                Spacer(Modifier.weight(1f))
                FilledIconButton(onClick = {
                    viewModel.setShowFavoriteLabels(showLabels)
                    viewModel.setShowHomeIndex(showIndex)
                    viewModel.setShowHomeClock(showClock)
                    viewModel.setShowHomeMedia(showMedia)
                    viewModel.setLauncherState(LauncherState.MAIN)
                }) {
                    Icon(Icons.Default.Check, contentDescription = "Accept")
                }
            }
        }
    ) {
        item {
            Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                HomePreview(
                    items = favoriteItems,
                    indexLetters = indexLetters,
                    listStyle = listStyle,
                    anchor = savedAnchor,
                    sideInset = savedSideInset,
                    showLabels = showLabels,
                    showIndex = showIndex,
                    showClock = showClock,
                    showMedia = showMedia,
                    modifier = Modifier.fillMaxWidth(0.45f)
                )
            }
        }
        item {
            // Opens the home screen with the position bar, where the favorites are dragged into place
            SettingsMenuItem(Icons.Default.Home, "Edit favorites position") {
                viewModel.editHomePosition()
            }
        }
        item { SwitchRow("Show favorite app names", showLabels) { showLabels = it } }
        item { SwitchRow("Show alphabet on home screen", showIndex) { showIndex = it } }
        item { SwitchRow("Show clock", showClock) { showClock = it } }
        item {
            SettingsMenuItem(LauncherIcons.Schedule, "Clock style") {
                viewModel.openClockSettings(from = LauncherState.HOME_SETTINGS)
            }
        }
        item {
            SwitchRow("Show media controls", showMedia) {
                showMedia = it
                if (it && !mediaAccess) openMediaAccessSettings(context)
            }
        }
        if (showMedia && !mediaAccess) {
            item {
                // Android only shares other apps' media sessions with apps that have notification access
                SettingsMenuItem(Icons.Default.Notifications, "Allow notification access (needed for media controls)") {
                    openMediaAccessSettings(context)
                }
            }
        }
        item {
            SettingsMenuItem(Icons.Default.Star, "Manage Favorites") {
                viewModel.setLauncherState(LauncherState.MANAGE_FAVORITES)
            }
        }
    }
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * The real home screen (favorites + alphabet) rendered at full screen size and scaled down to this
 * element's width. Touches are blocked so it can't launch apps.
 */
@Composable
private fun HomePreview(
    items: List<LauncherItem>,
    indexLetters: List<String>,
    listStyle: ListStyle,
    anchor: Float,
    sideInset: Float,
    showLabels: Boolean,
    showIndex: Boolean,
    showClock: Boolean,
    showMedia: Boolean,
    modifier: Modifier = Modifier
) {
    val screenSize = LocalWindowInfo.current.containerSize
    if (screenSize.width == 0 || screenSize.height == 0) return
    val insets = WindowInsets.systemBars.asPaddingValues()
    val shape = RoundedCornerShape(12.dp)

    Box(modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape).clip(shape)) {
        // Same style and mirroring as the real home screen
        CompositionLocalProvider(
            LocalListStyle provides listStyle,
            LocalLayoutDirection provides if (listStyle.mirrored) LayoutDirection.Rtl else LocalLayoutDirection.current
        ) {
            Box(modifier = Modifier.scaledFrom(screenSize)) {
                FavoritesHome(
                    items = items,
                    topFraction = anchor,
                    startPadding = listStartPadding(sideInset),
                    endPadding = SideIndexWidth,
                    onAppClick = {},
                    onAppLongClick = {},
                    onFolderClick = {},
                    onFolderLongClick = {},
                    onBackgroundLongPress = {},
                    showLabels = showLabels,
                    showClock = showClock,
                    showMedia = showMedia
                )
                SideIndex(
                    letters = indexLetters,
                    top = with(LocalDensity.current) { (screenSize.height * anchor).toDp() },
                    bottom = insets.calculateBottomPadding() + 16.dp,
                    onLetterSelected = {},
                    onScrubEnd = {},
                    lettersVisible = showIndex
                )
            }
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
        )
    }
}

/** Measures content at [contentSize] (px) and scales it down uniformly to fit the available width. */
private fun Modifier.scaledFrom(contentSize: IntSize) = layout { measurable, constraints ->
    val scale = constraints.maxWidth.toFloat() / contentSize.width
    val placeable = measurable.measure(Constraints.fixed(contentSize.width, contentSize.height))
    layout(constraints.maxWidth, (contentSize.height * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}
