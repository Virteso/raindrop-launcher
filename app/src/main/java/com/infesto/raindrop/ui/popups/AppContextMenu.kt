package com.infesto.raindrop.ui.popups

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.infesto.raindrop.R
import com.infesto.raindrop.data.models.AppInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppContextMenu(
    app: AppInfo,
    isFavorite: Boolean,
    isHidden: Boolean,
    currentFolderName: String?,
    onDismiss: () -> Unit,
    onSettings: () -> Unit,
    onUninstall: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleHidden: () -> Unit,
    onAddToFolder: () -> Unit,
    onRemoveFromFolder: () -> Unit,
    onRename: () -> Unit,
    onLauncherSettings: () -> Unit
) {
    // Every action closes the menu first
    fun action(block: () -> Unit): () -> Unit = { onDismiss(); block() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 4.dp)
                    .align(Alignment.CenterHorizontally)
            )

            // App actions as a row of icons. Stateful icons show the current state
            // (filled star = favorite, crossed-out eye = hidden).
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ActionIcon(rememberVectorPainter(Icons.Default.Delete), "Uninstall", action(onUninstall))
                ActionIcon(rememberVectorPainter(Icons.Default.Edit), "Rename", action(onRename))
                if (currentFolderName != null) {
                    FolderActionIcon(Icons.Default.Clear, "Remove from \"$currentFolderName\"", action(onRemoveFromFolder))
                } else {
                    FolderActionIcon(Icons.Default.Add, "Add to folder", action(onAddToFolder))
                }
                ActionIcon(
                    painterResource(if (isHidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                    if (isHidden) "Unhide app" else "Hide app",
                    action(onToggleHidden)
                )
                ActionIcon(
                    if (isFavorite) rememberVectorPainter(Icons.Default.Star)
                    else painterResource(R.drawable.ic_star_border),
                    if (isFavorite) "Remove from favorites" else "Add to favorites",
                    action(onToggleFavorite)
                )
                ActionIcon(rememberVectorPainter(Icons.Default.Info), "App info", action(onSettings))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            PopupMenuItem(
                icon = Icons.AutoMirrored.Filled.List,
                label = "Raindrop Settings",
                onClick = action(onLauncherSettings)
            )
        }
    }
}

@Composable
private fun ActionIcon(painter: Painter, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painter, contentDescription = description)
    }
}

/** Folder icon with a small [badge] (e.g. plus or cross) in its bottom-right corner. */
@Composable
private fun FolderActionIcon(badge: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Box(modifier = Modifier.size(24.dp)) {
            Icon(painterResource(R.drawable.ic_folder), contentDescription = description)
            Icon(
                badge,
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 3.dp, y = 3.dp)
                    .size(14.dp)
                    // Cut-out behind the badge so it reads clearly over the folder outline
                    // (the bottom sheet's default container color)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
            )
        }
    }
}

@Composable
fun PopupMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null)
            Spacer(modifier = Modifier.width(16.dp))
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
