package com.infesto.raindrop

import android.view.View
import android.widget.FrameLayout
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.ui.Popups
import com.infesto.raindrop.ui.Screen
import com.infesto.raindrop.ui.hideKeyboard
import java.util.Collections

/**
 * The settings screen, a stack shown over the [launcher]. The launcher stays laid out (only
 * hidden) under them, so leaving the settings is instant.
 */
class SettingsPage(private val activity: MainActivity, private val launcher: View) {
	val view = FrameLayout(activity)
	private val screens = ArrayList<Screen>()

	val isOpen get() = screens.isNotEmpty()

	/** Opens [screen] as the only settings screen, from wherever the launcher is. */
	fun open(screen: Screen) {
		Popups.dismissAll()
		activity.setState(LauncherState.MAIN)
		activity.home.stopEditing()
		close()
		push(screen)
	}

	fun push(screen: Screen) {
		screens.lastOrNull()?.view?.visibility = View.GONE
		screens += screen
		view.addView(screen.view)
		screen.render()
		launcher.visibility = View.INVISIBLE
		activity.updateBack()
	}

	/** Goes back one screen; from the last one back to the home screen. */
	fun pop() {
		val screen = screens.removeLastOrNull() ?: return
		view.removeView(screen.view)
		screen.onLeave()
		val below = screens.lastOrNull()
		if (below == null) {
			launcher.visibility = View.VISIBLE
			activity.setState(LauncherState.MAIN)
		} else {
			below.view.visibility = View.VISIBLE
			below.onShown()
		}
		view.hideKeyboard()
		activity.updateBack()
	}

	fun close() {
		val left = ArrayList(screens)
		Collections.reverse(left)
		screens.clear()
		left.forEach { it.onLeave() }
		view.removeAllViews()
		launcher.visibility = View.VISIBLE
		view.hideKeyboard()
		activity.updateBack()
	}

	/** Re-renders every screen, e.g. after the insets changed. */
	fun render() = screens.forEach { it.render() }

	fun onModelChanged() = screens.lastOrNull()?.onModelChanged()

	fun onShown() = screens.lastOrNull()?.onShown()
}
