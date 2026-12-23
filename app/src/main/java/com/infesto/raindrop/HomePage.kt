package com.infesto.raindrop

import android.view.View
import com.infesto.raindrop.ui.CLOCK
import com.infesto.raindrop.ui.HomeConfig
import com.infesto.raindrop.ui.HomeEdit
import com.infesto.raindrop.ui.HomeSettingsScreen
import com.infesto.raindrop.ui.HomeView
import com.infesto.raindrop.ui.ItemCallbacks
import com.infesto.raindrop.ui.MEDIA
import com.infesto.raindrop.ui.MediaView
import com.infesto.raindrop.ui.SettingsScreen
import com.infesto.raindrop.ui.WidgetPlace
import com.infesto.raindrop.ui.homeMenu
import com.infesto.raindrop.util.clamp
import com.infesto.raindrop.util.toId

/** Range the favorites start position can be set to (percent of the screen height from the top). */
private const val HOME_ANCHOR_MIN = 5
private const val HOME_ANCHOR_MAX = 75

/** Maximum extra distance of the favorites and app list from the screen side (percent of the screen width). */
private const val HOME_SIDE_INSET_MAX = 25

/** Favorites position in px: [anchorY] from the top, [sideInset] from the side. */
data class HomePosition(val anchorY: Int, val sideInset: Int) {
	/** Dragged by ([dx], [dy]) px on a [width] x [height] screen, kept within the allowed range. */
	fun movedBy(dx: Int, dy: Int, mirrored: Boolean, width: Int, height: Int): HomePosition {
		// The side inset grows away from the start edge, which is the right edge when mirrored
		val sideDelta = if (mirrored) -dx else dx
		return HomePosition(
			anchorY = (anchorY + dy).clamp(height * HOME_ANCHOR_MIN / 100, height * HOME_ANCHOR_MAX / 100),
			sideInset = (sideInset + sideDelta).clamp(0, width * HOME_SIDE_INSET_MAX / 100)
		)
	}
}

/** The home screen: the favorites (with clock and media), editing them in place and the home menu. */
class HomePage(private val activity: MainActivity, callbacks: ItemCallbacks) {
	val appWidgets = AppWidgets(activity)

	val view: HomeView = HomeView(activity, interactive = true).apply {
		this.callbacks = callbacks
		onBackgroundLongPress = { if (draft == null) showMenu() }
		onWidgetLongPress = { key -> if (draft == null) startWidgetEdit(key) }
		widgetPlace = { key -> savedPlace(key) }
		appWidgetFactory = { id -> appWidgets.createView(id) }
	}

	/** Non-null while editing the favorites: the unsaved position draft. */
	private var draft: HomePosition? = null

	val isEditing get() = draft != null

	private fun savedPosition() =
		HomePosition(activity.model.homeAnchorY(activity.screenHeight), activity.model.homeSideInset)

	/** Where the favorites are: the draft while editing, else the saved position. */
	fun position() = draft ?: savedPosition()

	fun bind(insetTop: Int, insetBottom: Int) {
		val model = activity.model
		val position = position()
		view.bind(
			HomeConfig(
				model.favoriteItems,
				activity.look,
				position.anchorY,
				position.sideInset,
				model.showFavoriteLabels,
				model.showHomeClock,
				model.showHomeMedia,
				model.homeWidgets,
				insetTop,
				insetBottom
			)
		)
	}

	/** Starts editing the favorites (position, order, removal), from the saved position. */
	fun startEditing() = setDraft(savedPosition())

	/** Leaves editing; an unaccepted position is dropped (order and removals are saved right away). */
	fun stopEditing() = setDraft(null)

	val isResizing get() = view.isEditingWidget

	/** Moves and resizes the widget with [key] in place, until it's accepted (or cancelled). */
	private fun startWidgetEdit(key: String) {
		val maxBottom = activity.screenHeight * HOME_ANCHOR_MAX / 100 - activity.insetTop
		val started = view.startWidgetEdit(key, { limits(key, it) }, maxBottom, { place ->
			val gone = key.toId()?.let { it !in activity.model.homeWidgets } ?: false
			if (!gone) {
				val density = activity.resources.displayMetrics.density
				activity.model.setWidgetPlace(key, place?.let { p ->
					IntArray(4) { Math.round(intArrayOf(p.x, p.y, p.width, p.height)[it] / density) }
				})
			}
			widgetEditChanged()
		}) { removeWidget(key) }
		if (started) widgetEditChanged()
	}

	/** Takes the widget with [key] off the home screen (the clock and media controls get turned off). */
	private fun removeWidget(key: String) {
		val model = activity.model
		val id = key.toId()
		if (id != null) {
			appWidgets.remove(id)
		} else {
			model.setWidgetPlace(key, null)
			model.setHomeOptions(
				model.showFavoriteLabels, model.showHomeIndex,
				model.showHomeClock && key != CLOCK, model.showHomeMedia && key != MEDIA
			)
		}
		widgetEditChanged()
	}

	/** The letter index is hidden while a widget is edited (its handles can be under it), and back ends it. */
	private fun widgetEditChanged() {
		activity.updateViews(instant = true)
		activity.updateBack()
	}

	/** [view]'s size limits as the widget editor takes them (see AppWidgets.sizeLimits). */
	private fun limits(key: String, view: View): IntArray {
		val maxHeight = activity.screenHeight / 2
		key.toId()?.let { return appWidgets.sizeLimits(it, view, maxHeight) }
		// The clock and media controls: at least their natural size (the media's buttons)
		view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
		val minWidth = (view as? MediaView)?.minimumContentWidth ?: view.measuredWidth
		val minHeight = view.measuredHeight
		return intArrayOf(minWidth, Int.MAX_VALUE, minHeight, maxOf(minHeight, maxHeight), 0, 0)
	}

	/** Where the user put the widget with [key], in px. */
	private fun savedPlace(key: String): WidgetPlace? {
		val place = activity.model.widgetPlace(key) ?: return null
		val density = activity.resources.displayMetrics.density
		val px = IntArray(4) { Math.round(place[it] * density) }
		return WidgetPlace(px[0], px[1], px[2], px[3])
	}

	/** Ends moving and resizing a widget, dropping the unaccepted change. */
	fun stopResizing() = view.stopWidgetEdit()

	private fun setDraft(position: HomePosition?) {
		val wasEditing = draft != null
		draft = position
		if (position == null) {
			if (wasEditing) {
				view.setEdit(null)
				activity.layoutViews()
			}
		} else {
			val saved = savedPosition()
			view.setEdit(
				HomeEdit(
					onMoveBy = { dx, dy ->
						draft?.let {
							setDraft(it.movedBy(dx, dy, activity.look.style.mirrored, activity.screenWidth, activity.screenHeight))
						}
					},
					onAccept = {
						activity.model.setHomePosition(position.anchorY, position.sideInset)
						setDraft(null)
					},
					// The draft starts at the saved position, so moved == differs from it
					onReset = if (position != saved) ({ setDraft(saved) }) else null,
					onReorder = { activity.model.saveFavoritesOrder(it) },
					onRemove = { activity.model.toggleFavorite(it) }
				)
			)
			activity.layoutViews()
		}
		activity.updateViews(instant = true)
		activity.updateBack()
	}

	private fun showMenu(): Unit = activity.ui().homeMenu(
		onEditPosition = { startEditing() },
		onAddWidget = { appWidgets.pick() },
		onRemoveWidget = view.shownAppWidget?.let { id -> { appWidgets.remove(id) } },
		onHomeSettings = { activity.settings.open(HomeSettingsScreen(activity)) },
		onLauncherSettings = { activity.settings.open(SettingsScreen(activity)) }
	)
}
