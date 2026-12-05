package com.infesto.raindrop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.ui.components.AppIconImage
import com.infesto.raindrop.ui.components.FolderIcon
import com.infesto.raindrop.ui.components.groupByLetter
import com.infesto.raindrop.viewmodel.LauncherViewModel
import kotlin.math.roundToInt

@Composable
fun ManageFavoritesScreen(viewModel: LauncherViewModel) {
    val favoritesSnapshot by viewModel.managementFavoritesSnapshot.collectAsStateWithLifecycle()
    val appsSnapshot by viewModel.managementAppsSnapshot.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val appsByPackage = remember(appsSnapshot) { appsSnapshot.associateBy { it.packageName } }
    val groupedApps = remember(appsSnapshot) { groupByLetter(appsSnapshot) { it.label } }

    SettingsScaffold("Manage Favorites") {
        item { SectionTitle("Reorder Favorites") }

        if (favoritesSnapshot.isEmpty()) {
            item {
                Text(
                    "No favorites selected.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            items(favoritesSnapshot, key = { "reorder_$it" }) { entry ->
                val folder = if (entry.startsWith(LauncherItem.FOLDER_PREFIX)) {
                    folders.find { it.id == entry.removePrefix(LauncherItem.FOLDER_PREFIX) }
                } else null
                val app = if (folder == null) appsByPackage[entry] else null
                val label = folder?.name ?: app?.label ?: return@items
                FavoriteReorderItem(
                    label = label,
                    leadingIcon = {
                        if (folder != null) {
                            FolderIcon(folder.packageNames.mapNotNull { appsByPackage[it] }, Modifier.size(32.dp))
                        } else {
                            app?.icon?.let { AppIconImage(it, Modifier.size(32.dp)) }
                        }
                    },
                    onRemove = { viewModel.toggleFavoriteInManager(entry) },
                    onMove = { direction -> viewModel.moveFavorite(entry, direction) }
                )
            }
        }

        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SectionTitle("Toggle Favorites")
        }
        appCheckList(groupedApps, "toggle_", { it.packageName in favoritesSnapshot }) {
            viewModel.toggleFavoriteInManager(it.packageName)
        }
    }
}

@Composable
private fun FavoriteReorderItem(
    label: String,
    leadingIcon: @Composable () -> Unit,
    onRemove: () -> Unit,
    /** Move one slot up (-1) or down (+1); returns false if it couldn't move. */
    onMove: (direction: Int) -> Boolean
) {
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var rowHeight by remember { mutableIntStateOf(0) }
    // pointerInput(Unit) is never restarted, so always call the latest callback
    val currentOnMove by rememberUpdatedState(onMove)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { rowHeight = it.height }
            .zIndex(if (isDragging) 1f else 0f)
            .offset { IntOffset(0, dragOffset.roundToInt()) }
            .background(if (isDragging) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) { leadingIcon() }
        Spacer(modifier = Modifier.width(16.dp))
        Text(text = label, modifier = Modifier.weight(1f), fontSize = 16.sp)

        IconButton(onClick = onRemove) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "Remove from favorites",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Drag handle: dragging starts immediately here (no long-press). Once the row has moved
        // half a row, it swaps with its neighbour and the offset is corrected by one row height,
        // so the row stays under the finger.
        Icon(
            imageVector = Icons.Default.Menu,
            contentDescription = "Drag to reorder",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(48.dp)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { isDragging = true },
                        onDragEnd = { isDragging = false; dragOffset = 0f },
                        onDragCancel = { isDragging = false; dragOffset = 0f },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            dragOffset += amount
                            val half = rowHeight / 2f
                            if (dragOffset > half && currentOnMove(1)) dragOffset -= rowHeight
                            else if (dragOffset < -half && currentOnMove(-1)) dragOffset += rowHeight
                        }
                    )
                }
                .padding(12.dp)
        )
    }
}
