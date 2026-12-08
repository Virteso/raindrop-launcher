package com.infesto.raindrop.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlinx.coroutines.flow.collectLatest

/** Fraction of the list height faded out at the top and bottom edges. */
private const val EdgeFade = 0.1f

/**
 * Fixed height of letter headers (times [ListStyle.appScale][com.infesto.raindrop.data.models.ListStyle.appScale]),
 * so scroll positions can be computed without measuring.
 */
val LetterHeaderHeight = 40.dp

/** Last entry of the side index: the settings section at the end of the app list. Drawn as a gear. */
const val SETTINGS_MARK = "settings"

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
 * a leading spacer item, then 1 header + items per group. The extra last entry is the header of the
 * settings section after the groups.
 */
fun headerIndices(groups: List<Pair<String, List<*>>>): List<Int> {
    var index = 1
    return groups.map { [_, group] -> index.also { index += 1 + group.size } } + index
}

@Composable
fun AppList(
    /** Entries without headers (search). Ignored when [groups] is set. */
    items: List<LauncherItem>,
    innerPadding: PaddingValues,
    isSearchActive: Boolean,
    onAppClick: (AppInfo) -> Unit,
    onAppLongClick: (AppInfo) -> Unit,
    modifier: Modifier = Modifier,
    onFolderClick: (LauncherItem.Folder) -> Unit = {},
    onFolderLongClick: (LauncherItem.Folder) -> Unit = {},
    /** If set, the entries grouped by letter (precomputed, see [groupByLetter]), shown with letter headers. */
    groups: List<Pair<String, List<LauncherItem>>>? = null,
    listState: LazyListState = rememberLazyListState(),
    /**
     * Letter being scrubbed, if any; entries under other letters are hidden meanwhile. A lambda so
     * it's only read while drawing: scrubbing then never recomposes the list.
     */
    activeLetter: () -> String? = { null },
    startPadding: Dp = 0.dp,
    endPadding: Dp = 0.dp,
    /** Empty space above the first header (headers only), so early letters can reach the scrub anchor. */
    leadingSpace: Dp = 0.dp,
    /**
     * If set (headers only), a settings section ([SETTINGS_MARK]) with these shortcuts ends the list:
     * Raindrop's settings and its system app info.
     */
    onLauncherSettings: (() -> Unit)? = null,
    onLauncherInfo: (() -> Unit)? = null
) {
    val letterAlpha = rememberLetterAlpha(activeLetter)
    val style = LocalListStyle.current
    val headerTextStyle = MaterialTheme.typography.titleMedium.let {
        it.copy(fontSize = it.fontSize * style.appScale, fontFamily = style.indexFont.fontFamily)
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .padding(start = startPadding, end = endPadding)
            // Edge fade, skipped while scrubbing: the offscreen layer it needs is costly when the
            // list jumps every few frames. Both reads happen in the draw phase (no recomposition).
            .graphicsLayer {
                compositingStrategy =
                    if (activeLetter() == null) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithContent {
                drawContent()
                if (activeLetter() == null) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            EdgeFade to Color.Black,
                            1f - EdgeFade to Color.Black,
                            1f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            },
        contentPadding = PaddingValues(
            top = innerPadding.calculateTopPadding() + (if (isSearchActive) 60.dp else 16.dp),
            bottom = innerPadding.calculateBottomPadding() + 16.dp
        )
    ) {
        if (groups == null) {
            items(items, key = { it.key }) { item ->
                LauncherListItem(item, onAppClick, onAppLongClick, onFolderClick, onFolderLongClick)
            }
        } else {
            item(key = "leading_space") { Spacer(Modifier.height(leadingSpace)) }
            groups.forEach { [header, group] ->
                item(key = "header_$header") {
                    Text(
                        text = header,
                        style = headerTextStyle,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .graphicsLayer { alpha = letterAlpha(header) }
                            .height(LetterHeaderHeight * style.appScale)
                            .wrapContentHeight(Alignment.CenterVertically)
                            .padding(horizontal = 16.dp)
                    )
                }
                items(group, key = { it.key }) { item ->
                    LauncherListItem(
                        item, onAppClick, onAppLongClick, onFolderClick, onFolderLongClick,
                        Modifier.graphicsLayer { alpha = letterAlpha(header) }
                    )
                }
            }
            if (onLauncherSettings != null) {
                // Like a letter group (a gear in the alphabet), headed "Settings"
                val sectionAlpha = Modifier.graphicsLayer { alpha = letterAlpha(SETTINGS_MARK) }
                item(key = "header_$SETTINGS_MARK") {
                    Text(
                        text = "Settings",
                        style = headerTextStyle,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = sectionAlpha
                            .height(LetterHeaderHeight * style.appScale)
                            .wrapContentHeight(Alignment.CenterVertically)
                            .padding(horizontal = 16.dp)
                    )
                }
                item(key = "launcher_settings") {
                    SettingsRow("Raindrop settings", Icons.Default.Settings, onLauncherSettings, sectionAlpha)
                }
                if (onLauncherInfo != null) {
                    item(key = "launcher_info") {
                        SettingsRow("Raindrop app info", Icons.Default.Info, onLauncherInfo, sectionAlpha)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier) {
    ListRow(label = label, onClick = onClick, onLongClick = null, modifier = modifier) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground)
    }
}

/**
 * Returns the alpha for list entries under a letter: while scrubbing, only the active letter is shown
 * (instantly, no animation); after release the others fade back in. One shared animation for the
 * whole list, and the result is meant to be called in the draw phase (graphicsLayer).
 */
@Composable
private fun rememberLetterAlpha(activeLetter: () -> String?): (String) -> Float {
    val currentActiveLetter by rememberUpdatedState(activeLetter)
    val fadeIn = remember { Animatable(1f) }
    // The letter that stays visible while the rest fades back in
    var lastLetter by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { currentActiveLetter() }.collectLatest { letter ->
            if (letter != null) {
                lastLetter = letter
                fadeIn.snapTo(0f)
            } else {
                fadeIn.animateTo(1f, tween(durationMillis = 300))
            }
        }
    }
    return remember {
        { letter ->
            val active = currentActiveLetter()
            when {
                active != null -> if (active == letter) 1f else 0f
                letter == lastLetter -> 1f
                else -> fadeIn.value
            }
        }
    }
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
