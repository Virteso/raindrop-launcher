package com.infesto.raindrop

import android.view.View
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.ui.AppListView
import com.infesto.raindrop.ui.Colors
import com.infesto.raindrop.ui.FAVORITES_MARK
import com.infesto.raindrop.ui.ItemCallbacks
import com.infesto.raindrop.ui.Look
import com.infesto.raindrop.ui.ManageMode
import com.infesto.raindrop.ui.SETTINGS_MARK
import com.infesto.raindrop.ui.SIDE_INDEX_WIDTH
import com.infesto.raindrop.ui.SettingsScreen
import com.infesto.raindrop.ui.SideIndexView
import com.infesto.raindrop.ui.dp
import com.infesto.raindrop.ui.layoutDirection
import com.infesto.raindrop.ui.listStartPadding
import com.infesto.raindrop.ui.rowHeight
import com.infesto.raindrop.util.openAppSettings

/**
 * The A-Z app list and the side index. Scrubbing the index switches between the favorites (its
 * first entry) and the list, scrolled so the letter's first app sits at the favorites' anchor.
 */
class AppListPage(private val activity: MainActivity, callbacks: ItemCallbacks) {
	val list = AppListView(activity, withHeaders = true).apply {
		this.callbacks = callbacks
		// Pulling down past the first letter goes back to the favorites, except while managing the list
		// (leave that with back or home)
		onPullPastTop = {
			if (activity.state == LauncherState.ALL_APPS && !isManaging) activity.setState(LauncherState.MAIN)
		}
	}

	/** Separate from the list so a drag isn't interrupted when the index switches views. */
	val sideIndex = SideIndexView(activity).apply {
		// Lambdas rather than function references (::onScrub), which pull in Kotlin's reflection classes
		onLetter = { onScrub(it) }
		onScrubEnd = { endScrub() }
		z = 3f
	}

	/** Index entry under the finger while scrubbing. */
	var scrubLetter: Char? = null
		private set

	/** The side index entries: favorites, the letters, settings. */
	var letters: List<Char> = emptyList()
		private set

	/** Where the favorites start (px from the top); scrubbing puts each letter's first app here. */
	private var anchorY = 0

	/** Manage mode: every app (hidden ones too) with eye and star buttons to hide or favorite it. */
	var isManaging = false
		private set

	fun startManaging() = setManaging(true)

	fun stopManaging() = setManaging(false)

	private fun setManaging(managing: Boolean) {
		if (managing == isManaging) return
		isManaging = managing
		update(force = true)
		activity.updateBack()
	}

	fun applyLook(look: Look, colors: Colors) {
		list.layoutDirection = look.style.layoutDirection
		sideIndex.layoutDirection = look.style.layoutDirection
		list.look = look
		sideIndex.look = look
		// Optional black layer behind the app list
		list.setBackgroundColor(colors.listBackground)
	}

	/** Rebuilds the list and index from the model; [force] also when the groups are unchanged. */
	fun update(force: Boolean) {
		val model = activity.model
		val groups = if (isManaging) model.letterGroupsWithHidden() else model.letterGroups
		list.manage = if (isManaging) ManageMode(
			model.hidden,
			model.favorites,
			onToggleHidden = { model.toggleHidden(it) },
			onToggleFavorite = { model.toggleFavorite(it) }
		) else null
		list.setGroups(
			groups,
			AppListView.settingsActions(
				isManaging,
				onManage = { setManaging(!isManaging) },
				onSettings = { activity.settings.open(SettingsScreen(activity)) },
				onInfo = { openAppSettings(activity, activity.packageName) }
			),
			force = force
		)
		letters = listOf(FAVORITES_MARK) + groups.map { it.first } + SETTINGS_MARK
		sideIndex.letters = letters
	}

	fun layout(anchorY: Int, sideInset: Int, insetTop: Int, insetBottom: Int) {
		this.anchorY = anchorY
		val listTop = insetTop + activity.dp(16)
		list.setPaddingRelative(
			listStartPadding(activity, sideInset),
			listTop,
			activity.dp(SIDE_INDEX_WIDTH),
			insetBottom + activity.dp(16)
		)
		// Space above the first letter so that, unscrolled, its first app sits at the anchor too
		// (the same place scrubbing puts every letter's first app)
		val headerHeight = rowHeight(activity, activity.model.listStyle.appScale, header = true)
		list.setLeadingSpace((anchorY - listTop - headerHeight).coerceAtLeast(0))
		// Starts on the favorites' top edge, leaving the area above free like on the home screen
		sideIndex.topSpace = anchorY
		sideIndex.bottomSpace = insetBottom + activity.dp(16)
	}

	fun showIndex(visible: Boolean, lettersVisible: Boolean) {
		sideIndex.visibility = if (visible) View.VISIBLE else View.GONE
		sideIndex.lettersVisible = lettersVisible
	}

	private fun onScrub(scrubbed: Int) {
		// While managing, the favorites entry stays on the list: it acts as the first letter
		val index = if (isManaging) scrubbed.coerceAtLeast(1) else scrubbed
		val letter = letters.getOrNull(index) ?: return
		scrubLetter = letter
		list.setActiveLetter(letter)
		if (index == 0) {
			activity.setState(LauncherState.MAIN)
		} else {
			// Put the letter's (or settings section's) first entry (header + 1) at the anchor. The
			// list clamps at its end when it's too short.
			list.headerIndices.getOrNull(index - 1)?.let {
				list.setSelectionFromTop(it + 1, anchorY - list.paddingTop)
			}
			activity.setState(LauncherState.ALL_APPS)
		}
		activity.updateViews(instant = true)
	}

	private fun endScrub() {
		scrubLetter = null
		list.setActiveLetter(null)
		activity.updateViews(instant = true)
	}
}
