package com.infesto.raindrop.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem

/** Fixed height of letter headers, so scroll positions can be computed without measuring. */
val LetterHeaderHeight = 40.dp

/** Groups items by the first letter of [label] (non-letters under "#", sorted last). */
fun <T> groupByLetter(items: List<T>, label: (T) -> String): List<Pair<String, List<T>>> =
    items.groupBy { item ->
        val firstChar = label(item).firstOrNull()?.uppercaseChar()
        if (firstChar != null && firstChar.isLetter()) firstChar.toString() else "#"
    }.toSortedMap { a, b ->
        if (a == "#") 1 else if (b == "#") -1 else a.compareTo(b)
    }.toList()

/**
 * LazyColumn index of each group's header, as laid out by [AppList] with headers:
 * a leading spacer item, then 1 header + items per group.
 */
fun headerIndices(groups: List<Pair<String, List<*>>>): List<Int> {
    var index = 1
    return groups.map { [_, group] -> index.also { index += 1 + group.size } }
}

@Composable
fun AppList(
    items: List<LauncherItem>,
    innerPadding: PaddingValues,
    showHeaders: Boolean,
    isSearchActive: Boolean,
    onAppClick: (AppInfo) -> Unit,
    onAppLongClick: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
    onFolderClick: (LauncherItem.Folder) -> Unit = {},
    onFolderLongClick: (LauncherItem.Folder) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    /** While set, entries under other letters are faded out. */
    activeLetter: String? = null,
    endPadding: Dp = 0.dp,
    /** Empty space above the first header (headers only), so early letters can reach the scrub anchor. */
    leadingSpace: Dp = 0.dp,
    /** If set (headers only), a "Raindrop settings" entry is added as the last item. */
    onLauncherSettings: (() -> Unit)? = null
) {
    val topFade = 0.1f
    val bottomFade = 0.1f
    val groups = remember(items, showHeaders) {
        if (showHeaders) groupByLetter(items) { it.label } else emptyList()
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .padding(end = endPadding)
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
            items(items, key = { it.key }) { item ->
                LauncherListItem(item, onAppClick, onAppLongClick, onFolderClick, onFolderLongClick)
            }
        } else {
            item(key = "leading_space") { Spacer(Modifier.height(leadingSpace)) }
            groups.forEach { [header, group] ->
                item(key = "header_$header") {
                    val alpha = letterAlpha(header, activeLetter)
                    Text(
                        text = header,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .graphicsLayer { this.alpha = alpha() }
                            .height(LetterHeaderHeight)
                            .wrapContentHeight(Alignment.CenterVertically)
                            .padding(horizontal = 16.dp)
                    )
                }
                items(group, key = { it.key }) { item ->
                    val alpha = letterAlpha(header, activeLetter)
                    LauncherListItem(
                        item, onAppClick, onAppLongClick, onFolderClick, onFolderLongClick,
                        Modifier.graphicsLayer { this.alpha = alpha() }
                    )
                }
            }
            if (onLauncherSettings != null) {
                item(key = "launcher_settings") {
                    // Not under any letter, so it's hidden while scrubbing like other letters
                    val alpha = letterAlpha("", activeLetter)
                    ListRow(
                        label = "Raindrop settings",
                        onClick = onLauncherSettings,
                        onLongClick = null,
                        modifier = Modifier
                            .graphicsLayer { this.alpha = alpha() }
                            .padding(top = 16.dp)
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }
    }
}

/**
 * Alpha for list entries under [letter]: while scrubbing, only the active letter is shown (instantly,
 * no animation); after release everything fades back in. Returned as a lambda so it's read in the
 * draw phase (no recomposition per frame).
 */
@Composable
private fun letterAlpha(letter: String, activeLetter: String?): () -> Float {
    val scrubbing = activeLetter != null
    val visible = !scrubbing || activeLetter == letter
    val fadeIn = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (scrubbing) snap() else tween(durationMillis = 300),
        label = "letterFadeIn"
    )
    return { if (scrubbing) (if (visible) 1f else 0f) else fadeIn.value }
}

@Composable
fun LauncherListItem(
    item: LauncherItem,
    onAppClick: (AppInfo) -> Unit,
    onAppLongClick: (AppInfo) -> Unit,
    onFolderClick: (LauncherItem.Folder) -> Unit,
    onFolderLongClick: (LauncherItem.Folder) -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true
) {
    when (item) {
        is LauncherItem.App -> AppItem(
            app = item.app,
            onClick = { onAppClick(item.app) },
            onLongClick = { onAppLongClick(item.app) },
            modifier = modifier,
            showLabel = showLabel
        )
        is LauncherItem.Folder -> FolderItem(
            folder = item,
            onClick = { onFolderClick(item) },
            onLongClick = { onFolderLongClick(item) },
            modifier = modifier,
            showLabel = showLabel
        )
    }
}
