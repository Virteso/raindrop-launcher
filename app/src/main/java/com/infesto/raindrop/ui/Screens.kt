package com.infesto.raindrop.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.infesto.raindrop.MainActivity
import com.infesto.raindrop.R
import com.infesto.raindrop.data.LauncherModel
import com.infesto.raindrop.util.hasMediaAccess
import com.infesto.raindrop.util.openMediaAccessSettings

/**
 * A settings screen, shown on top of the (hidden) launcher by [MainActivity], which keeps them in a
 * stack: back returns to the one below. Builds its views in code in [render].
 */
abstract class Screen(protected val activity: MainActivity) {
    protected val model: LauncherModel get() = activity.model
    /** Holds whatever [render] builds. */
    val view = FrameLayout(activity)
    private var scrollView: ScrollView? = null
    /** The view drawing the (optionally darkened) screen background, once [scaffold] has run. */
    protected var background: View? = null
        private set

    /** (Re)builds the screen's views from its state. */
    abstract fun render()

    /** The model changed (settings saved, apps installed, ...). */
    open fun onModelChanged() = render()

    /** Shown again after the screen above it closed, or the activity resumed. */
    open fun onShown() = render()

    protected fun dp(value: Int) = activity.dp(value)
    protected fun dpf(value: Float) = activity.dpf(value)

    /** Title bar, [content] and an optional bottom bar, over the optional darkened background. */
    protected fun scaffold(ui: Ui, title: String, content: View, bottomBar: View? = null) {
        val root = ui.vertical()
        root.setBackgroundColor(ui.colors.listBackground)
        background = root
        root.addView(ui.text(title, 22f, singleLine = true).apply {
            setPadding(dp(16), activity.insetTop + dp(18), dp(16), dp(18))
        })
        root.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        if (bottomBar != null) root.addView(bottomBar)
        else content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, activity.insetBottom)
        view.removeAllViews()
        view.addView(root)
    }

    /** Scrolling column of [children]; keeps its scroll position across [render]s. */
    protected fun scrollList(ui: Ui, children: List<View>): View {
        val oldScroll = scrollView?.scrollY ?: 0
        val column = ui.vertical()
        children.forEach { column.addView(it) }
        return ScrollView(activity).apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(column)
            scrollView = this
            post { scrollTo(0, oldScroll) }
        }
    }

    /** Reset on the left (only once something changed), accept on the right. */
    protected fun bottomBar(ui: Ui, changed: Boolean, onReset: () -> Unit, onAccept: () -> Unit): Pair<View, View> {
        val reset = ui.iconButton(R.drawable.ic_refresh, "Reset changes", Ui.ButtonStyle.TONAL, onReset)
        reset.visibility = if (changed) View.VISIBLE else View.INVISIBLE
        val bar = ui.horizontal(
            reset,
            // 0 high: a plain View with WRAP_CONTENT would take all the height it's offered
            View(activity).apply { layoutParams = LinearLayout.LayoutParams(0, 0, 1f) },
            ui.iconButton(R.drawable.ic_check, "Accept", Ui.ButtonStyle.FILLED, onAccept)
        ).apply { setPadding(dp(24), dp(16), dp(24), dp(16) + activity.insetBottom) }
        return bar to reset
    }
}

/** Short text drawn in place of a 24dp icon. */
private fun Ui.textIcon(value: String) = text(value, 12f, typeface = Typeface.DEFAULT_BOLD).apply {
    gravity = Gravity.CENTER
    maxLines = 1
    layoutParams = lp(dp(24), dp(24))
}

class SettingsScreen(activity: MainActivity) : Screen(activity) {
    override fun render() {
        val ui = activity.ui()
        scaffold(ui, "Raindrop Settings", scrollList(ui, listOf(
            ui.menuItem("Favorites", R.drawable.ic_star) { activity.push(FavoritesScreen(activity)) },
            ui.menuItem("Hidden Apps", R.drawable.ic_visibility_off) { activity.push(HiddenAppsScreen(activity)) },
            ui.menuItem("Theme", R.drawable.ic_brush) { activity.push(ThemeScreen(activity)) },
            ui.menuItem("Alphabet", ui.textIcon("Abc")) { activity.push(AlphabetScreen(activity)) },
            ui.menuItem("Apps", R.drawable.ic_apps) { activity.push(AppsScreen(activity)) },
            ui.menuItem("Clock", R.drawable.ic_schedule) { activity.push(ClockScreen(activity)) }
        )))
    }
}

class HomeSettingsScreen(activity: MainActivity) : Screen(activity) {
    // Drafts: shown in the preview, only saved when accepted. The position is edited on the home screen itself.
    private var showLabels = model.showFavoriteLabels
    private var showIndex = model.showHomeIndex
    private var showClock = model.showHomeClock
    private var showMedia = model.showHomeMedia

    override fun render() {
        val ui = activity.ui()
        val changed = showLabels != model.showFavoriteLabels || showIndex != model.showHomeIndex ||
            showClock != model.showHomeClock || showMedia != model.showHomeMedia
        // Rechecked on every render, e.g. on return from the system settings where access is granted
        val mediaAccess = hasMediaAccess(activity)
        val items = ArrayList(listOf(
            homePreview(ui),
            // Opens the home screen with the position bar, where the favorites are dragged into place
            ui.menuItem("Edit favorites position", R.drawable.ic_home) { activity.editHomePosition() },
            ui.switchRow("Show favorite app names", showLabels) { showLabels = it; render() },
            ui.switchRow("Show alphabet on home screen", showIndex) { showIndex = it; render() },
            ui.switchRow("Show clock", showClock) { showClock = it; render() },
            ui.menuItem("Clock style", R.drawable.ic_schedule) { activity.push(ClockScreen(activity)) },
            ui.switchRow("Show media controls", showMedia) {
                showMedia = it
                if (it && !mediaAccess) openMediaAccessSettings(activity)
                render()
            }
        ))
        if (showMedia && !mediaAccess) {
            // Android only shares other apps' media sessions with apps that have notification access
            items += ui.menuItem("Allow notification access (needed for media controls)", R.drawable.ic_notifications) {
                openMediaAccessSettings(activity)
            }
        }
        items += ui.menuItem("Reorder favorites", R.drawable.ic_star) { activity.push(FavoritesScreen(activity)) }
        val (bar, _) = bottomBar(ui, changed, onReset = {
            showLabels = model.showFavoriteLabels
            showIndex = model.showHomeIndex
            showClock = model.showHomeClock
            showMedia = model.showHomeMedia
            render()
        }, onAccept = {
            model.setHomeOptions(showLabels, showIndex, showClock, showMedia)
            activity.closeSettings()
        })
        scaffold(ui, "Home Screen", scrollList(ui, items), bar)
    }

    /** The real home screen (favorites + alphabet) at full screen size, scaled down to 45% width. */
    private fun homePreview(ui: Ui): View {
        val screenW = activity.screenWidth
        val screenH = activity.screenHeight
        val look = activity.look
        val home = HomeView(activity, interactive = false)
        home.bind(HomeConfig(
            model.favoriteItems, look, model.homeAnchorY(screenH), model.homeSideInset, showLabels, showClock, showMedia,
            activity.insetTop, activity.insetBottom
        ))
        val index = SideIndexView(activity).apply {
            interactive = false
            this.look = look
            letters = activity.indexLetters()
            topSpace = model.homeAnchorY(screenH)
            bottomSpace = activity.insetBottom + dp(16)
            lettersVisible = showIndex
            layoutDirection = look.style.layoutDirection
        }
        val frame = ScaledFrame(activity, screenW, screenH).apply {
            addView(home)
            addView(index)
            val radius = dpf(12f)
            foreground = roundRect(Color.TRANSPARENT, radius, ui.colors.outline, dp(1))
            clipToRoundRect(radius)
        }
        val width = ((screenW - dp(32)) * 0.45f).toInt()
        return FrameLayout(activity).apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(frame, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        }
    }
}

/**
 * Lays its children out at [contentWidth] x [contentHeight] px and scales them down uniformly to its
 * own width. Takes no touches, so a preview can't launch anything.
 */
@SuppressLint("ViewConstructor")
class ScaledFrame(context: Context, private val contentWidth: Int, private val contentHeight: Int) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val exactW = MeasureSpec.makeMeasureSpec(contentWidth, MeasureSpec.EXACTLY)
        val exactH = MeasureSpec.makeMeasureSpec(contentHeight, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(exactW, exactH)
        setMeasuredDimension(width, (contentHeight * width.toFloat() / contentWidth).toInt())
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val scale = width.toFloat() / contentWidth
        for (i in 0 until childCount) {
            getChildAt(i).apply {
                layout(0, 0, contentWidth, contentHeight)
                pivotX = 0f
                pivotY = 0f
                scaleX = scale
                scaleY = scale
            }
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = true
}

/** Icon, label and [trailing] buttons: a row of the hidden apps and favorites screens. */
private fun Ui.entryRow(icon: View, label: String, vararg trailing: View) =
    horizontal(icon, space(16), text(label, singleLine = true).weighted(), *trailing).apply {
        setPadding(dp(16), dp(4), dp(8), dp(4))
    }

/** Shown instead of an empty list. */
private fun Ui.emptyNote(value: String) = text(value, 14f, colors.onSurfaceVariant).apply {
    setPadding(dp(16), dp(16), dp(16), dp(16))
}

/** The hidden apps (hidden from their long-press menu), each with a button to show it in the app list again. */
class HiddenAppsScreen(activity: MainActivity) : Screen(activity) {
    override fun render() {
        val ui = activity.ui()
        val rows = model.allApps.filter { it.packageName in model.hidden }.map { app ->
            val icon = IconView(activity, dp(32)).apply {
                style = model.listStyle
                this.app = app
            }
            ui.entryRow(icon, app.label, ui.iconButton(R.drawable.ic_visibility, "Unhide ${app.label}") {
                model.toggleHidden(app.packageName)
            })
        }
        val content = rows.ifEmpty { listOf(ui.emptyNote("No hidden apps. Apps are hidden from their long-press menu.")) }
        scaffold(ui, "Hidden Apps", scrollList(ui, content))
    }
}

/**
 * The favorites (added from an app's or folder's long-press menu) in their home screen order: drag
 * to reorder, or remove.
 */
class FavoritesScreen(activity: MainActivity) : Screen(activity) {
    private val appsByPackage = model.allApps.associateBy { it.packageName }
    /** The displayed favorites order; updated immediately, then saved. */
    private val favorites = model.favorites.toMutableList()
    private val reorder = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private lateinit var ui: Ui

    override fun render() {
        ui = activity.ui()
        (reorder.parent as? ViewGroup)?.removeView(reorder)
        fillReorder()
        scaffold(ui, "Favorites", scrollList(ui, listOf(reorder)))
    }

    // Only this screen changes the favorites meanwhile: rebuilding would interrupt a drag
    override fun onModelChanged() {}

    private fun remove(entry: String) {
        favorites -= entry
        model.saveFavoritesOrder(favorites, removed = entry)
        fillReorder()
    }

    private fun fillReorder() {
        reorder.removeAllViews()
        if (favorites.isEmpty()) reorder.addView(ui.emptyNote("No favorites. Apps and folders are added from their long-press menu."))
        favorites.forEach { entry -> reorderRow(entry)?.let { reorder.addView(it) } }
    }

    @SuppressLint("ClickableViewAccessibility") // the handle is drag-only, with nothing to click
    private fun reorderRow(entry: String): View? {
        val folder = entry.toIntOrNull()?.let { id -> model.folders.find { it.id == id } }
        val app = if (folder == null) appsByPackage[entry] else null
        val label = folder?.label ?: app?.label ?: return null
        val icon = IconView(activity, dp(32)).apply {
            style = model.listStyle
            if (folder != null) {
                folderApps = folder.packageNames.mapNotNull { appsByPackage[it] }
                folderColor = folderBackground(ui.colors)
            } else {
                this.app = app
            }
        }
        val remove = ui.iconButton(R.drawable.ic_delete, "Remove from favorites") { remove(entry) }
            .apply { imageTintList = ColorStateList.valueOf(ui.colors.onSurfaceVariant) }
        // Drag handle: dragging starts immediately here (no long-press)
        val handle = ui.icon(R.drawable.ic_menu, ui.colors.onSurfaceVariant, 48).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            contentDescription = "Drag to reorder"
        }
        val row = ui.entryRow(icon, label, remove, handle)
        handle.setOnTouchListener(ReorderDrag(row, entry))
        return row
    }

    /**
     * Drags [row] vertically. Once it has moved half a row, it swaps with its neighbour (the neighbour's
     * view is moved, so this row keeps the touch) and the offset is corrected by one row height, so the
     * row stays under the finger.
     */
    private inner class ReorderDrag(private val row: View, private val entry: String) : View.OnTouchListener {
        private var lastY = 0f
        private var offset = 0f

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.parent.requestDisallowInterceptTouchEvent(true)
                    row.background = GradientDrawable().apply { setColor(ui.colors.surfaceVariant) }
                    row.z = dp(4).toFloat()
                    offset = 0f
                }
                MotionEvent.ACTION_MOVE -> {
                    offset += event.rawY - lastY
                    val half = row.height / 2f
                    if (offset > half && move(1)) offset -= row.height
                    else if (offset < -half && move(-1)) offset += row.height
                    row.translationY = offset
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    row.background = null
                    row.z = 0f
                    row.translationY = 0f
                }
            }
            lastY = event.rawY
            return true
        }

        /** Moves one slot up (-1) or down (+1); false at either end of the list. */
        private fun move(direction: Int): Boolean {
            val from = favorites.indexOf(entry)
            val to = from + direction
            if (from < 0 || to !in favorites.indices) return false
            favorites.add(to, favorites.removeAt(from))
            model.saveFavoritesOrder(favorites)
            val neighbour = reorder.getChildAt(to)
            reorder.removeView(neighbour)
            reorder.addView(neighbour, from)
            return true
        }
    }
}
