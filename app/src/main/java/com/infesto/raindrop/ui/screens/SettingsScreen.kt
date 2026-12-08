package com.infesto.raindrop.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.text.font.FontWeight
import com.infesto.raindrop.ui.components.LauncherIcons
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.ui.components.AppCheckRow
import com.infesto.raindrop.ui.theme.LocalLauncherColors
import com.infesto.raindrop.viewmodel.LauncherViewModel

@Composable
fun SettingsScreen(viewModel: LauncherViewModel) {
    SettingsScaffold("Raindrop Settings") {
        item {
            SettingsMenuItem(Icons.Default.Star, "Manage Favorites") {
                viewModel.setLauncherState(LauncherState.MANAGE_FAVORITES)
            }
        }
        item {
            SettingsMenuItem(LauncherIcons.Visibility, "Manage Hidden Apps") {
                viewModel.setLauncherState(LauncherState.MANAGE_HIDDEN)
            }
        }
        item {
            SettingsMenuItem(LauncherIcons.Brush, "Theme") {
                viewModel.setLauncherState(LauncherState.THEME_SETTINGS)
            }
        }
        item {
            SettingsMenuItem("Alphabet", icon = { TextIcon("Abc") }) {
                viewModel.setLauncherState(LauncherState.ALPHABET_SETTINGS)
            }
        }
        item {
            SettingsMenuItem(LauncherIcons.Apps, "Apps") {
                viewModel.setLauncherState(LauncherState.APP_SETTINGS)
            }
        }
        item {
            SettingsMenuItem(LauncherIcons.Schedule, "Clock") {
                viewModel.openClockSettings(from = LauncherState.SETTINGS)
            }
        }
    }
}

/**
 * Scaffold with a title bar and a scrolling list, shared by all settings screens. Drawn over the
 * wallpaper with the same optional darkened background as the app list.
 */
@Composable
fun SettingsScaffold(
    title: String,
    bottomBar: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit
) {
    Scaffold(
        containerColor = LocalLauncherColors.current.listBackground,
        // Explicit: a (semi-)transparent container doesn't imply a text color
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = { Text(title) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        bottomBar = bottomBar
    ) { innerPadding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(innerPadding), content = content)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(16.dp)
    )
}

/** A-Z app list with letter headers and a checkbox per app, for the favorites/hidden managers. */
fun LazyListScope.appCheckList(
    groups: List<Pair<String, List<AppInfo>>>,
    keyPrefix: String,
    isChecked: (AppInfo) -> Boolean,
    onToggle: (AppInfo) -> Unit
) {
    groups.forEach { [letter, apps] ->
        item(key = "${keyPrefix}header_$letter") {
            Text(
                letter,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        items(apps, key = { keyPrefix + it.packageName }) { app ->
            AppCheckRow(app, isChecked(app)) { onToggle(app) }
        }
    }
}

@Composable
fun SettingsMenuItem(icon: ImageVector, label: String, onClick: () -> Unit) =
    SettingsMenuItem(label, icon = { Icon(icon, contentDescription = null) }, onClick = onClick)

/** Menu entry with any 24dp [icon]. */
@Composable
fun SettingsMenuItem(label: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Surface(onClick = onClick, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Spacer(modifier = Modifier.width(16.dp))
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Short text drawn in place of a 24dp icon (it may overflow the width a little). */
@Composable
private fun TextIcon(text: String) {
    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}
