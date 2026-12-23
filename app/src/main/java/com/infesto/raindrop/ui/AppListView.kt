package com.infesto.raindrop.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.View
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import com.infesto.raindrop.R
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.util.items

/** Last entry of the side index: the settings section at the end of the app list. Drawn as a gear. */
const val SETTINGS_MARK = '⚙'

/** First entry of the side index: jumps back to favorites (the home screen). */
const val FAVORITES_MARK = '★'

/** A shortcut in the settings section that ends the A-Z list. */
class ListAction(val label: String, val icon: Int, val onClick: () -> Unit)

/**
 * The list's manage mode: each app gets an eye (shown/hidden) and a star (favorite) button, each
 * folder a star. Keys are package names or folder keys, as in [LauncherItem.key].
 */
class ManageMode(
	val hidden: Set<String>,
	val favorites: List<String>,
	val onToggleHidden: (packageName: String) -> Unit,
	val onToggleFavorite: (key: String) -> Unit
)

/**
 * The A-Z list (letter headers, then a settings section) or, without [withHeaders], the search
 * results. Recycles its rows. Its top and bottom edges fade out, except while scrubbing.
 */
@SuppressLint("ViewConstructor")
class AppListView(context: Context, private val withHeaders: Boolean) : ListView(context) {
	/** A row; the leading spacer is the one entry with nothing set. */
	private class Entry(
		val letter: Char?,
		val item: LauncherItem? = null,
		val action: ListAction? = null,
		val text: String? = null
	) {
		val isSpacer get() = item == null && action == null && text == null
	}

	var look: Look? = null
		set(value) {
			field = value
			invalidateViews()
		}
	var callbacks: ItemCallbacks? = null

	/** Non-null puts the list in manage mode (taps on rows then do nothing). */
	var manage: ManageMode? = null
		set(value) {
			field = value
			adapter.notifyDataSetChanged()
		}

	/** Called once per drag when the user keeps pulling down after reaching the top of the list. */
	var onPullPastTop: (() -> Unit)? = null

	// How far this drag has pulled past the top, in px; [pulled] once [onPullPastTop] ran
	private var pull = 0
	private var pulled = false

	private var entries: List<Entry> = ArrayList()

	/**
	 * Index of each letter group's header; the extra last one is the settings section's.
	 * Index 0 is a spacer, so early letters can be scrolled down to the scrub anchor.
	 */
	var headerIndices: List<Int> = ArrayList()
		private set
	private var leadingSpace = 0
	private var groups: List<Pair<Char, List<LauncherItem>>>? = null

	// Scrubbing: only the active letter is shown; after release the others fade back in
	private var activeLetter: Char? = null
	private var lastLetter: Char? = null
	private var fade = 1f
	private var fadeAnimator: ValueAnimator? = null

	private val adapter = object : BaseAdapter() {
		override fun getCount() = entries.size
		override fun getItem(position: Int) = entries[position]
		override fun getItemId(position: Int) = position.toLong()
		override fun getViewTypeCount() = 3
		override fun getItemViewType(position: Int) = entries[position].let {
			when {
				it.isSpacer -> SPACER
				it.item != null && manage != null -> MANAGE_ROW
				else -> ROW
			}
		}

		override fun areAllItemsEnabled() = false
		override fun isEnabled(position: Int) =
			entries[position].let { it.item != null || it.action != null }

		override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
			val entry = entries[position]
			if (entry.isSpacer) {
				return (convertView ?: View(context)).apply {
					layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, leadingSpace)
				}
			}
			val look = look!!
			val manage = manage
			if (entry.item != null && manage != null) {
				val row = convertView as? ManageRow ?: ManageRow(context)
				row.bind(entry.item, look, manage)
				row.row.letter = entry.letter
				row.alpha = alphaFor(entry.letter)
				return row
			}
			val row = convertView as? ItemRow ?: ItemRow(context)
			when {
				entry.item != null -> row.bindItem(entry.item, look)
				entry.action != null -> row.bindAction(
					entry.action.label,
					actionIcon(entry.action.icon),
					look
				)

				else -> row.bindHeader(entry.text.orEmpty(), look)
			}
			row.letter = entry.letter
			row.alpha = alphaFor(entry.letter)
			return row
		}
	}

	private val actionIcons = HashMap<Int, Drawable>()
	private fun actionIcon(res: Int) =
		actionIcons.getOrPut(res) { context.getDrawable(res)!!.mutate() }

	init {
		divider = null
		dividerHeight = 0
		isVerticalScrollBarEnabled = false
		clipToPadding = false
		cacheColorHint = Color.TRANSPARENT
		isVerticalFadingEdgeEnabled = withHeaders
		overScrollMode = OVER_SCROLL_NEVER
		setAdapter(adapter)
		setOnScrollListener(object : OnScrollListener {
			override fun onScrollStateChanged(view: AbsListView, scrollState: Int) {
				// A new drag
				if (scrollState == OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) {
					pull = 0
					pulled = false
				}
			}

			override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {}
		})
		setOnItemClickListener { _, _, position, _ ->
			val entry = entries[position]
			if (manage != null && entry.item != null) return@setOnItemClickListener
			when (val item = entry.item) {
				is LauncherItem.App -> callbacks?.onApp(item.app)
				is LauncherItem.Folder -> callbacks?.onFolder(item)
				null -> entry.action?.onClick?.invoke()
			}
		}
		setOnItemLongClickListener { _, _, position, _ ->
			when (val item = entries[position].item) {
				is LauncherItem.App -> callbacks?.onAppLong(item.app)
				is LauncherItem.Folder -> callbacks?.onFolderLong(item)
				null -> return@setOnItemLongClickListener false
			}
			true
		}
	}

	// The list reports how far a drag goes past its edges (it doesn't move): pulling down past the top
	// is negative
	override fun overScrollBy(
		deltaX: Int, deltaY: Int, scrollX: Int, scrollY: Int, scrollRangeX: Int, scrollRangeY: Int,
		maxOverScrollX: Int, maxOverScrollY: Int, isTouchEvent: Boolean
	): Boolean {
		// Flings reaching the top don't count
		if (isTouchEvent && !pulled && onPullPastTop != null) {
			pull = maxOf(0, pull - deltaY)
			if (pull > PULL_DISTANCE_DP * resources.displayMetrics.density) {
				pulled = true
				onPullPastTop?.invoke()
			}
		}
		return super.overScrollBy(
			deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY,
			maxOverScrollX, maxOverScrollY, isTouchEvent
		)
	}

	override fun hasOverlappingRendering() = false

	override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
		super.onSizeChanged(w, h, oldw, oldh)
		setFadingEdgeLength((h * 0.1f).toInt())
	}

	/** Search results: entries without headers. */
	fun setItems(items: List<LauncherItem>) {
		entries = items.map { Entry(null, item = it) }
		adapter.notifyDataSetChanged()
	}

	/** The A-Z list; does nothing if unchanged. */
	fun setGroups(
		groups: List<Pair<Char, List<LauncherItem>>>,
		actions: List<ListAction>,
		force: Boolean = false
	) {
		if (!force && groups == this.groups) return
		this.groups = groups
		val list = ArrayList<Entry>()
		val headers = ArrayList<Int>()
		list += Entry(null)
		groups.forEach { (letter, items) ->
			headers += list.size
			list += Entry(letter, text = letter.toString())
			items.forEach { list += Entry(letter, item = it) }
		}
		// Like a letter group (a gear in the alphabet), headed "Settings"
		headers += list.size
		list += Entry(SETTINGS_MARK, text = "Settings")
		actions.forEach { list += Entry(SETTINGS_MARK, action = it) }
		entries = list
		headerIndices = headers
		adapter.notifyDataSetChanged()
	}

	/** Empty space above the first header, so early letters can reach the scrub anchor. */
	fun setLeadingSpace(px: Int) {
		if (px == leadingSpace) return
		leadingSpace = px
		adapter.notifyDataSetChanged()
	}

	/** Hides everything but [letter]'s entries while scrubbing; null fades the rest back in. */
	fun setActiveLetter(letter: Char?) {
		if (letter == activeLetter) return
		activeLetter = letter
		if (letter != null) {
			fadeAnimator?.cancel()
			lastLetter = letter
			fade = 0f
			// The offscreen layer of the edge fade is costly when the list jumps every few frames
			isVerticalFadingEdgeEnabled = false
		} else {
			isVerticalFadingEdgeEnabled = withHeaders
			fadeAnimator = ValueAnimator.ofFloat(0f, 1f).setDuration(300).apply {
				addUpdateListener {
					fade = it.animatedValue as Float
					applyAlpha()
				}
				start()
			}
		}
		applyAlpha()
	}

	private fun alphaFor(letter: Char?): Float {
		val active = activeLetter
		return when {
			letter == null -> 1f
			active != null -> if (active == letter) 1f else 0f
			letter == lastLetter -> 1f
			else -> fade
		}
	}

	private fun applyAlpha() {
		for (i in 0 until childCount) {
			val row = getChildAt(i)
			val letter = (row as? ItemRow ?: (row as? ManageRow)?.row ?: continue).letter
			row.alpha = alphaFor(letter)
		}
	}

	companion object {
		// View types
		private const val SPACER = 0
		private const val ROW = 1
		private const val MANAGE_ROW = 2

		/** How far past the top of the list a drag goes before [onPullPastTop]. */
		private const val PULL_DISTANCE_DP = 40

		/** The settings section's shortcuts; the first one enters or leaves manage mode. */
		fun settingsActions(managing: Boolean, onManage: () -> Unit, onSettings: () -> Unit, onInfo: () -> Unit) = items(
			ListAction("Raindrop settings", R.drawable.ic_settings, onSettings),
			ListAction("Raindrop app info", R.drawable.ic_info, onInfo),
			ListAction(if (managing) "Done managing apps" else "Manage apps", if (managing) R.drawable.ic_check else R.drawable.ic_edit, onManage),
		)
	}
}

/** An app or folder row in manage mode: the row, then its eye (apps only) and star buttons. */
private class ManageRow(context: Context) : LinearLayout(context) {
	val row = ItemRow(context)
	private val eye = button()
	private val star = button()

	init {
		gravity = Gravity.CENTER_VERTICAL
		addView(row, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
		addView(eye)
		addView(star)
	}

	private fun button() = ImageView(context).apply {
		scaleType = ImageView.ScaleType.CENTER
		background = circleRipple()
		layoutParams = LayoutParams(context.dp(48), context.dp(48))
	}

	fun bind(item: LauncherItem, look: Look, manage: ManageMode) {
		row.bindItem(item, look)
		val tint = ColorStateList.valueOf(look.colors.onBackground)
		val app = (item as? LauncherItem.App)?.app
		val hidden = app != null && app.packageName in manage.hidden
		// Hidden apps are only listed here: dimmed
		row.alpha = if (hidden) 0.4f else 1f
		// Stateful icons show the current state, as in the long-press menu (crossed-out eye = hidden)
		eye.visibility = if (app != null) VISIBLE else INVISIBLE
		eye.setImageResource(if (hidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility)
		eye.imageTintList = tint
		eye.contentDescription = if (hidden) "Unhide ${item.label}" else "Hide ${item.label}"
		eye.setOnClickListener { app?.let { manage.onToggleHidden(it.packageName) } }
		val favorite = item.key in manage.favorites
		star.setImageResource(if (favorite) R.drawable.ic_star else R.drawable.ic_star_border)
		star.imageTintList = tint
		star.contentDescription = if (favorite) "Remove ${item.label} from favorites" else "Add ${item.label} to favorites"
		star.setOnClickListener { manage.onToggleFavorite(item.key) }
	}
}
