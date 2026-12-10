package com.infesto.raindrop.data.models

/**
 * An entry displayed in an app list: either a single app or a folder of apps.
 */
sealed interface LauncherItem {
    val label: String
    val isFolder: Boolean

    data class App(val app: AppInfo) : LauncherItem {
        override val label: String get() = app.label
        override val isFolder get() = false
    }

    data class Folder(val folder: AppFolder, val apps: List<AppInfo>) : LauncherItem {
        override val label: String get() = folder.label
        override val isFolder get() = true
    }
}
