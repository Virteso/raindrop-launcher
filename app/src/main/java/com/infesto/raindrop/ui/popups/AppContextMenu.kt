package com.infesto.raindrop.ui.popups

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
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
    onLauncherSettings: () -> Unit
) {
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
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .align(Alignment.CenterHorizontally)
            )

            PopupMenuItem(
                icon = Icons.Default.Info,
                label = "App info",
                onClick = {
                    onDismiss()
                    onSettings()
                }
            )
            PopupMenuItem(
                icon = Icons.Default.Delete,
                label = "Uninstall",
                onClick = {
                    onDismiss()
                    onUninstall()
                }
            )
            PopupMenuItem(
                icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                label = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                onClick = {
                    onDismiss()
                    onToggleFavorite()
                }
            )
            if (currentFolderName != null) {
                PopupMenuItem(
                    icon = Icons.Default.Clear,
                    label = "Remove from \"$currentFolderName\"",
                    onClick = {
                        onDismiss()
                        onRemoveFromFolder()
                    }
                )
            } else {
                PopupMenuItem(
                    icon = Icons.Default.Add,
                    label = "Add to folder",
                    onClick = {
                        onDismiss()
                        onAddToFolder()
                    }
                )
            }
            PopupMenuItem(
                icon = if (isHidden) Icons.Default.Check else Icons.Default.Close,
                label = if (isHidden) "Unhide App" else "Hide App",
                onClick = {
                    onDismiss()
                    onToggleHidden()
                }
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            PopupMenuItem(
                icon = Icons.AutoMirrored.Filled.List,
                label = "Raindrop Settings",
                onClick = {
                    onDismiss()
                    onLauncherSettings()
                }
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
