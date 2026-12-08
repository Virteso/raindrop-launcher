package com.infesto.raindrop.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem

@Composable
fun AppItem(
    app: AppInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true
) {
    ListRow(app.label.takeIf { showLabel }, onClick, onLongClick, modifier) {
        AppIconImage(app, Modifier.fillMaxSize())
    }
}

@Composable
fun FolderItem(
    folder: LauncherItem.Folder,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true
) {
    ListRow(folder.label.takeIf { showLabel }, onClick, onLongClick, modifier) {
        FolderIcon(apps = folder.apps, modifier = Modifier.fillMaxSize())
    }
}

/** App row with a checkbox, used by the favorites and hidden-apps managers. */
@Composable
fun AppCheckRow(app: AppInfo, checked: Boolean, onToggle: () -> Unit) {
    ListRow(app.label, onToggle, null, trailing = { Checkbox(checked, { onToggle() }) }) {
        AppIconImage(app, Modifier.size(32.dp))
    }
}

/** A list row: icon + optional label + optional trailing content, sized and styled by [LocalListStyle]. */
@Composable
fun ListRow(
    label: String?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    leadingIcon: @Composable () -> Unit
) {
    val style = LocalListStyle.current
    val scale = style.appScale
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 8.dp * scale),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(32.dp * scale), contentAlignment = Alignment.Center) {
            leadingIcon()
        }
        if (label != null) {
            Spacer(modifier = Modifier.width(16.dp * scale))
            Text(
                text = label,
                fontSize = 16.sp * scale,
                fontFamily = style.appFont.fontFamily,
                // Long names are cut to one line instead of growing the row
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
        }
        trailing?.invoke()
    }
}

/** The app's icon; adaptive icons are cut to the [IconShape][com.infesto.raindrop.data.models.IconShape] from [LocalListStyle]. */
@Composable
fun AppIconImage(app: AppInfo, modifier: Modifier = Modifier) {
    val icon = app.icon ?: return
    val shape = LocalListStyle.current.iconShape.shape
    Image(
        bitmap = icon,
        contentDescription = null,
        modifier = if (app.adaptiveIcon) modifier.clip(shape) else modifier
    )
}

/**
 * A tile in the chosen icon shape showing up to the first four app icons of a folder in a 2x2 grid.
 */
@Composable
fun FolderIcon(apps: List<AppInfo>, modifier: Modifier = Modifier) {
    val previews = apps.take(4)
    Box(
        modifier = modifier
            .clip(LocalListStyle.current.iconShape.shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(3.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (row in 0 until 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (col in 0 until 2) {
                        Box(modifier = Modifier.size(12.dp)) {
                            previews.getOrNull(row * 2 + col)?.let { AppIconImage(it, Modifier.fillMaxSize()) }
                        }
                    }
                }
            }
        }
    }
}
