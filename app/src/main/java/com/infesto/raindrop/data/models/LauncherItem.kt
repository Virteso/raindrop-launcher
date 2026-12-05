package com.infesto.raindrop.data.models

/**
 * An entry displayed in an app list: either a single app or a folder of apps.
 */
sealed interface LauncherItem {
    /** Stable key, also used as the favorites entry for this item. */
    val key: String
    val label: String

    data class App(val app: AppInfo) : LauncherItem {
        override val key: String get() = app.packageName
        override val label: String get() = app.label
    }

    data class Folder(val folder: AppFolder, val apps: List<AppInfo>) : LauncherItem {
        override val key: String get() = favoriteKey(folder.id)
        override val label: String get() = folder.name
    }

    companion object {
        /** Prefix used to store folders in the favorites list alongside package names. */
        const val FOLDER_PREFIX = "folder:"

        fun favoriteKey(folderId: String) = FOLDER_PREFIX + folderId
    }
}
