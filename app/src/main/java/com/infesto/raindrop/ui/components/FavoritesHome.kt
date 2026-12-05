package com.infesto.raindrop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem

/** Callbacks for moving the favorites block; non-null puts [FavoritesHome] in edit mode. */
class FavoritesPositionEdit(
    /** Called with the drag distance as a fraction of the screen height. */
    val onMoveBy: (Float) -> Unit,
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
    endPadding: Dp,
    onAppClick: (AppInfo) -> Unit,
    onAppLongClick: (AppInfo) -> Unit,
    onFolderClick: (LauncherItem.Folder) -> Unit,
    onFolderLongClick: (LauncherItem.Folder) -> Unit,
    /** Long-press on empty space (items consume their own presses, so this never fires on them). */
    onBackgroundLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    edit: FavoritesPositionEdit? = null
) {
    // Measure the screen first: fillMaxHeight(fraction) doesn't work inside a scrolling column
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onBackgroundLongPress() }) }
    ) {
        val topSpace = maxHeight * topFraction
        val screenHeightPx = constraints.maxHeight.toFloat()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(end = endPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 16.dp)
        ) {
            Spacer(Modifier.height(topSpace))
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
                    PositionEditBar(edit, screenHeightPx)
                }
            }
            items.forEach { item ->
                LauncherListItem(
                    item, onAppClick, onAppLongClick, onFolderClick, onFolderLongClick,
                    showLabel = showLabels
                )
            }
        }
    }
}

/** Contrasting line marking the top edge of the favorites, with the edit buttons on it. */
@Composable
private fun PositionEditBar(edit: FavoritesPositionEdit, screenHeightPx: Float) {
    val currentEdit by rememberUpdatedState(edit)
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        // End-aligned (clear of the favorites' icons) with the grab button outermost, so it
        // doesn't shift under the finger when the reset button appears mid-drag
        contentAlignment = Alignment.CenterEnd
    ) {
        // White line with dark edges: stays visible on both light and dark wallpapers
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Color.Black.copy(alpha = 0.6f))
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
            // Grab and drag to move the favorites up/down
            FilledIconButton(
                onClick = {},
                modifier = Modifier.pointerInput(Unit) {
                    detectVerticalDragGestures { change, amount ->
                        change.consume()
                        if (screenHeightPx > 0f) currentEdit.onMoveBy(amount / screenHeightPx)
                    }
                }
            ) {
                Icon(Icons.Default.Menu, contentDescription = "Drag to move favorites")
            }
        }
    }
}
