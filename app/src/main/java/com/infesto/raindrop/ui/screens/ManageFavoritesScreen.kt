package com.infesto.raindrop.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.util.drawableToBitmap
import com.infesto.raindrop.viewmodel.LauncherViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageFavoritesScreen(viewModel: LauncherViewModel) {
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val favoritesSnapshot by viewModel.managementFavoritesSnapshot.collectAsStateWithLifecycle()
    val appsSnapshot by viewModel.managementAppsSnapshot.collectAsStateWithLifecycle()
    
    val groupedApps = remember(appsSnapshot) {
        appsSnapshot.sortedBy { it.label.lowercase() }.groupBy { app ->
            val firstChar = app.label.firstOrNull()?.uppercaseChar()
            if (firstChar != null && firstChar.isLetter()) {
                firstChar.toString()
            } else {
                "#"
            }
        }.toSortedMap { a, b ->
            if (a == "#") 1 else if (b == "#") -1 else a.compareTo(b)
        }
    }

    val lazyListState = rememberLazyListState()

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Manage Favorites") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                navigationIcon = {
                    IconButton(onClick = { viewModel.setLauncherState(LauncherState.SETTINGS) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item {
                Text(
                    "Reorder Favorites",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (favoritesSnapshot.isEmpty()) {
                item {
                    Text(
                        "No favorites selected.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                itemsIndexed(
                    items = favoritesSnapshot,
                    key = { _, pkg -> "reorder_$pkg" }
                ) { index, packageName ->
                    val app = appsSnapshot.find { it.packageName == packageName }
                    if (app != null) {
                        FavoriteReorderItem(
                            app = app,
                            isCurrentlyFavorite = packageName in favorites,
                            onToggleFavorite = { viewModel.toggleFavorite(packageName) },
                            onDrag = { dragY ->
                                // Trigger swap if dragged more than 50% of item height (roughly)
                                if (kotlin.math.abs(dragY) > 25f) {
                                    val direction = if (dragY > 0) 1 else -1
                                    val targetIndex = index + direction
                                    if (targetIndex in favoritesSnapshot.indices) {
                                        val newList = favoritesSnapshot.toMutableList()
                                        val item = newList.removeAt(index)
                                        newList.add(targetIndex, item)
                                        viewModel.reorderFavorites(newList)
                                    }
                                }
                            }
                        )
                    }
                }
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    "Toggle Favorites",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            groupedApps.forEach { (header, appGroup) ->
                item(key = "header_$header") {
                    Text(
                        text = header,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                items(appGroup, key = { "toggle_${it.packageName}" }) { app ->
                    FavoriteToggleItem(
                        app = app,
                        isFavorite = app.packageName in favorites,
                        onToggle = { viewModel.toggleFavorite(app.packageName) }
                    )
                }
            }
        }
    }
}

@Composable
fun FavoriteReorderItem(
    app: AppInfo,
    isCurrentlyFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onDrag: (Float) -> Unit
) {
    var verticalOffset by remember { mutableStateOf(0f) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .offset { IntOffset(0, verticalOffset.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDrag = { change, dragAmount ->
                        change.consume()
                        verticalOffset += dragAmount.y
                        if (kotlin.math.abs(verticalOffset) > 50f) {
                            onDrag(verticalOffset)
                            verticalOffset = 0f
                        }
                    },
                    onDragEnd = { verticalOffset = 0f },
                    onDragCancel = { verticalOffset = 0f }
                )
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        val bitmap = remember(app.icon) { app.icon?.let { drawableToBitmap(it) } }
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = app.label,
            modifier = Modifier.weight(1f),
            fontSize = 16.sp
        )
        
        Checkbox(
            checked = isCurrentlyFavorite,
            onCheckedChange = { onToggleFavorite() }
        )
        
        Icon(
            imageVector = Icons.Default.Menu,
            contentDescription = "Handle",
            modifier = Modifier.padding(start = 8.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun FavoriteToggleItem(
    app: AppInfo,
    isFavorite: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        onClick = onToggle,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val bitmap = remember(app.icon) { app.icon?.let { drawableToBitmap(it) } }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = app.label,
                modifier = Modifier.weight(1f),
                fontSize = 16.sp
            )
            Checkbox(
                checked = isFavorite,
                onCheckedChange = { onToggle() }
            )
        }
    }
}
