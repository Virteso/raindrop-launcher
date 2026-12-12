package com.infesto.raindrop.util

import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import android.view.WindowInsetsController
import com.infesto.raindrop.data.models.SystemBarIcons

/** Edge to edge: the launcher draws under the system bars, which the theme makes transparent; content is padded by the insets. */
fun Activity.setUpEdgeToEdge() {
	window.decorView
	window.isNavigationBarContrastEnforced = false
	// From Android 15 apps targeting it are always edge to edge (and the call is deprecated)
	if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
		@Suppress("DEPRECATION")
		window.setDecorFitsSystemWindows(false)
	}
}

/** Sets the status/navigation bar icon color (the bars themselves stay transparent). */
fun Activity.applySystemBarIcons(setting: SystemBarIcons) {
	val night =
		resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
	val darkIcons = when (setting) {
		SystemBarIcons.DEVICE -> !night
		SystemBarIcons.LIGHT -> true
		SystemBarIcons.DARK -> false
	}
	val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
	window.insetsController?.setSystemBarsAppearance(if (darkIcons) mask else 0, mask)
}
