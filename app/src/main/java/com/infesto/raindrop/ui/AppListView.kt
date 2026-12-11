package com.infesto.raindrop.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.ListView
import com.infesto.raindrop.R
import com.infesto.raindrop.data.models.LauncherItem

/** Last entry of the side index: the settings section at the end of the app list. Drawn as a gear. */
const val SETTINGS_MARK = '⚙'

/** First entry of the side index: jumps back to favorites (the home screen). */
const val FAVORITES_MARK = '★'

/** A shortcut in the settings section that ends the A-Z list. */
class ListAction(val label: String, val icon: Int, val onClick: () -> Unit)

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

	/** Called once per drag when the user keeps pulling down after reaching the top of the list. */
	var onPullPastTop: (() -> Unit)? = null

	// How far this drag has pulled past the top, in px; [pulled] once [onPullPastTop] ran
	private var pull = 0
	private var pulled = false

	private var entries: List<Entry> = emptyList()

	/**
	 * Index of each letter group's header; the extra last one is the settings section's.
	 * Index 0 is a spacer, so early letters can be scrolled down to the scrub anchor.
	 */
	var headerIndices: List<Int> = emptyList()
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
		override fun getViewTypeCount() = 2
		override fun getItemViewType(position: Int) =
			if (entries[position].isSpacer) SPACER else ROW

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
			val row = convertView as? ItemRow ?: ItemRow(context)
			val look = look!!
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

	// The list reports how far a drag goes past its edges (it shows an edge glow instead of moving):
	// pulling down past the top is negative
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
			val row = getChildAt(i) as? ItemRow ?: continue
			row.alpha = alphaFor(row.letter)
		}
	}

	companion object {
		// View types
		private const val SPACER = 0
		private const val ROW = 1

		/** How far past the top of the list a drag goes before [onPullPastTop]. */
		private const val PULL_DISTANCE_DP = 40

		/** The settings section's shortcuts. */
		fun settingsActions(onSettings: () -> Unit, onInfo: () -> Unit) = listOf(
			ListAction("Raindrop settings", R.drawable.ic_settings, onSettings),
			ListAction("Raindrop app info", R.drawable.ic_info, onInfo)
		)
	}
}
