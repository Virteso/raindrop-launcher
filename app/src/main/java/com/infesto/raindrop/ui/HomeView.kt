package com.infesto.raindrop.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.infesto.raindrop.R
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.ListAlign
import com.infesto.raindrop.util.items
import com.infesto.raindrop.util.toId

/**
 * Callbacks for editing the favorites in place (moving the block, reordering and removing rows);
 * non-null puts [HomeView] in edit mode.
 */
class HomeEdit(
	/** Called with the drag distance in px (physical screen directions). */
	val onMoveBy: (dx: Int, dy: Int) -> Unit,
	val onAccept: () -> Unit,
	/** Shown once the block has been moved; returns it to where it was when editing started. */
	val onReset: (() -> Unit)?,
	/** The favorites' keys in their new order, once a dragged row is dropped. */
	val onReorder: (keys: List<String>) -> Unit,
	val onRemove: (key: String) -> Unit
)

/** What the home screen shows. */
data class HomeConfig(
	val items: List<LauncherItem>,
	val look: Look,
	/** Where the favorites start (px from the top). */
	val anchorY: Int,
	/** Extra distance (px) from the screen side the favorites are aligned to. */
	val sideInset: Int,
	val showLabels: Boolean,
	/** The clock widget, in the widget section just above the favorites (it moves with them). */
	val showClock: Boolean,
	/** The widget with controls for playing media; shown first whenever something plays. */
	val showMedia: Boolean,
	/** Other apps' widgets (ids), after the clock and media. */
	val appWidgets: List<Int>,
	val insetTop: Int,
	val insetBottom: Int
)

/**
 * The home screen: a column of favorites whose first item starts [HomeConfig.anchorY] px down from
 * the top, with the widget section (clock, media controls, other apps' widgets) just above. Scrolls only
 * when the favorites don't fit below that point. Without [interactive] it's a preview that only draws.
 */
/** Widget keys of the built-in widgets (other apps' widgets go by their id). */
const val CLOCK = "clock"
const val MEDIA = "media"

@SuppressLint("ViewConstructor")
class HomeView(context: Context, private val interactive: Boolean) : FrameLayout(context) {
	var callbacks: ItemCallbacks? = null

	/** Long-press on empty space (or the widgets). */
	var onBackgroundLongPress: () -> Unit = {}

	/** Long-press on a widget, by its key ("clock", "media" or another app's widget id). */
	var onWidgetLongPress: (key: String) -> Unit = {}

	/** Where the user put the widget with this key, if they moved or resized it. */
	var widgetPlace: (key: String) -> WidgetPlace? = { null }

	/** Makes the view of another app's widget; null (e.g. in previews) leaves them out. */
	var appWidgetFactory: ((id: Int) -> View?)? = null

	/** The id of the other app's widget being shown, if one is. */
	val shownAppWidget get() = appWidgetViews.entries.firstOrNull { it.value === widgets.current }?.key

	private var config: HomeConfig? = null
	private val scroll = ScrollView(context).apply {
		isFillViewport = true
		isVerticalScrollBarEnabled = false
		overScrollMode = OVER_SCROLL_NEVER
	}
	private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

	/** The space above the favorites; the widget section sits at its bottom. */
	private val topBox = FrameLayout(context)
	private val widgets = WidgetPager(context).apply { pad(0, 0, 0, 8) }
	private val favorites = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
	private var clock: ClockView? = null
	private var media: MediaView? = null
	private val appWidgetViews = LinkedHashMap<Int, View>()
	private val editOverlay = EditOverlay(context)
	private val editor = WidgetEditor(context)

	/** Whether a widget is being moved or resized. */
	val isEditingWidget get() = editor.target != null

	private val hit = Rect()

	/** Whether the shown widget is at this point on the screen (raw x, y). */
	fun isWidgetAt(x: Float, y: Float): Boolean {
		val view = widgets.current ?: return false
		return view.getGlobalVisibleRect(hit) && hit.contains(x.toInt(), y.toInt())
	}

	/** Whether the favorite rows were built for edit mode (remove button, drag to reorder). */
	private var rowsEditable = false

	init {
		topBox.addView(widgets, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
		content.addView(topBox, lp())
		content.addView(favorites, lp())
		scroll.addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
		addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
		addView(editOverlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
		addView(editor, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
		editOverlay.visibility = GONE
		if (interactive) {
			// Items take their own presses, so this only fires on empty space
			content.setOnLongClickListener { onBackgroundLongPress(); true }
			widgets.setOnLongClickListener { onBackgroundLongPress(); true }
		}
		scroll.setOnScrollChangeListener { _, _, _, _, _ -> placeEditBars() }
	}

	fun bind(config: HomeConfig) {
		val old = this.config
		this.config = config
		val look = config.look
		val align = look.style.homeAlign
		layoutDirection = direction(align == ListAlign.RIGHT)
		content.setListPadding(look.style, align, config.sideInset, 0, config.insetBottom + context.dp(16))
		topBox.setPadding(0, config.insetTop, 0, 0)
		// Widgets can take the whole width, past the favorites' column (and this padding)
		content.clipToPadding = false
		(topBox.layoutParams as MarginLayoutParams).apply {
			leftMargin = -content.paddingLeft
			rightMargin = -content.paddingRight
		}
		// The same on both sides, clear of the letter index
		widgets.inset = context.dp(SIDE_INDEX_WIDTH)
		// The favorites start there, or lower if a widget reaches further down
		widgets.anchor = config.anchorY - config.insetTop

		if (old == null || old.items != config.items || old.look !== look || old.showLabels != config.showLabels ||
			rowsEditable != (editOverlay.edit != null)
		) buildRows()

		if (config.showClock) {
			val clock = clock ?: ClockView(context, interactive).also {
				clock = it
				widgets.addView(it, 0, lp())
				if (interactive) it.setOnLongClickListener { onWidgetLongPress(CLOCK); true }
			}
			clock.setLook(look)
		} else {
			clock?.let { widgets.removeView(it) }
			clock = null
		}
		if (config.showMedia) {
			val media = media ?: MediaView(context).also {
				media = it
				widgets.addView(it, if (clock == null) 0 else 1)
				widgets.preferred = it
				if (interactive) it.setOnLongClickListener { onWidgetLongPress(MEDIA); true }
			}
			media.setLook(look)
		} else {
			media?.let { widgets.removeView(it) }
			media = null
		}
		bindAppWidgets(config.appWidgets, show = old != null)
		clock?.let { widgets.setPlace(it, widgetPlace(CLOCK)) }
		media?.let { widgets.setPlace(it, widgetPlace(MEDIA)) }
		appWidgetViews.forEach { (id, view) -> widgets.setPlace(view, widgetPlace(id.toString())) }
		widgets.dotColor = look.colors.onBackground
		editOverlay.colors = look.colors
		if (editor.colors !== look.colors) editor.colors = look.colors
		favorites.minimumHeight = if (editOverlay.edit != null) rowHeight() else 0
	}

	/**
	 * Starts moving and resizing the widget with [key] ([limits] gives its size limits, see
	 * [WidgetEditor]; its bottom stays above [maxBottom] px from the top of the widget section).
	 * [onDone] gets where it ends up (null: its default place); [onRemove] takes it off the home
	 * screen. False if it isn't shown.
	 */
	fun startWidgetEdit(key: String, limits: (View) -> IntArray, maxBottom: Int, onDone: (WidgetPlace?) -> Unit, onRemove: () -> Unit): Boolean {
		val view = when (key) {
			CLOCK -> clock
			MEDIA -> media
			else -> key.toId()?.let { appWidgetViews[it] }
		} ?: return false
		editor.start(view, widgets, limits(view), maxBottom, onDone, onRemove)
		return true
	}

	/** Ends moving and resizing a widget, keeping where it is. */
	fun stopWidgetEdit() = editor.finish()

	/** Adds and removes the other apps' widgets to match [ids]; with [show], a new one is shown. */
	private fun bindAppWidgets(ids: List<Int>, show: Boolean) {
		val factory = appWidgetFactory ?: return
		appWidgetViews.keys.filter { it !in ids }.forEach { widgets.removeView(appWidgetViews.remove(it)) }
		ids.forEach { id ->
			if (id in appWidgetViews) return@forEach
			val view = factory(id) ?: return@forEach
			if (interactive) (view as? WidgetHostView)?.onLongPress = { onWidgetLongPress(id.toString()) }
			appWidgetViews[id] = view
			widgets.addView(view)
			if (show) widgets.show(view)
		}
	}

	private fun buildRows() {
		val config = config ?: return
		val look = config.look
		rowsEditable = editOverlay.edit != null
		favorites.removeAllViews()
		val ui = Ui(context, look.colors)
		config.items.forEach { item ->
			val row = ItemRow(context)
			row.align = look.style.homeAlign
			row.bindItem(item, look, config.showLabels)
			if (rowsEditable) {
				// The whole row is the drag handle; taps do nothing while editing
				val remove = ui.iconButton(R.drawable.ic_clear, "Remove ${item.label} from favorites", Ui.ButtonStyle.TONAL) {
					editOverlay.edit?.onRemove?.invoke(item.key)
				}
				val line = ui.horizontal().apply {
					gravity = Gravity.CENTER_VERTICAL
					tag = item.key
					addView(row, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
					addView(remove)
					setOnTouchListener(ReorderDrag(this))
				}
				favorites.addView(line, lp())
				return@forEach
			}
			if (interactive) {
				row.background = ripple()
				row.setOnClickListener {
					when (item) {
						is LauncherItem.App -> callbacks?.onApp(item.app)
						is LauncherItem.Folder -> callbacks?.onFolder(item)
					}
				}
				row.setOnLongClickListener {
					when (item) {
						is LauncherItem.App -> callbacks?.onAppLong(item.app)
						is LauncherItem.Folder -> callbacks?.onFolderLong(item)
					}
					true
				}
			}
			favorites.addView(row, lp())
		}
	}

	/**
	 * Drags a favorite [row] vertically. Once it has moved half a row, it swaps with its neighbour
	 * (the neighbour's view is moved, so this row keeps the touch) and the offset is corrected by one
	 * row height. The new order is saved on drop: saving rebuilds the rows, which would end the drag.
	 */
	private inner class ReorderDrag(private val row: View) : OnTouchListener {
		private var lastY = 0
		private var offset = 0
		private var moved = false

		@SuppressLint("ClickableViewAccessibility")
		override fun onTouch(view: View, event: MotionEvent): Boolean {
			when (event.actionMasked) {
				MotionEvent.ACTION_DOWN -> {
					view.parent.requestDisallowInterceptTouchEvent(true)
					config?.let { row.background = roundRect(withAlpha(it.look.colors.surfaceVariant, 0.9f), context.dpf(12f)) }
					row.z = context.dpf(4f)
					offset = 0
				}

				MotionEvent.ACTION_MOVE -> {
					offset += event.rawY.toInt() - lastY
					val half = row.height / 2
					if (offset > half && move(1)) offset -= row.height
					else if (offset < -half && move(-1)) offset += row.height
					row.translationY = offset.toFloat()
				}

				MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
					row.background = null
					row.z = 0f
					row.translationY = 0f
					if (moved) {
						moved = false
						val order = ArrayList<String>()
						for (i in 0 until favorites.childCount) order += favorites.getChildAt(i).tag as String
						editOverlay.edit?.onReorder?.invoke(order)
					}
				}
			}
			lastY = event.rawY.toInt()
			return true
		}

		/** Moves one slot up (-1) or down (+1); false at either end of the list. */
		private fun move(direction: Int): Boolean {
			val from = favorites.indexOfChild(row)
			val to = from + direction
			if (from < 0 || to < 0 || to >= favorites.childCount) return false
			val neighbour = favorites.getChildAt(to)
			favorites.removeView(neighbour)
			favorites.addView(neighbour, from)
			moved = true
			return true
		}
	}

	private fun rowHeight() = config?.let { rowHeight(context, it.look.style) } ?: 0

	fun setEdit(edit: HomeEdit?) {
		editOverlay.setEdit(edit)
		if (rowsEditable != (edit != null)) buildRows()
		editOverlay.visibility = if (edit != null) VISIBLE else GONE
		// While editing, at least one row high so the side line and handle show without favorites
		favorites.minimumHeight = if (edit != null) rowHeight() else 0
		placeEditBars()
	}

	override fun hasOverlappingRendering() = false

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		super.onLayout(changed, left, top, right, bottom)
		placeEditBars()
	}

	private fun placeEditBars() {
		if (editOverlay.edit == null) return
		val top = (favorites.top - scroll.scrollY).toFloat()
		val align = config?.look?.style?.homeAlign
		val rtl = align == ListAlign.RIGHT
		val left = content.paddingLeft.toFloat()
		val right = (width - content.paddingRight).toFloat()
		editOverlay.place(top, top + favorites.height, if (rtl) right else left, if (rtl) left else right, rtl, sideways = align != ListAlign.CENTER)
	}
}

/**
 * The favorites position editor: a line on the favorites' top edge with the accept/reset buttons
 * and the up/down handle, and a line with a sideways handle on the edge they're aligned to (none when
 * centered).
 */
private class EditOverlay(context: Context) : FrameLayout(context) {
	var edit: HomeEdit? = null
		private set
	var colors: Colors? = null
		set(value) {
			if (value != null && value !== field) {
				field = value
				buildButtons(value)
			}
		}

	private val bar = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
	private var reset: View? = null
	private var sideHandle: View? = null
	private val paint = Paint()
	private var top = 0f
	private var bottom = 0f
	private var sideX = 0f
	private var sideways = true
	private var lineFrom = 0f
	private var lineTo = 0f

	init {
		setWillNotDraw(false)
	}

	fun setEdit(edit: HomeEdit?) {
		this.edit = edit
		reset?.visibility = if (edit?.onReset != null) VISIBLE else GONE
	}

	// LEFT, not START: place() positions the views with translationX from the left edge, and this
	// overlay is right-to-left when the favorites are on the right. The drag handles are drag-only, with nothing to click.
	@SuppressLint("RtlHardcoded", "ClickableViewAccessibility")
	private fun buildButtons(colors: Colors) {
		removeAllViews()
		bar.removeAllViews()
		val ui = Ui(context, colors)
		val gap = context.dp(12)
		reset = ui.iconButton(R.drawable.ic_refresh, "Reset position", Ui.ButtonStyle.TONAL) { edit?.onReset?.invoke() }
		bar.addView(reset)
		bar.addView(
			ui.iconButton(R.drawable.ic_check, "Accept position", Ui.ButtonStyle.FILLED) { edit?.onAccept?.invoke() }
				.apply { (layoutParams as LinearLayout.LayoutParams).marginStart = gap })
		// Grab and drag to move the favorites up/down (the side line has its own handle)
		bar.addView(
			ui.iconButton(R.drawable.ic_menu, "Drag to move favorites up or down", Ui.ButtonStyle.FILLED) {}
				.apply {
					(layoutParams as LinearLayout.LayoutParams).marginStart = gap
					setOnTouchListener(DragListener(vertical = true))
				})
		addView(bar, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.LEFT))
		sideHandle = ui.iconButton(R.drawable.ic_menu, "Drag to move favorites sideways", Ui.ButtonStyle.FILLED) {}
			.apply {
				rotation = 90f
				setOnTouchListener(DragListener(vertical = false))
			}
		addView(sideHandle, LayoutParams(context.dp(40), context.dp(40), Gravity.TOP or Gravity.LEFT))
		setEdit(edit)
	}

	private inner class DragListener(private val vertical: Boolean) : OnTouchListener {
		private var lastX = 0
		private var lastY = 0

		@SuppressLint("ClickableViewAccessibility")
		override fun onTouch(view: View, event: MotionEvent): Boolean {
			when (event.actionMasked) {
				MotionEvent.ACTION_DOWN -> {
					view.parent.requestDisallowInterceptTouchEvent(true)
					view.isPressed = true
				}

				MotionEvent.ACTION_MOVE -> {
					val dx = event.rawX.toInt() - lastX
					val dy = event.rawY.toInt() - lastY
					edit?.onMoveBy?.invoke(if (vertical) 0 else dx, if (vertical) dy else 0)
				}

				MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
					view.isPressed = false
				}
			}
			lastX = event.rawX.toInt()
			lastY = event.rawY.toInt()
			return true
		}
	}

	/** Positions the lines and buttons around the favorites: [top]/[bottom] edges, start/end x. The side line only if [sideways]. */
	fun place(top: Float, bottom: Float, startX: Float, endX: Float, rtl: Boolean, sideways: Boolean) {
		this.sideways = sideways
		val d = context.dpf(16f)
		this.top = top
		this.bottom = bottom
		sideX = startX
		// The top line leaves a gap after the corner where the side line would meet it
		lineFrom = if (rtl) endX + d else startX + d
		lineTo = if (rtl) startX - d else endX - d
		// End-aligned (clear of the icons) with the grab button outermost, so it doesn't shift under
		// the finger when the reset button appears mid-drag
		val barInset = context.dpf(48f)
		val barEnd = if (rtl) endX + barInset else endX - barInset
		bar.translationX = if (rtl) barEnd else barEnd - bar.width
		bar.translationY = top - bar.height / 2f
		sideHandle?.let {
			it.visibility = if (sideways) VISIBLE else GONE
			it.translationX = startX - it.width / 2f
			it.translationY = (top + d + bottom) / 2 - it.height / 2f
		}
		invalidate()
	}

	override fun onDraw(canvas: Canvas) {
		if (edit == null) return
		val d = context.dpf(1f)
		val left = minOf(lineFrom, lineTo)
		val right = maxOf(lineFrom, lineTo)
		// White lines with dark edges: visible on both light and dark wallpapers
		for ((color, half) in items(withAlpha(Color.BLACK, 0.6f) to 2 * d, Color.WHITE to d)) {
			paint.color = color
			canvas.drawRect(left, top - half, right, top + half, paint)
			// Starts 16dp below the corner where the top line would meet it
			if (sideways) canvas.drawRect(sideX - half, top + 16 * d, sideX + half, bottom, paint)
		}
	}
}
