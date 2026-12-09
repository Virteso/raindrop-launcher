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
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.infesto.raindrop.MainActivity
import com.infesto.raindrop.R
import com.infesto.raindrop.data.LauncherModel
import com.infesto.raindrop.data.groupByLetter
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem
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
            ui.menuItem("Manage Favorites", R.drawable.ic_star) { activity.push(ManageFavoritesScreen(activity)) },
            ui.menuItem("Manage Hidden Apps", R.drawable.ic_visibility) { activity.push(ManageHiddenScreen(activity)) },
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
        items += ui.menuItem("Manage Favorites", R.drawable.ic_star) { activity.push(ManageFavoritesScreen(activity)) }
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
            model.favoriteItems, look, model.homeAnchor, model.homeSideInset, showLabels, showClock, showMedia,
            activity.insetTop, activity.insetBottom
        ))
        val index = SideIndexView(activity).apply {
            interactive = false
            this.look = look
            letters = activity.indexLetters()
            topSpace = (screenH * model.homeAnchor).toInt()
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

/** Entries of the favorites/hidden managers' app lists. */
private class CheckEntry(val kind: Int, val text: String? = null, val app: AppInfo? = null) {
    companion object {
        const val TITLE = 0
        const val LETTER = 1
        const val APP = 2
        const val DIVIDER = 3
    }
}

/** A-Z app list with letter headers and a checkbox per app. */
private class CheckListAdapter(
    private val ui: Ui,
    var entries: List<CheckEntry>,
    private val isChecked: (AppInfo) -> Boolean
) : BaseAdapter() {
    override fun getCount() = entries.size
    override fun getItem(position: Int) = entries[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getViewTypeCount() = 4
    override fun getItemViewType(position: Int) = entries[position].kind
    override fun areAllItemsEnabled() = false
    override fun isEnabled(position: Int) = entries[position].kind == CheckEntry.APP

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val entry = entries[position]
        return when (entry.kind) {
            CheckEntry.TITLE -> ui.sectionTitle(entry.text.orEmpty())
            CheckEntry.DIVIDER -> ui.vertical(ui.divider())
            CheckEntry.LETTER -> ((convertView as? TextView) ?: ui.text("", 14f, ui.colors.secondary, Fonts.medium).apply {
                setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8))
            }).apply { text = entry.text }
            else -> {
                val row = convertView as? LinearLayout ?: ui.checkRow("", IconView(ui.context, ui.dp(32)), ui.checkBox(false))
                val app = entry.app!!
                (row.getChildAt(0) as IconView).apply { this.app = app; invalidate() }
                (row.getChildAt(2) as TextView).text = app.label
                (row.getChildAt(3) as CheckBox).isChecked = isChecked(app)
                row
            }
        }
    }
}

private fun appEntries(groups: List<Pair<String, List<AppInfo>>>) = groups.flatMap { (letter, apps) ->
    listOf(CheckEntry(CheckEntry.LETTER, letter)) + apps.map { CheckEntry(CheckEntry.APP, app = it) }
}

private fun checkList(ui: Ui, adapter: CheckListAdapter, header: View?, onToggle: (AppInfo) -> Unit): ListView =
    ListView(ui.context).apply {
        divider = null
        isVerticalScrollBarEnabled = false
        clipToPadding = false
        if (header != null) addHeaderView(header, null, false)
        setAdapter(adapter)
        setOnItemClickListener { _, _, position, _ ->
            adapter.entries.getOrNull(position - headerViewsCount)?.app?.let(onToggle)
        }
    }

class ManageHiddenScreen(activity: MainActivity) : Screen(activity) {
    // Split once on entry so rows don't jump between sections while toggling
    private val apps = model.allApps
    private val initiallyHidden = apps.filter { it.packageName in model.hidden }
    private val visibleGroups = groupByLetter(apps.filter { it.packageName !in model.hidden }) { it.label }
    private var adapter: CheckListAdapter? = null

    override fun render() {
        val ui = activity.ui()
        val entries = ArrayList<CheckEntry>()
        if (initiallyHidden.isNotEmpty()) {
            entries += CheckEntry(CheckEntry.TITLE, "Currently Hidden")
            initiallyHidden.forEach { entries += CheckEntry(CheckEntry.APP, app = it) }
            entries += CheckEntry(CheckEntry.DIVIDER)
        }
        entries += appEntries(visibleGroups)
        val adapter = CheckListAdapter(ui, entries) { it.packageName in model.hidden }.also { adapter = it }
        scaffold(ui, "Manage Hidden Apps", checkList(ui, adapter, null) { model.toggleHidden(it.packageName) })
    }

    override fun onModelChanged() {
        adapter?.notifyDataSetChanged()
    }
}

class ManageFavoritesScreen(activity: MainActivity) : Screen(activity) {
    // Snapshots, so items don't jump around while toggling
    private val apps = model.allApps
    private val appsByPackage = apps.associateBy { it.packageName }
    /** The displayed favorites order; updated immediately, then saved. */
    private val favorites = model.favorites.toMutableList()
    private var adapter: CheckListAdapter? = null
    private val reorder = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private lateinit var ui: Ui

    override fun render() {
        ui = activity.ui()
        (reorder.parent as? ViewGroup)?.removeView(reorder)
        fillReorder()
        val header = ui.vertical(ui.sectionTitle("Reorder Favorites"), reorder, ui.divider(), ui.sectionTitle("Toggle Favorites"))
        val adapter = CheckListAdapter(ui, appEntries(groupByLetter(apps) { it.label })) { it.packageName in favorites }
            .also { adapter = it }
        scaffold(ui, "Manage Favorites", checkList(ui, adapter, header) { toggle(it.packageName) })
    }

    // Only this screen changes the favorites meanwhile: rebuilding would interrupt a drag
    override fun onModelChanged() {}

    private fun toggle(entry: String) {
        val removed = entry in favorites
        if (removed) favorites -= entry else favorites += entry
        model.saveFavoritesOrder(favorites, removed = entry.takeIf { removed })
        fillReorder()
        adapter?.notifyDataSetChanged()
    }

    private fun fillReorder() {
        reorder.removeAllViews()
        if (favorites.isEmpty()) {
            reorder.addView(ui.text("No favorites selected.", 14f).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) })
        }
        favorites.forEach { entry -> reorderRow(entry)?.let { reorder.addView(it) } }
    }

    @SuppressLint("ClickableViewAccessibility") // the handle is drag-only, with nothing to click
    private fun reorderRow(entry: String): View? {
        val folder = if (entry.startsWith(LauncherItem.FOLDER_PREFIX)) {
            model.folders.find { it.id == entry.removePrefix(LauncherItem.FOLDER_PREFIX) }
        } else null
        val app = if (folder == null) appsByPackage[entry] else null
        val label = folder?.name ?: app?.label ?: return null
        val icon = IconView(activity, dp(32)).apply {
            shape = model.listStyle.iconShape
            if (folder != null) {
                folderApps = folder.packageNames.mapNotNull { appsByPackage[it] }
                folderColor = folderBackground(ui.colors)
            } else {
                this.app = app
            }
        }
        val remove = ui.iconButton(R.drawable.ic_delete, "Remove from favorites") { toggle(entry) }
            .apply { imageTintList = ColorStateList.valueOf(ui.colors.onSurfaceVariant) }
        // Drag handle: dragging starts immediately here (no long-press)
        val handle = ui.icon(R.drawable.ic_menu, ui.colors.onSurfaceVariant, 48).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            contentDescription = "Drag to reorder"
        }
        val row = ui.horizontal(icon, ui.space(16), ui.text(label, singleLine = true).weighted(), remove, handle).apply { setPadding(dp(16), dp(4), 0, dp(4)) }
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
