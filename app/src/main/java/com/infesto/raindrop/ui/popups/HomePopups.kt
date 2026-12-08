package com.infesto.raindrop.ui.popups

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Shown when long-pressing empty space on the home screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeMenu(
    onDismiss: () -> Unit,
    onEditPosition: () -> Unit,
    onHomeSettings: () -> Unit,
    onLauncherSettings: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
            PopupMenuItem(Icons.Default.Edit, "Edit favorites position") { onDismiss(); onEditPosition() }
            PopupMenuItem(Icons.Default.Home, "Home screen settings") { onDismiss(); onHomeSettings() }
            PopupMenuItem(Icons.Default.Settings, "Raindrop settings") { onDismiss(); onLauncherSettings() }
        }
    }
}

/** Range the favorites start position can be set to (fraction of screen height from the top). */
val HomeAnchorRange = 0.05f..0.75f

/** Range of the extra distance (dp) of the favorites and app list from the screen side. */
val HomeSideInsetRange = 0f..96f
