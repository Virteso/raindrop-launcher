package com.infesto.raindrop.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import com.infesto.raindrop.data.models.AppInfo

@Composable
fun AppList(
    apps: List<AppInfo>,
    innerPadding: PaddingValues,
    showHeaders: Boolean,
    isSearchActive: Boolean,
    onAppClick: (AppInfo) -> Unit,
    onAppLongClick: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable (() -> Unit)? = null
) {
    val topFade = 0.1f
    val bottomFade = 0.1f

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        topFade to Color.Black,
                        1f - bottomFade to Color.Black,
                        1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            },
        contentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding() + (if (isSearchActive) 60.dp else 16.dp),
            bottom = innerPadding.calculateBottomPadding() + 16.dp
        )
    ) {
        if (!showHeaders) {
            items(apps, key = { it.packageName }) { app ->
                AppItem(
                    app = app,
                    onClick = { onAppClick(app) },
                    onLongClick = { onAppLongClick(app) }
                )
            }
        } else {
            val groupedApps = apps.groupBy { app ->
                val firstChar = app.label.firstOrNull()?.uppercaseChar()
                if (firstChar != null && firstChar.isLetter()) {
                    firstChar.toString()
                } else {
                    "#"
                }
            }.toSortedMap { a, b ->
                if (a == "#") 1 else if (b == "#") -1 else a.compareTo(b)
            }

            groupedApps.forEach { (header, appGroup) ->
                item(key = header) {
                    Text(
                        text = header,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                items(appGroup, key = { it.packageName }) { app ->
                    AppItem(
                        app = app,
                        onClick = { onAppClick(app) },
                        onLongClick = { onAppLongClick(app) }
                    )
                }
            }
        }
        
        if (footer != null) {
            item { footer() }
        }
    }
}
