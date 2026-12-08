package com.infesto.raindrop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val ScrubberWidth = 48.dp
private val OppositeScrubberWidth = 24.dp
private val ScrubberEdgeInset = 12.dp
private val BubbleSize = 64.dp

/** Horizontal space lists should leave free at the end so they don't sit under the index. */
val SideIndexWidth = ScrubberWidth + ScrubberEdgeInset

/** Horizontal space lists should leave free at the start for the (invisible) opposite scrub strip. */
val SideIndexOppositeWidth = OppositeScrubberWidth + ScrubberEdgeInset

/**
 * Start padding for the favorites and app list: room for the opposite scrub strip (beyond the rows'
 * own 16dp padding) plus the user's extra [sideInset] (dp).
 */
fun listStartPadding(sideInset: Float): Dp = (SideIndexOppositeWidth - 16.dp).coerceAtLeast(0.dp) + sideInset.dp

/**
 * Full-screen overlay with a vertical letter index on the end edge, an invisible scrub strip on the
 * start edge that works the same way, and a letter bubble that follows the finger while scrubbing.
 * Only the two strips receive touches. Uses start/end, so a right-to-left layout mirrors it.
 *
 * The strips are inset from the screen edges: touches in the outermost ~20dp are claimed by
 * the system back gesture when gesture navigation is enabled.
 */
@Composable
fun SideIndex(
    letters: List<String>,
    top: Dp,
    bottom: Dp,
    /** Called when the letter under the finger changes. */
    onLetterSelected: (index: Int) -> Unit,
    onScrubEnd: () -> Unit,
    modifier: Modifier = Modifier,
    /** When false the letters are only drawn while touched; the index stays usable either way. */
    lettersVisible: Boolean = true
) {
    val haptics = LocalHapticFeedback.current
    var activeIndex by remember { mutableStateOf<Int?>(null) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    val currentOnLetterSelected by rememberUpdatedState(onLetterSelected)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)

    // Both strips have the same top/bottom, so a height maps to the same letter in either
    fun Modifier.scrubbing() = pointerInput(letters) {
        awaitEachGesture {
            fun select(rawY: Float) {
                if (letters.isEmpty() || size.height == 0) return
                fingerY = rawY.coerceIn(0f, size.height.toFloat())
                val index = (fingerY / size.height * letters.size).toInt()
                    .coerceIn(0, letters.lastIndex)
                if (index != activeIndex) {
                    activeIndex = index
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnLetterSelected(index)
                }
            }

            val down = awaitFirstDown()
            down.consume()
            select(down.position.y)

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                change.consume()
                select(change.position.y)
            }

            activeIndex = null
            currentOnScrubEnd()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = top, bottom = bottom, end = ScrubberEdgeInset)
                .fillMaxHeight()
                .width(ScrubberWidth)
                .graphicsLayer { alpha = if (lettersVisible || activeIndex != null) 1f else 0f }
                .scrubbing(),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            letters.forEachIndexed { index, letter ->
                IndexLetter(letter, isActive = index == activeIndex)
            }
        }
        Spacer(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = top, bottom = bottom, start = ScrubberEdgeInset)
                .fillMaxHeight()
                .width(OppositeScrubberWidth)
                .scrubbing()
        )

        // Letter bubble next to the alphabet (whichever strip is used), following the finger
        // (position read in the layout phase)
        activeIndex?.let { letters.getOrNull(it) }?.let { letter ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = SideIndexWidth + 8.dp)
                    .offset { IntOffset(0, (top.toPx() + fingerY - BubbleSize.toPx() / 2).roundToInt()) }
                    .size(BubbleSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)),
                contentAlignment = Alignment.Center
            ) {
                if (letter == SETTINGS_MARK) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(32.dp)
                    )
                } else {
                    Text(
                        text = letter,
                        fontSize = 32.sp,
                        fontFamily = LocalListStyle.current.indexFont.fontFamily,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

/** Separate (skippable) composable so a letter change only recomposes the old and new active letter. */
@Composable
internal fun IndexLetter(letter: String, isActive: Boolean) {
    val style = LocalListStyle.current
    val fontSize = (if (isActive) 16.sp else 11.sp) * style.indexScale
    val color = if (isActive) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
    if (letter == SETTINGS_MARK) {
        // About as tall as a letter of the same font size
        Icon(
            Icons.Default.Settings,
            contentDescription = "Settings",
            tint = color,
            modifier = Modifier.size(with(LocalDensity.current) { fontSize.toDp() } * 1.2f)
        )
    } else {
        Text(
            text = letter,
            fontSize = fontSize,
            fontFamily = style.indexFont.fontFamily,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
            color = color
        )
    }
}
