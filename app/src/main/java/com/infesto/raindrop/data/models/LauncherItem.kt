package com.infesto.raindrop.data.models

import com.infesto.raindrop.util.Data
import com.infesto.raindrop.util.Labeled

/**
 * An entry displayed in an app list: either a single app or a folder of apps.
 */
sealed class LauncherItem : Data(), Labeled {
	/** How it's stored in the favorites: the package name, or the folder id (never a package name). */
	abstract val key: String

	data class App(val app: AppInfo) : LauncherItem() {
		override val label: String get() = app.label
		override val key: String get() = app.packageName
	}

	data class Folder(val folder: AppFolder, val apps: List<AppInfo>) : LauncherItem() {
		override val label: String get() = folder.label
		override val key: String get() = folder.id.toString()
	}
}
