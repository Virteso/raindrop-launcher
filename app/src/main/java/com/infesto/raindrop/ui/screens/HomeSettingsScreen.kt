package com.infesto.raindrop.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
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
import com.infesto.raindrop.ui.components.FavoritesHome
import com.infesto.raindrop.ui.components.SideIndex
import com.infesto.raindrop.ui.components.SideIndexWidth
import com.infesto.raindrop.ui.components.groupByLetter
import com.infesto.raindrop.ui.popups.HomeAnchorRange
import com.infesto.raindrop.viewmodel.LauncherViewModel
import kotlin.math.roundToInt

@Composable
fun HomeSettingsScreen(viewModel: LauncherViewModel) {
    val savedAnchor by viewModel.homeAnchor.collectAsStateWithLifecycle()
    val savedShowLabels by viewModel.showFavoriteLabels.collectAsStateWithLifecycle()
    val savedShowIndex by viewModel.showHomeIndex.collectAsStateWithLifecycle()
    // Drafts: shown in the preview, only saved when accepted
    var anchor by remember(savedAnchor) { mutableFloatStateOf(savedAnchor) }
    var showLabels by remember(savedShowLabels) { mutableStateOf(savedShowLabels) }
    var showIndex by remember(savedShowIndex) { mutableStateOf(savedShowIndex) }
    val changed = anchor != savedAnchor || showLabels != savedShowLabels || showIndex != savedShowIndex
    val favoriteItems by viewModel.favoriteItems.collectAsStateWithLifecycle()
    val alphabeticalItems by viewModel.alphabeticalItems.collectAsStateWithLifecycle()
    val indexLetters = remember(alphabeticalItems) {
        listOf(FAVORITES_MARK) + groupByLetter(alphabeticalItems) { it.label }.map { it.first }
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
                        anchor = savedAnchor
                        showLabels = savedShowLabels
                        showIndex = savedShowIndex
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset changes")
                    }
                }
                Spacer(Modifier.weight(1f))
                FilledIconButton(onClick = {
                    viewModel.setHomeAnchor(anchor)
                    viewModel.setShowFavoriteLabels(showLabels)
                    viewModel.setShowHomeIndex(showIndex)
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
                    anchor = anchor,
                    showLabels = showLabels,
                    showIndex = showIndex,
                    modifier = Modifier.fillMaxWidth(0.45f)
                )
            }
        }
        item {
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text("Favorites position", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "${(anchor * 100).roundToInt()}% from the top",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val sliderState = remember { SliderState(value = anchor, trackRange = HomeAnchorRange) }
                LaunchedEffect(anchor) { sliderState.value = anchor } // follows reset
                Slider(sliderState, onValueChange = { sliderState.value = it; anchor = it })
            }
        }
        item { SwitchRow("Show favorite app names", showLabels) { showLabels = it } }
        item { SwitchRow("Show alphabet on home screen", showIndex) { showIndex = it } }
        item {
            SettingsMenuItem(Icons.Default.Favorite, "Manage Favorites") {
                viewModel.setLauncherState(LauncherState.MANAGE_FAVORITES)
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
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
    anchor: Float,
    showLabels: Boolean,
    showIndex: Boolean,
    modifier: Modifier = Modifier
) {
    val screenSize = LocalWindowInfo.current.containerSize
    if (screenSize.width == 0 || screenSize.height == 0) return
    val insets = WindowInsets.systemBars.asPaddingValues()
    val shape = RoundedCornerShape(12.dp)

    Box(modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape).clip(shape)) {
        Box(modifier = Modifier.scaledFrom(screenSize)) {
            FavoritesHome(
                items = items,
                topFraction = anchor,
                endPadding = SideIndexWidth,
                onAppClick = {},
                onAppLongClick = {},
                onFolderClick = {},
                onFolderLongClick = {},
                onBackgroundLongPress = {},
                showLabels = showLabels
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
