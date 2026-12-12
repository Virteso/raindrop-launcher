package com.infesto.raindrop

import com.infesto.raindrop.ui.HomeConfig
import com.infesto.raindrop.ui.HomeEdit
import com.infesto.raindrop.ui.HomeSettingsScreen
import com.infesto.raindrop.ui.HomeView
import com.infesto.raindrop.ui.ItemCallbacks
import com.infesto.raindrop.ui.SettingsScreen
import com.infesto.raindrop.ui.homeMenu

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
			anchorY = (anchorY + dy).coerceIn(height * HOME_ANCHOR_MIN / 100, height * HOME_ANCHOR_MAX / 100),
			sideInset = (sideInset + sideDelta).coerceIn(0, width * HOME_SIDE_INSET_MAX / 100)
		)
	}
}

/** The home screen: the favorites (with clock and media), editing them in place and the home menu. */
class HomePage(private val activity: MainActivity, callbacks: ItemCallbacks) {
	val view = HomeView(activity, interactive = true).apply {
		this.callbacks = callbacks
		onBackgroundLongPress = { if (draft == null) showMenu() }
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
				insetTop,
				insetBottom
			)
		)
	}

	/** Starts editing the favorites (position, order, removal), from the saved position. */
	fun startEditing() = setDraft(savedPosition())

	/** Leaves editing; an unaccepted position is dropped (order and removals are saved right away). */
	fun stopEditing() = setDraft(null)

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

	private fun showMenu() = activity.ui().homeMenu(
		onEditPosition = { startEditing() },
		onHomeSettings = { activity.settings.open(HomeSettingsScreen(activity)) },
		onLauncherSettings = { activity.settings.open(SettingsScreen(activity)) }
	)
}
