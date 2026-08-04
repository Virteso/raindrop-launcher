package com.infesto.raindrop

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AppList(
    apps: List<AppInfo>,
    innerPadding: PaddingValues,
    isSearchVisible: Boolean,
    isSearching: Boolean,
    onAppClick: (AppInfo) -> Unit,
    modifier: Modifier = Modifier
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
            top = innerPadding.calculateTopPadding() + (if (isSearchVisible) 60.dp else 0.dp),
            bottom = innerPadding.calculateBottomPadding() + 16.dp
        )
    ) {
        if (isSearchVisible) {
            // In Search Mode: Only show apps if there is an active query
            if (isSearching) {
                items(apps, key = { it.packageName }) { app ->
                    AppItem(app = app) {
                        onAppClick(app)
                    }
                }
            }
        } else {
            // In Normal Mode: Group all apps by their first letter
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
                    AppItem(app = app) {
                        onAppClick(app)
                    }
                }
            }
        }
    }
}

@Composable
fun AppItem(app: AppInfo, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        app.icon?.let { drawable ->
            val bitmap = remember(drawable) { drawableToBitmap(drawable) }
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = app.label,
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}
