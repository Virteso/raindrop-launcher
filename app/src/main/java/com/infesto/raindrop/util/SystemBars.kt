package com.infesto.raindrop.util

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.WindowInsetsController
import com.infesto.raindrop.data.models.SystemBarIcons

/** Edge to edge: transparent bars over the wallpaper; content is padded by the insets. */
@Suppress("DEPRECATION")
fun Activity.setUpEdgeToEdge() {
	// Creates the decor first: creating it later (in setContentView) re-reads the theme's bar
	// settings, which would turn the navigation bar contrast scrim back on
	window.decorView
	window.statusBarColor = Color.TRANSPARENT
	window.navigationBarColor = Color.TRANSPARENT
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
		window.setDecorFitsSystemWindows(false)
	} else {
		window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
				View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
	}
}

/** Sets the status/navigation bar icon color (the bars themselves stay transparent). */
@Suppress("DEPRECATION")
fun Activity.applySystemBarIcons(setting: SystemBarIcons) {
	val night =
		resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
	val darkIcons = when (setting) {
		SystemBarIcons.DEVICE -> !night
		SystemBarIcons.LIGHT -> true
		SystemBarIcons.DARK -> false
	}
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
		val mask =
			WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
		window.insetsController?.setSystemBarsAppearance(if (darkIcons) mask else 0, mask)
	} else {
		val mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
		val flags = window.decorView.systemUiVisibility and mask.inv()
		window.decorView.systemUiVisibility = if (darkIcons) flags or mask else flags
	}
}
