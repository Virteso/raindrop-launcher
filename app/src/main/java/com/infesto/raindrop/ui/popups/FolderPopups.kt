package com.infesto.raindrop.ui.popups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.infesto.raindrop.data.models.AppFolder
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.ui.components.AppItem
import com.infesto.raindrop.ui.components.FolderIcon
import com.infesto.raindrop.viewmodel.MAX_NAME_LENGTH

/** Opened folder: shows the folder's apps in a popup card. */
@Composable
fun FolderDialog(
    folder: LauncherItem.Folder,
    onDismiss: () -> Unit,
    onAppClick: (AppInfo) -> Unit,
    onAppLongClick: (AppInfo) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(modifier = Modifier.padding(vertical = 16.dp)) {
                Text(
                    text = folder.label,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
                )
                if (folder.apps.isEmpty()) {
                    Text(
                        text = "This folder is empty. Long-press an app and choose \"Add to folder\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(folder.apps, key = { it.packageName }) { app ->
                            AppItem(
                                app = app,
                                onClick = { onAppClick(app) },
                                onLongClick = { onAppLongClick(app) },
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Long-press menu for a folder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderContextMenu(
    folder: LauncherItem.Folder,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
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
                text = folder.label,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .align(Alignment.CenterHorizontally)
            )
            PopupMenuItem(Icons.Default.Edit, "Rename folder") { onDismiss(); onRename() }
            PopupMenuItem(
                icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                label = if (isFavorite) "Remove from Favorites" else "Add to Favorites"
            ) { onDismiss(); onToggleFavorite() }
            PopupMenuItem(Icons.Default.Delete, "Delete folder") { onDismiss(); onDelete() }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            PopupMenuItem(Icons.AutoMirrored.Filled.List, "Raindrop Settings") {
                onDismiss(); onLauncherSettings()
            }
        }
    }
}

/**
 * Lets the user pick a folder for [app] (or start creating a new one), and asks
 * whether the app should also be hidden from the A-Z list.
 */
@Composable
fun FolderPickerDialog(
    app: AppInfo,
    folders: List<AppFolder>,
    appsByPackage: Map<String, AppInfo>,
    isAppHidden: Boolean,
    onDismiss: () -> Unit,
    onFolderSelected: (folderId: String, hideFromList: Boolean) -> Unit,
    onNewFolder: (hideFromList: Boolean) -> Unit
) {
    var hideFromList by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add \"${app.label}\" to folder") },
        text = {
            Column {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(folders, key = { it.id }) { folder ->
                        PickerRow(
                            label = folder.name,
                            onClick = { onFolderSelected(folder.id, hideFromList) }
                        ) {
                            FolderIcon(
                                apps = folder.packageNames.mapNotNull { appsByPackage[it] },
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    item {
                        PickerRow(label = "New folder…", onClick = { onNewFolder(hideFromList) }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                        }
                    }
                }
                // Already-hidden apps stay hidden; only ask when it would change something
                if (!isAppHidden) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { hideFromList = !hideFromList },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = hideFromList, onCheckedChange = { hideFromList = it })
                        Text("Hide app from app list", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PickerRow(label: String, onClick: () -> Unit, leading: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) { leading() }
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Text input dialog for naming folders (create/rename) and renaming apps. */
@Composable
fun NameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    placeholder: String = "Folder name",
    /** Whether an empty name can be confirmed (e.g. to restore an app's own name). */
    allowBlank: Boolean = false
) {
    var name by remember { mutableStateOf(initialName.take(MAX_NAME_LENGTH)) }
    val focusRequester = remember { FocusRequester() }
    val canConfirm = allowBlank || name.isNotBlank()

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_NAME_LENGTH) },
                singleLine = true,
                placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = { Text("${name.length} / $MAX_NAME_LENGTH") },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onDone = { if (canConfirm) onConfirm(name) }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = canConfirm) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
