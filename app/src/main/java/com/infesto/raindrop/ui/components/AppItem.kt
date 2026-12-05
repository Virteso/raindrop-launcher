package com.infesto.raindrop.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem
import androidx.core.graphics.createBitmap

@Composable
fun AppItem(
    app: AppInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true
) {
    ListRow(app.label.takeIf { showLabel }, onClick, onLongClick, modifier) {
        app.icon?.let { AppIconImage(it, Modifier.size(32.dp)) }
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
        FolderIcon(apps = folder.apps, modifier = Modifier.size(32.dp))
    }
}

/** App row with a checkbox, used by the favorites and hidden-apps managers. */
@Composable
fun AppCheckRow(app: AppInfo, checked: Boolean, onToggle: () -> Unit) {
    ListRow(app.label, onToggle, null, trailing = { Checkbox(checked, { onToggle() }) }) {
        app.icon?.let { AppIconImage(it, Modifier.size(32.dp)) }
    }
}

/** A list row: 32dp icon + optional label + optional trailing content. */
@Composable
fun ListRow(
    label: String?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    leadingIcon: @Composable () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            leadingIcon()
        }
        if (label != null) {
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = label,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
        }
        trailing?.invoke()
    }
}

@Composable
fun AppIconImage(drawable: Drawable, modifier: Modifier = Modifier) {
    val bitmap = remember(drawable) { drawable.toBitmap().asImageBitmap() }
    Image(bitmap = bitmap, contentDescription = null, modifier = modifier)
}

private fun Drawable.toBitmap(): Bitmap {
    if (this is BitmapDrawable) return bitmap
    val bitmap = createBitmap(intrinsicWidth.coerceAtLeast(1), intrinsicHeight.coerceAtLeast(1))
    val canvas = Canvas(bitmap)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bitmap
}

/**
 * A rounded tile showing up to the first four app icons of a folder in a 2x2 grid.
 */
@Composable
fun FolderIcon(apps: List<AppInfo>, modifier: Modifier = Modifier) {
    val previews = apps.take(4)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(3.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (row in 0 until 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (col in 0 until 2) {
                        Box(modifier = Modifier.size(12.dp)) {
                            val icon = previews.getOrNull(row * 2 + col)?.icon
                            if (icon != null) {
                                AppIconImage(icon, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
        }
    }
}
