package com.infesto.raindrop.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.infesto.raindrop.R
import com.infesto.raindrop.data.models.LauncherItem

/** Callbacks for moving the favorites block; non-null puts [HomeView] in edit mode. */
class PositionEdit(
    /** Called with the drag distance in px (physical screen directions, not mirrored). */
    val onMoveBy: (dx: Float, dy: Float) -> Unit,
    val onAccept: () -> Unit,
    /** Shown once the block has been moved; returns it to where it was when editing started. */
    val onReset: (() -> Unit)?
)

/** What the home screen shows. */
data class HomeConfig(
    val items: List<LauncherItem>,
    val look: Look,
    /** Fraction of the screen height (from the top) where the favorites start. */
    val anchor: Float,
    /** Extra distance (dp) from the screen side. */
    val sideInset: Float,
    val showLabels: Boolean,
    /** A clock just above the favorites (it moves with them). */
    val showClock: Boolean,
    /** Controls for playing media, under the clock. */
    val showMedia: Boolean,
    val insetTop: Int,
    val insetBottom: Int
)

/**
 * The home screen: a column of favorites whose first item starts [HomeConfig.anchor] of the screen
 * height down from the top, with the optional clock and media controls just above. Scrolls only
 * when the favorites don't fit below that point. Without [interactive] it's a preview that only draws.
 */
@SuppressLint("ViewConstructor")
class HomeView(context: Context, private val interactive: Boolean) : FrameLayout(context) {
    var callbacks: ItemCallbacks? = null
    /** Long-press on empty space (or the clock/media). */
    var onBackgroundLongPress: () -> Unit = {}

    private var config: HomeConfig? = null
    private val scroll = ScrollView(context).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
    }
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    /** The space above the favorites; the clock and media controls sit at its bottom. */
    private val topBox = FrameLayout(context)
    private val topColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, 0, context.dp(8))
    }
    private val favorites = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var clock: ClockView? = null
    private var media: MediaView? = null
    private val editOverlay = EditOverlay(context)

    init {
        topBox.addView(topColumn, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        content.addView(topBox, lp())
        content.addView(favorites, lp())
        scroll.addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(editOverlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        editOverlay.visibility = GONE
        if (interactive) {
            // Items take their own presses, so this only fires on empty space
            content.setOnLongClickListener { onBackgroundLongPress(); true }
        }
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> placeEditBars() }
    }

    fun bind(config: HomeConfig) {
        val old = this.config
        this.config = config
        val look = config.look
        layoutDirection = look.style.layoutDirection
        content.setPaddingRelative(
            listStartPadding(context, config.sideInset), 0,
            context.dp(SIDE_INDEX_WIDTH), config.insetBottom + context.dp(16)
        )
        topBox.setPadding(0, config.insetTop, 0, 0)
        updateTopSpace()

        if (old == null || old.items != config.items || old.look !== look || old.showLabels != config.showLabels) {
            favorites.removeAllViews()
            config.items.forEach { item ->
                val row = ItemRow(context)
                row.bindItem(item, look, config.showLabels)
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

        if (config.showClock) {
            val clock = clock ?: ClockView(context, interactive).also {
                clock = it
                topColumn.addView(it, 0)
                if (interactive) it.setOnLongClickListener { onBackgroundLongPress(); true }
            }
            clock.setLook(look)
        } else {
            clock?.let { topColumn.removeView(it) }
            clock = null
        }
        if (config.showMedia) {
            val media = media ?: MediaView(context).also {
                media = it
                topColumn.addView(it)
                if (interactive) it.setOnLongClickListener { onBackgroundLongPress(); true }
            }
            media.setLook(look)
        } else {
            media?.let { topColumn.removeView(it) }
            media = null
        }
        editOverlay.colors = look.colors
        favorites.minimumHeight = if (editOverlay.edit != null) rowHeight() else 0
    }

    private fun rowHeight() = (context.dpf(ITEM_ROW_HEIGHT.toFloat()) * (config?.look?.style?.appScale ?: 1f)).toInt()

    private fun updateTopSpace() {
        val config = config ?: return
        // If the clock doesn't fit below the status bar, the space grows instead of cutting it off
        topBox.minimumHeight = (height * config.anchor).toInt()
    }

    fun setEdit(edit: PositionEdit?) {
        editOverlay.setEdit(edit)
        editOverlay.visibility = if (edit != null) VISIBLE else GONE
        // While editing, at least one row high so the side line and handle show without favorites
        favorites.minimumHeight = if (edit != null) rowHeight() else 0
        placeEditBars()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        post { updateTopSpace() }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        placeEditBars()
    }

    private fun placeEditBars() {
        if (editOverlay.edit == null) return
        val top = (favorites.top - scroll.scrollY).toFloat()
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val start = content.paddingStart.toFloat()
        val end = content.paddingEnd.toFloat()
        editOverlay.place(top, top + favorites.height, if (rtl) width - start else start, if (rtl) end else width - end, rtl)
    }
}

/**
 * The favorites position editor: a line on the favorites' top edge with the accept/reset buttons
 * and the up/down handle, and a line on their start edge with a sideways handle.
 */
private class EditOverlay(context: Context) : FrameLayout(context) {
    var edit: PositionEdit? = null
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
    private var lineFrom = 0f
    private var lineTo = 0f

    init {
        setWillNotDraw(false)
    }

    fun setEdit(edit: PositionEdit?) {
        this.edit = edit
        reset?.visibility = if (edit?.onReset != null) VISIBLE else GONE
    }

    // LEFT, not START: place() positions the views with translationX from the left edge, and this
    // overlay is right-to-left when mirrored. The drag handles are drag-only, with nothing to click.
    @SuppressLint("RtlHardcoded", "ClickableViewAccessibility")
    private fun buildButtons(colors: Colors) {
        removeAllViews()
        bar.removeAllViews()
        val ui = Ui(context, colors)
        val gap = context.dp(12)
        reset = ui.iconButton(R.drawable.ic_refresh, "Reset position", Ui.ButtonStyle.TONAL) { edit?.onReset?.invoke() }
        bar.addView(reset)
        bar.addView(ui.iconButton(R.drawable.ic_check, "Accept position", Ui.ButtonStyle.FILLED) { edit?.onAccept?.invoke() }
            .apply { (layoutParams as LinearLayout.LayoutParams).marginStart = gap })
        // Grab and drag to move the favorites up/down (the side line has its own handle)
        bar.addView(ui.iconButton(R.drawable.ic_menu, "Drag to move favorites up or down", Ui.ButtonStyle.FILLED) {}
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
        private var lastX = 0f
        private var lastY = 0f

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.parent.requestDisallowInterceptTouchEvent(true)
                    view.isPressed = true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - lastX
                    val dy = event.rawY - lastY
                    edit?.onMoveBy?.invoke(if (vertical) 0f else dx, if (vertical) dy else 0f)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
	                view.isPressed = false
                }
            }
            lastX = event.rawX
            lastY = event.rawY
            return true
        }
    }

    /** Positions the lines and buttons around the favorites: [top]/[bottom] edges, start/end x. */
    fun place(top: Float, bottom: Float, startX: Float, endX: Float, rtl: Boolean) {
        val d = context.dpf(16f)
        this.top = top
        this.bottom = bottom
        sideX = startX
        // The top line leaves a gap after the corner where the side line would meet it
        lineFrom = if (rtl) endX + d else startX + d
        lineTo = if (rtl) startX - d else endX - d
        // End-aligned (clear of the icons) with the grab button outermost, so it doesn't shift under
        // the finger when the reset button appears mid-drag
        val barEnd = if (rtl) lineFrom + context.dpf(8f) else lineTo - context.dpf(8f)
        bar.translationX = if (rtl) barEnd else barEnd - bar.width
        bar.translationY = top - bar.height / 2f
        sideHandle?.let {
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
        for ((color, half) in listOf(withAlpha(Color.BLACK, 0.6f) to 2 * d, Color.WHITE to d)) {
            paint.color = color
            canvas.drawRect(left, top - half, right, top + half, paint)
            // Starts 16dp below the corner where the top line would meet it
            canvas.drawRect(sideX - half, top + 16 * d, sideX + half, bottom, paint)
        }
    }
}
