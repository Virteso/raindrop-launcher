package com.infesto.raindrop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem

/** Callbacks for moving the favorites block; non-null puts [FavoritesHome] in edit mode. */
class FavoritesPositionEdit(
    /** Called with the drag distance in px (physical screen directions, not mirrored). */
    val onMoveBy: (dx: Float, dy: Float) -> Unit,
    val onAccept: () -> Unit,
    /** Shown once the block has been moved; returns it to where it was when editing started. */
    val onReset: (() -> Unit)?
)

/**
 * The home screen: a column of favorites whose first item starts [topFraction] of the screen
 * height down from the top. Scrolls only when the favorites don't fit below that point.
 */
@Composable
fun FavoritesHome(
    items: List<LauncherItem>,
    topFraction: Float,
    startPadding: Dp,
    endPadding: Dp,
    onAppClick: (AppInfo) -> Unit,
    onAppLongClick: (AppInfo) -> Unit,
    onFolderClick: (LauncherItem.Folder) -> Unit,
    onFolderLongClick: (LauncherItem.Folder) -> Unit,
    /** Long-press on empty space (items consume their own presses, so this never fires on them). */
    onBackgroundLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    /** A clock just above the favorites (it moves with them). */
    showClock: Boolean = false,
    /** Controls for playing media, under the clock. */
    showMedia: Boolean = false,
    edit: FavoritesPositionEdit? = null
) {
    // Measure the screen first: fillMaxHeight(fraction) doesn't work inside a scrolling column
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onBackgroundLongPress() }) }
    ) {
        val topSpace = maxHeight * topFraction
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = startPadding, end = endPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 16.dp)
        ) {
            // The clock and media controls sit at the bottom of the space above the favorites. If they
            // don't fit below the status bar, the space grows instead of cutting them off.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = topSpace)
                    .windowInsetsPadding(WindowInsets.statusBars),
                contentAlignment = Alignment.BottomStart
            ) {
                Column(modifier = Modifier.padding(bottom = 8.dp)) {
                    if (showClock) HomeClock(onLongClick = onBackgroundLongPress)
                    if (showMedia) HomeMedia(onLongClick = onBackgroundLongPress)
                }
            }
            if (edit != null) {
                // Zero-height slot on the spacer/favorites boundary: the bar is centred on that line
                // and overlaps without taking space, so the favorites don't move when editing starts
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.dp)
                        .wrapContentHeight(unbounded = true)
                        .zIndex(1f)
                ) {
                    PositionEditBar(edit)
                }
            }
            // While editing, at least one row high so the side line and handle show without favorites
            val rowHeight = 48.dp * LocalListStyle.current.appScale // ListRow: 32dp icon + 2 x 8dp padding
            Box(if (edit != null) Modifier.heightIn(min = rowHeight) else Modifier) {
                Column {
                    items.forEach { item ->
                        LauncherListItem(
                            item, onAppClick, onAppLongClick, onFolderClick, onFolderLongClick,
                            showLabel = showLabels
                        )
                    }
                }
                // Same height as the favorites: from the top line down to the last app
                if (edit != null) SideEditBar(edit, Modifier.matchParentSize())
            }
        }
    }
}

/** White line with dark edges: stays visible on both light and dark wallpapers. */
private fun Modifier.editLine() = background(Color.Black.copy(alpha = 0.6f))

/**
 * Vertical line on the start edge of the favorites (where the top line begins), with its own handle
 * to drag it sideways. Start-based, so it's on the right when the layout is mirrored.
 */
@Composable
private fun SideEditBar(edit: FavoritesPositionEdit, modifier: Modifier) {
    val currentEdit by rememberUpdatedState(edit)
    Box(modifier) {
        // Zero-width slot on the edge: the line and handle are centred on it without taking space.
        // Starts 16dp below the corner where the top line would meet it.
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(top = 16.dp)
                .width(0.dp)
                .wrapContentWidth(unbounded = true),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(4.dp)
                    .editLine()
                    .padding(horizontal = 1.dp)
                    .background(Color.White)
            )
            FilledIconButton(
                onClick = {},
                modifier = Modifier
                    // Full size even when the line is shorter than the handle (e.g. one favorite)
                    .wrapContentHeight(unbounded = true)
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, amount ->
                            change.consume()
                            currentEdit.onMoveBy(amount, 0f)
                        }
                    }
            ) {
                Icon(
                    Icons.Default.Menu,
                    contentDescription = "Drag to move favorites sideways",
                    modifier = Modifier.rotate(90f)
                )
            }
        }
    }
}

/** Line marking the top edge of the favorites, with the accept/reset buttons and the up/down handle. */
@Composable
private fun PositionEditBar(edit: FavoritesPositionEdit) {
    val currentEdit by rememberUpdatedState(edit)
    Box(
        // Gap after the corner where the side line would meet it
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        // End-aligned (clear of the favorites' icons) with the grab button outermost, so it
        // doesn't shift under the finger when the reset button appears mid-drag
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .editLine()
                .padding(vertical = 1.dp)
                .background(Color.White)
        )
        Row(
            modifier = Modifier.padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            edit.onReset?.let { onReset ->
                FilledTonalIconButton(onClick = onReset) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reset position")
                }
            }
            FilledIconButton(onClick = edit.onAccept) {
                Icon(Icons.Default.Check, contentDescription = "Accept position")
            }
            // Grab and drag to move the favorites up/down (the side bar has its own handle)
            FilledIconButton(
                onClick = {},
                modifier = Modifier.pointerInput(Unit) {
                    detectVerticalDragGestures { change, amount ->
                        change.consume()
                        currentEdit.onMoveBy(0f, amount)
                    }
                }
            ) {
                Icon(Icons.Default.Menu, contentDescription = "Drag to move favorites up or down")
            }
        }
    }
}
