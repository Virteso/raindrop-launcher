package com.infesto.raindrop.data

import android.content.Context
import android.content.SharedPreferences
import com.infesto.raindrop.data.models.AppFolder
import com.infesto.raindrop.data.models.DateStyle
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.FontChoice
import com.infesto.raindrop.data.models.IconShape
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.SystemBarIcons
import com.infesto.raindrop.data.models.ThemeColor
import com.infesto.raindrop.data.models.ThemeSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * All launcher settings, stored as plain SharedPreferences. Lists are comma-separated strings.
 * Writes are in-memory and synchronous (saved to disk in the background), so the update functions
 * read, transform and write without races as long as they're called from the main thread.
 */
class SettingsRepository(context: Context) {
    companion object {
        const val DEFAULT_HOME_ANCHOR = 0.25f

        /** Package names and "folder:<id>" entries, in display order. */
        private const val FAVORITES = "favorites_list"
        private const val HIDDEN = "hidden"
        /** Fraction of the screen height (from the top) where favorites start. */
        private const val HOME_ANCHOR = "home_anchor"
        /** Extra distance (dp) of the favorites and app list from the screen side. */
        private const val HOME_SIDE_INSET = "home_side_inset"
        private const val SHOW_FAVORITE_LABELS = "home_show_labels"
        /** Whether the alphabet is drawn on the home screen (it stays usable when hidden). */
        private const val SHOW_HOME_INDEX = "home_show_index"
        private const val SHOW_HOME_CLOCK = "home_show_clock"
        private const val SHOW_HOME_MEDIA = "home_show_media"

        // Each folder is stored as plain keys: its id in FOLDER_IDS, plus a name key and an app list
        private const val FOLDER_IDS = "folder_ids"
        private fun folderNameKey(id: String) = "folder_name_$id"
        private fun folderAppsKey(id: String) = "folder_apps_$id"

        // List style. Fonts are FontChoice ids: a built-in font name or "file:<name>"
        private const val LIST_FONT = "list_font" // app names
        private const val INDEX_FONT = "index_font"
        private const val ICON_SHAPE = "icon_shape"
        private const val MIRRORED = "list_mirrored"
        private const val APP_SCALE = "app_scale"
        private const val INDEX_SCALE = "index_scale"
        private const val CLOCK_FONT = "clock_font"
        private const val CLOCK_SCALE = "clock_scale"
        private const val SHOW_DATE = "clock_show_date"
        private const val DATE_FORMAT = "date_format"
        private const val DATE_FONT = "date_font"
        private const val DATE_SCALE = "date_scale"

        // Theme
        private const val THEME_COLOR = "theme_color"
        private const val SYSTEM_BAR_STYLE = "system_bar_style"
        private const val THEME_HUE = "theme_hue"
        private const val THEME_SATURATION = "theme_saturation"
        private const val THEME_LIGHTNESS = "theme_lightness"
        private const val LIST_BACKGROUND = "list_background"
        /** User-saved colors, comma-separated hex ("#RRGGBB"). */
        private const val SAVED_COLORS = "saved_colors"

        /** Custom app names: one key per renamed app, "app_name_<package>". */
        private const val APP_NAME_PREFIX = "app_name_"
    }

    private val prefs = context.getSharedPreferences("launcher_settings", Context.MODE_PRIVATE)

    /** Bumped after every write so the flows below re-read the preferences. */
    private val changes = MutableStateFlow(0)
    private val data: Flow<SharedPreferences> = changes.map { prefs }

    val favoritesFlow: Flow<List<String>> = data.map { it.list(FAVORITES) }
    val hiddenFlow: Flow<Set<String>> = data.map { it.set(HIDDEN) }
    val foldersFlow: Flow<List<AppFolder>> = data.map { readFolders() }
    val homeAnchorFlow: Flow<Float> = data.map { it.getFloat(HOME_ANCHOR, DEFAULT_HOME_ANCHOR) }
    val homeSideInsetFlow: Flow<Float> = data.map { it.getFloat(HOME_SIDE_INSET, 0f) }
    val showFavoriteLabelsFlow: Flow<Boolean> = data.map { it.getBoolean(SHOW_FAVORITE_LABELS, true) }
    val showHomeIndexFlow: Flow<Boolean> = data.map { it.getBoolean(SHOW_HOME_INDEX, true) }
    val showHomeClockFlow: Flow<Boolean> = data.map { it.getBoolean(SHOW_HOME_CLOCK, false) }
    val showHomeMediaFlow: Flow<Boolean> = data.map { it.getBoolean(SHOW_HOME_MEDIA, false) }
    val listStyleFlow: Flow<ListStyle> = data.map { p ->
        val appFont = p.getString(LIST_FONT, null)
        val clockFont = p.getString(CLOCK_FONT, null)
        ListStyle(
            appFont = FontChoice.fromId(appFont),
            // Until set separately, the alphabet uses the app font
            indexFont = FontChoice.fromId(p.getString(INDEX_FONT, appFont)),
            appScale = p.getFloat(APP_SCALE, 1f),
            indexScale = p.getFloat(INDEX_SCALE, 1f),
            iconShape = IconShape.entries.firstOrNull { it.name == p.getString(ICON_SHAPE, null) } ?: IconShape.SYSTEM,
            mirrored = p.getBoolean(MIRRORED, false),
            clockFont = FontChoice.fromId(clockFont),
            clockScale = p.getFloat(CLOCK_SCALE, 1f),
            showDate = p.getBoolean(SHOW_DATE, true),
            dateFormat = DateStyle.entries.firstOrNull { it.name == p.getString(DATE_FORMAT, null) } ?: DateStyle.TEXT,
            // Until set separately, the date uses the clock font
            dateFont = FontChoice.fromId(p.getString(DATE_FONT, clockFont)),
            dateScale = p.getFloat(DATE_SCALE, 1f)
        )
    }
    val themeFlow: Flow<ThemeSettings> = data.map { p ->
        val defaults = ThemeSettings()
        ThemeSettings(
            color = ThemeColor.entries.firstOrNull { it.name == p.getString(THEME_COLOR, null) } ?: defaults.color,
            systemBarIcons = SystemBarIcons.entries.firstOrNull { it.name == p.getString(SYSTEM_BAR_STYLE, null) }
                ?: defaults.systemBarIcons,
            hue = p.getFloat(THEME_HUE, defaults.hue),
            saturation = p.getFloat(THEME_SATURATION, defaults.saturation),
            lightness = p.getFloat(THEME_LIGHTNESS, defaults.lightness),
            listBackground = p.getFloat(LIST_BACKGROUND, defaults.listBackground)
        )
    }
    val savedColorsFlow: Flow<List<String>> = data.map { it.list(SAVED_COLORS) }
    /** Package name -> custom name. */
    val customNamesFlow: Flow<Map<String, String>> = data.map { p ->
        p.all.entries
            .filter { it.key.startsWith(APP_NAME_PREFIX) }
            .associate { it.key.removePrefix(APP_NAME_PREFIX) to it.value as String }
    }

    fun setHomeAnchor(fraction: Float) = edit { putFloat(HOME_ANCHOR, fraction) }
    fun setHomeSideInset(dp: Float) = edit { putFloat(HOME_SIDE_INSET, dp) }
    fun setShowFavoriteLabels(show: Boolean) = edit { putBoolean(SHOW_FAVORITE_LABELS, show) }
    fun setShowHomeIndex(show: Boolean) = edit { putBoolean(SHOW_HOME_INDEX, show) }
    fun setShowHomeClock(show: Boolean) = edit { putBoolean(SHOW_HOME_CLOCK, show) }
    fun setShowHomeMedia(show: Boolean) = edit { putBoolean(SHOW_HOME_MEDIA, show) }

    fun setListStyle(style: ListStyle) = edit {
        putString(LIST_FONT, style.appFont.id)
        putString(INDEX_FONT, style.indexFont.id)
        putFloat(APP_SCALE, style.appScale)
        putFloat(INDEX_SCALE, style.indexScale)
        putString(ICON_SHAPE, style.iconShape.name)
        putBoolean(MIRRORED, style.mirrored)
        putString(CLOCK_FONT, style.clockFont.id)
        putFloat(CLOCK_SCALE, style.clockScale)
        putBoolean(SHOW_DATE, style.showDate)
        putString(DATE_FORMAT, style.dateFormat.name)
        putString(DATE_FONT, style.dateFont.id)
        putFloat(DATE_SCALE, style.dateScale)
    }

    fun setTheme(theme: ThemeSettings) = edit {
        putString(THEME_COLOR, theme.color.name)
        putString(SYSTEM_BAR_STYLE, theme.systemBarIcons.name)
        putFloat(THEME_HUE, theme.hue)
        putFloat(THEME_SATURATION, theme.saturation)
        putFloat(THEME_LIGHTNESS, theme.lightness)
        putFloat(LIST_BACKGROUND, theme.listBackground)
    }

    fun updateSavedColors(transform: (List<String>) -> List<String>) =
        edit { putList(SAVED_COLORS, transform(prefs.list(SAVED_COLORS))) }

    /** Switches back to the default font wherever [fileName] is chosen (e.g. it was deleted). */
    fun clearFontIfChosen(fileName: String) = edit {
        listOf(LIST_FONT, INDEX_FONT, CLOCK_FONT, DATE_FONT).forEach { key ->
            if (prefs.getString(key, null) == FontChoice.File(fileName).id) putString(key, FontChoice.Default.id)
        }
    }

    /** Removes the custom names of apps not in [packageNames] (i.e. uninstalled ones). */
    fun retainCustomNames(packageNames: Set<String>) {
        val stale = prefs.all.keys.filter {
            it.startsWith(APP_NAME_PREFIX) && it.removePrefix(APP_NAME_PREFIX) !in packageNames
        }
        if (stale.isNotEmpty()) edit { stale.forEach { remove(it) } }
    }

    /** Sets a custom name for an app, or removes it when [name] is null. */
    fun setCustomName(packageName: String, name: String?) = edit {
        if (name == null) remove(APP_NAME_PREFIX + packageName) else putString(APP_NAME_PREFIX + packageName, name)
    }

    fun updateFavorites(transform: (List<String>) -> List<String>) =
        edit { putList(FAVORITES, transform(prefs.list(FAVORITES))) }

    fun updateHidden(transform: (Set<String>) -> Set<String>) =
        edit { putStringSet(HIDDEN, transform(prefs.set(HIDDEN))) }

    fun updateFolders(transform: (List<AppFolder>) -> List<AppFolder>) =
        edit { writeFolders(transform(readFolders())) }

    /** Deletes a folder, removes it from favorites and unhides its apps so they return to the main list. */
    fun deleteFolder(folderId: String) = edit {
        val folders = readFolders()
        val apps = folders.firstOrNull { it.id == folderId }?.packageNames.orEmpty()
        writeFolders(folders.filterNot { it.id == folderId })
        putStringSet(HIDDEN, prefs.set(HIDDEN) - apps.toSet())
        putList(FAVORITES, prefs.list(FAVORITES) - LauncherItem.favoriteKey(folderId))
    }

    private inline fun edit(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        changes.value++
    }

    private fun SharedPreferences.list(key: String): List<String> =
        getString(key, null).takeUnless { it.isNullOrEmpty() }?.split(",").orEmpty()

    /** A copy: the set returned by getStringSet must not be modified. */
    private fun SharedPreferences.set(key: String): Set<String> = getStringSet(key, null).orEmpty().toSet()

    private fun SharedPreferences.Editor.putList(key: String, list: List<String>) =
        putString(key, list.joinToString(","))

    private fun readFolders(): List<AppFolder> =
        prefs.set(FOLDER_IDS).map { id ->
            AppFolder(id, prefs.getString(folderNameKey(id), null).orEmpty(), prefs.list(folderAppsKey(id)))
        }

    private fun SharedPreferences.Editor.writeFolders(folders: List<AppFolder>) {
        val newIds = folders.map { it.id }.toSet()
        // Drop the keys of deleted folders
        (prefs.set(FOLDER_IDS) - newIds).forEach { id ->
            remove(folderNameKey(id))
            remove(folderAppsKey(id))
        }
        folders.forEach { folder ->
            putString(folderNameKey(folder.id), folder.name)
            putList(folderAppsKey(folder.id), folder.packageNames)
        }
        putStringSet(FOLDER_IDS, newIds)
    }
}
