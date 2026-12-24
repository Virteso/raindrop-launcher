package com.infesto.raindrop.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.infesto.raindrop.R
import com.infesto.raindrop.data.models.ListAlign
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.util.clamp

private const val SCRUBBER_WIDTH = 48
private const val OPPOSITE_SCRUBBER_WIDTH = 24
private const val SCRUBBER_EDGE_INSET = 12
private const val BUBBLE_SIZE = 64

/** Size of the letter under the finger, relative to the others. */
const val ACTIVE_LETTER_SCALE = 1.45f

/** Horizontal space (dp) lists should leave free at the end so they don't sit under the index. */
const val SIDE_INDEX_WIDTH = SCRUBBER_WIDTH + SCRUBBER_EDGE_INSET

/**
 * Sets the side paddings of the favorites or app list, aligned to [align]: room for the scrub strips
 * (the invisible one less the rows' own 16dp padding), plus the user's extra [sideInset] (px) on the
 * side they're aligned to. Centered lists have equal sides and no extra; neither has the app list
 * while the favorites are centered, as the inset is set there.
 */
fun View.setListPadding(style: ListStyle, align: ListAlign, sideInset: Int, top: Int, bottom: Int) {
	val index = context.dp(SIDE_INDEX_WIDTH)
	val opposite = context.dp(OPPOSITE_SCRUBBER_WIDTH + SCRUBBER_EDGE_INSET - 16)
	val center = align == ListAlign.CENTER
	var left = if (style.indexLeft || center) index else opposite
	var right = if (style.indexLeft && !center) opposite else index
	if (style.homeAlign != ListAlign.CENTER) {
		if (align == ListAlign.LEFT) left += sideInset
		if (align == ListAlign.RIGHT) right += sideInset
	}
	setPadding(left, top, right, bottom)
}

/**
 * Full-screen overlay with a vertical letter index on the end edge, an invisible scrub strip on the
 * start edge that works the same way, and a letter bubble that follows the finger while scrubbing.
 * Only the two strips take touches. Mirrors itself in a right-to-left layout.
 *
 * The strips reach to the screen edges; the index itself is drawn inset from the edge. With gesture
 * navigation, the system back gesture still gets touches that start in the outermost ~20dp.
 */
class SideIndexView(context: Context) : View(context) {
	var letters: List<Char> = ArrayList()
		set(value) {
			if (value != field) {
				field = value
				invalidate()
			}
		}

	/** Space (px) above and below the strips. */
	var topSpace = 0
		set(value) {
			field = value; invalidate()
		}
	var bottomSpace = 0
		set(value) {
			field = value; invalidate()
		}

	/** When false the letters are only drawn while touched; the index stays usable either way. */
	var lettersVisible = true
		set(value) {
			field = value; invalidate()
		}
	var look: Look? = null
		set(value) {
			field = value; invalidate()
		}
	var interactive = true

	/** Whether a press at this point on the screen (raw x, y) goes to what's below instead. */
	var passesThrough: (x: Float, y: Float) -> Boolean = { _, _ -> false }

	/** Called when the letter under the finger changes. */
	var onLetter: (index: Int) -> Unit = {}
	var onScrubEnd: () -> Unit = {}

	private var active = -1
	private var fingerY = 0f
	private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
	private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)

	/** One letter for drawText, so drawing makes no strings. */
	private val glyph = CharArray(1)
	private val gear = context.getDrawable(R.drawable.ic_settings)!!.mutate()
	private val density = resources.displayMetrics.density

	private val rtl get() = layoutDirection == LAYOUT_DIRECTION_RTL

	/** Center x of the visible index. */
	private val indexX: Float
		get() {
			val fromEdge = (SCRUBBER_EDGE_INSET + SCRUBBER_WIDTH / 2f) * density
			return if (rtl) fromEdge else width - fromEdge
		}

	/** Whether [x] is in either strip, each running from its screen edge to the strip's inner side. */
	private fun inStrip(x: Float): Boolean {
		val fromStart = if (rtl) width - x else x
		val fromEnd = width - fromStart
		val inset = SCRUBBER_EDGE_INSET * density
		return fromEnd <= inset + SCRUBBER_WIDTH * density || fromStart <= inset + OPPOSITE_SCRUBBER_WIDTH * density
	}

	@SuppressLint("ClickableViewAccessibility")
	override fun onTouchEvent(event: MotionEvent): Boolean {
		if (!interactive) return false
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				if (letters.isEmpty() || event.y < topSpace || event.y > height - bottomSpace || !inStrip(event.x) || passesThrough(event.rawX, event.rawY)) {
					return false
				}
				parent.requestDisallowInterceptTouchEvent(true)
				select(event.y)
			}

			MotionEvent.ACTION_MOVE -> select(event.y)
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
				active = -1
				invalidate()
				onScrubEnd()
			}
		}
		return true
	}

	// Both strips have the same top/bottom, so a height maps to the same letter in either
	private fun select(y: Float) {
		val h = height - topSpace - bottomSpace
		if (h <= 0 || letters.isEmpty()) return
		fingerY = (y - topSpace).clamp(0f, h.toFloat())
		val index = (fingerY / h * letters.size).toInt().clamp(0, letters.lastIndex)
		invalidate()
		if (index != active) {
			active = index
			performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
			onLetter(index)
		}
	}

	override fun onDraw(canvas: Canvas) {
		val look = look ?: return
		val colors = look.colors
		val n = letters.size
		if (n == 0) return
		if (lettersVisible || active >= 0) {
			val small = context.spf(look.style.indexSize.toFloat())
			// Spread evenly: equal gaps around and between the letters
			val itemHeight = small * 1.2f
			val available = height - topSpace - bottomSpace
			val gap = (available - n * itemHeight) / (n + 1)
			val x = indexX
			letters.forEachIndexed { i, letter ->
				val isActive = i == active
				val size = if (isActive) small * ACTIVE_LETTER_SCALE else small
				val color = if (isActive) colors.primary else withAlpha(colors.onBackground, 0.7f)
				val y = topSpace + gap * (i + 1) + itemHeight * (i + 0.5f)
				if (letter == SETTINGS_MARK) {
					// About as tall as a letter of the same font size
					drawGear(canvas, x, y, size * 1.2f, color)
				} else {
					paint.textSize = size
					paint.typeface = if (isActive) look.indexFontBold else look.indexFont
					paint.color = color
					drawLetter(canvas, letter, x, y)
				}
			}
		}

		// Letter bubble next to the alphabet (whichever strip is used), following the finger
		val letter = letters.getOrNull(active) ?: return
		val radius = BUBBLE_SIZE * density / 2
		val fromEdge = (SIDE_INDEX_WIDTH + 8) * density + radius
		val cx = if (rtl) fromEdge else width - fromEdge
		val cy = topSpace + fingerY
		bubblePaint.color = withAlpha(colors.primaryContainer, 0.9f)
		canvas.drawCircle(cx, cy, radius, bubblePaint)
		if (letter == SETTINGS_MARK) {
			drawGear(canvas, cx, cy, 32 * density, colors.onPrimaryContainer)
		} else {
			paint.textSize = context.spf(32f)
			paint.typeface = look.indexFontBold
			paint.color = colors.onPrimaryContainer
			drawLetter(canvas, letter, cx, cy)
		}
	}

	/** [letter] in [paint], centered on [cx], [cy]. */
	private fun drawLetter(canvas: Canvas, letter: Char, cx: Float, cy: Float) {
		glyph[0] = letter
		canvas.drawText(glyph, 0, 1, cx, cy - (paint.ascent() + paint.descent()) / 2, paint)
	}

	private fun drawGear(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
		val half = size / 2
		gear.setBounds(Math.round(cx - half), Math.round(cy - half), Math.round(cx + half), Math.round(cy + half))
		gear.setTint(color)
		gear.draw(canvas)
	}
}
