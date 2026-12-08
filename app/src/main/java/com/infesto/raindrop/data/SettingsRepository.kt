package com.infesto.raindrop.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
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
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "launcher_settings")

/**
 * All launcher settings, stored as plain DataStore preferences. Lists are comma-separated strings.
 * The update functions read, transform and write atomically; DataStore skips unchanged writes.
 */
class SettingsRepository(private val context: Context) {
    companion object {
        const val DEFAULT_HOME_ANCHOR = 0.25f
    }

    /** Package names and "folder:<id>" entries, in display order. */
    private val favoritesKey = stringPreferencesKey("favorites_list")
    private val hiddenKey = stringSetPreferencesKey("hidden")
    /** Fraction of the screen height (from the top) where favorites start. */
    private val homeAnchorKey = floatPreferencesKey("home_anchor")
    /** Extra distance (dp) of the favorites and app list from the screen side. */
    private val homeSideInsetKey = floatPreferencesKey("home_side_inset")
    private val showFavoriteLabelsKey = booleanPreferencesKey("home_show_labels")
    /** Whether the alphabet is drawn on the home screen (it stays usable when hidden). */
    private val showHomeIndexKey = booleanPreferencesKey("home_show_index")
    private val showHomeClockKey = booleanPreferencesKey("home_show_clock")
    private val showHomeMediaKey = booleanPreferencesKey("home_show_media")

    // Each folder is stored as plain keys: its id in folderIdsKey, plus a name key and an app list
    private val folderIdsKey = stringSetPreferencesKey("folder_ids")
    private fun folderNameKey(id: String) = stringPreferencesKey("folder_name_$id")
    private fun folderAppsKey(id: String) = stringPreferencesKey("folder_apps_$id")

    // List style. Fonts are FontChoice ids: a built-in font name or "file:<name>"
    private val listFontKey = stringPreferencesKey("list_font") // app names
    private val indexFontKey = stringPreferencesKey("index_font")
    private val iconShapeKey = stringPreferencesKey("icon_shape")
    private val mirroredKey = booleanPreferencesKey("list_mirrored")
    private val appScaleKey = floatPreferencesKey("app_scale")
    private val indexScaleKey = floatPreferencesKey("index_scale")
    private val clockFontKey = stringPreferencesKey("clock_font")
    private val clockScaleKey = floatPreferencesKey("clock_scale")
    private val showDateKey = booleanPreferencesKey("clock_show_date")
    private val dateFormatKey = stringPreferencesKey("date_format")
    private val dateFontKey = stringPreferencesKey("date_font")
    private val dateScaleKey = floatPreferencesKey("date_scale")

    // Theme
    private val themeColorKey = stringPreferencesKey("theme_color")
    // New key: the old "system_bar_icons" values meant the icon color, these mean the bar style
    private val systemBarIconsKey = stringPreferencesKey("system_bar_style")
    private val themeHueKey = floatPreferencesKey("theme_hue")
    private val themeSaturationKey = floatPreferencesKey("theme_saturation")
    private val themeLightnessKey = floatPreferencesKey("theme_lightness")
    private val listBackgroundKey = floatPreferencesKey("list_background")
    /** User-saved colors, comma-separated hex ("#RRGGBB"). */
    private val savedColorsKey = stringPreferencesKey("saved_colors")

    /** Custom app names: one key per renamed app, "app_name_<package>". */
    private val appNamePrefix = "app_name_"
    private fun appNameKey(packageName: String) = stringPreferencesKey(appNamePrefix + packageName)

    private val data = context.dataStore.data

    val favoritesFlow: Flow<List<String>> = data.map { it.list(favoritesKey) }
    val hiddenFlow: Flow<Set<String>> = data.map { it[hiddenKey].orEmpty() }
    val foldersFlow: Flow<List<AppFolder>> = data.map { readFolders(it) }
    val homeAnchorFlow: Flow<Float> = data.map { it[homeAnchorKey] ?: DEFAULT_HOME_ANCHOR }
    val homeSideInsetFlow: Flow<Float> = data.map { it[homeSideInsetKey] ?: 0f }
    val showFavoriteLabelsFlow: Flow<Boolean> = data.map { it[showFavoriteLabelsKey] ?: true }
    val showHomeIndexFlow: Flow<Boolean> = data.map { it[showHomeIndexKey] ?: true }
    val showHomeClockFlow: Flow<Boolean> = data.map { it[showHomeClockKey] ?: false }
    val showHomeMediaFlow: Flow<Boolean> = data.map { it[showHomeMediaKey] ?: false }
    val listStyleFlow: Flow<ListStyle> = data.map { prefs ->
        ListStyle(
            appFont = FontChoice.fromId(prefs[listFontKey]),
            // Until set separately, the alphabet uses the app font (there used to be only one)
            indexFont = FontChoice.fromId(prefs[indexFontKey] ?: prefs[listFontKey]),
            appScale = prefs[appScaleKey] ?: 1f,
            indexScale = prefs[indexScaleKey] ?: 1f,
            iconShape = IconShape.entries.firstOrNull { it.name == prefs[iconShapeKey] } ?: IconShape.SYSTEM,
            mirrored = prefs[mirroredKey] ?: false,
            clockFont = FontChoice.fromId(prefs[clockFontKey]),
            clockScale = prefs[clockScaleKey] ?: 1f,
            showDate = prefs[showDateKey] ?: true,
            dateFormat = DateStyle.entries.firstOrNull { it.name == prefs[dateFormatKey] } ?: DateStyle.TEXT,
            // Until set separately, the date uses the clock font (they used to share one)
            dateFont = FontChoice.fromId(prefs[dateFontKey] ?: prefs[clockFontKey]),
            dateScale = prefs[dateScaleKey] ?: 1f
        )
    }
    val themeFlow: Flow<ThemeSettings> = data.map { prefs ->
        val defaults = ThemeSettings()
        ThemeSettings(
            color = ThemeColor.entries.firstOrNull { it.name == prefs[themeColorKey] } ?: defaults.color,
            systemBarIcons = SystemBarIcons.entries.firstOrNull { it.name == prefs[systemBarIconsKey] }
                ?: defaults.systemBarIcons,
            hue = prefs[themeHueKey] ?: defaults.hue,
            saturation = prefs[themeSaturationKey] ?: defaults.saturation,
            lightness = prefs[themeLightnessKey] ?: defaults.lightness,
            listBackground = prefs[listBackgroundKey] ?: defaults.listBackground
        )
    }
    val savedColorsFlow: Flow<List<String>> = data.map { it.list(savedColorsKey) }
    /** Package name -> custom name. */
    val customNamesFlow: Flow<Map<String, String>> = data.map { prefs ->
        prefs.asMap().entries
            .filter { it.key.name.startsWith(appNamePrefix) }
            .associate { it.key.name.removePrefix(appNamePrefix) to it.value as String }
    }

    suspend fun setHomeAnchor(fraction: Float) = set(homeAnchorKey, fraction)
    suspend fun setHomeSideInset(dp: Float) = set(homeSideInsetKey, dp)
    suspend fun setShowFavoriteLabels(show: Boolean) = set(showFavoriteLabelsKey, show)
    suspend fun setShowHomeIndex(show: Boolean) = set(showHomeIndexKey, show)
    suspend fun setShowHomeClock(show: Boolean) = set(showHomeClockKey, show)
    suspend fun setShowHomeMedia(show: Boolean) = set(showHomeMediaKey, show)

    suspend fun setListStyle(style: ListStyle) {
        context.dataStore.edit {
            it[listFontKey] = style.appFont.id
            it[indexFontKey] = style.indexFont.id
            it[appScaleKey] = style.appScale
            it[indexScaleKey] = style.indexScale
            it[iconShapeKey] = style.iconShape.name
            it[mirroredKey] = style.mirrored
            it[clockFontKey] = style.clockFont.id
            it[clockScaleKey] = style.clockScale
            it[showDateKey] = style.showDate
            it[dateFormatKey] = style.dateFormat.name
            it[dateFontKey] = style.dateFont.id
            it[dateScaleKey] = style.dateScale
        }
    }

    suspend fun setTheme(theme: ThemeSettings) {
        context.dataStore.edit {
            it[themeColorKey] = theme.color.name
            it[systemBarIconsKey] = theme.systemBarIcons.name
            it[themeHueKey] = theme.hue
            it[themeSaturationKey] = theme.saturation
            it[themeLightnessKey] = theme.lightness
            it[listBackgroundKey] = theme.listBackground
        }
    }

    suspend fun updateSavedColors(transform: (List<String>) -> List<String>) {
        context.dataStore.edit { it[savedColorsKey] = transform(it.list(savedColorsKey)).joinToString(",") }
    }

    /** Switches back to the default font wherever [fileName] is chosen (e.g. it was deleted). */
    suspend fun clearFontIfChosen(fileName: String) {
        context.dataStore.edit { prefs ->
            listOf(listFontKey, indexFontKey, clockFontKey, dateFontKey).forEach { key ->
                if (prefs[key] == FontChoice.File(fileName).id) prefs[key] = FontChoice.Default.id
            }
        }
    }

    /** Removes the custom names of apps not in [packageNames] (i.e. uninstalled ones). */
    suspend fun retainCustomNames(packageNames: Set<String>) {
        context.dataStore.edit { prefs ->
            prefs.asMap().keys
                .filter { it.name.startsWith(appNamePrefix) && it.name.removePrefix(appNamePrefix) !in packageNames }
                .forEach { prefs.remove(it) }
        }
    }

    /** Sets a custom name for an app, or removes it when [name] is null. */
    suspend fun setCustomName(packageName: String, name: String?) {
        context.dataStore.edit {
            if (name == null) it.remove(appNameKey(packageName)) else it[appNameKey(packageName)] = name
        }
    }

    suspend fun updateFavorites(transform: (List<String>) -> List<String>) {
        context.dataStore.edit { it[favoritesKey] = transform(it.list(favoritesKey)).joinToString(",") }
    }

    suspend fun updateHidden(transform: (Set<String>) -> Set<String>) {
        context.dataStore.edit { it[hiddenKey] = transform(it[hiddenKey].orEmpty()) }
    }

    suspend fun updateFolders(transform: (List<AppFolder>) -> List<AppFolder>) {
        context.dataStore.edit { writeFolders(it, transform(readFolders(it))) }
    }

    /** Deletes a folder, removes it from favorites and unhides its apps so they return to the main list. */
    suspend fun deleteFolder(folderId: String) {
        context.dataStore.edit { preferences ->
            val folders = readFolders(preferences)
            val apps = folders.firstOrNull { it.id == folderId }?.packageNames.orEmpty()
            writeFolders(preferences, folders.filterNot { it.id == folderId })
            preferences[hiddenKey] = preferences[hiddenKey].orEmpty() - apps.toSet()
            preferences[favoritesKey] =
                (preferences.list(favoritesKey) - LauncherItem.favoriteKey(folderId)).joinToString(",")
        }
    }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }

    private fun Preferences.list(key: Preferences.Key<String>): List<String> =
        this[key].takeUnless { it.isNullOrEmpty() }?.split(",").orEmpty()

    private fun readFolders(preferences: Preferences): List<AppFolder> =
        preferences[folderIdsKey].orEmpty().map { id ->
            AppFolder(id, preferences[folderNameKey(id)].orEmpty(), preferences.list(folderAppsKey(id)))
        }

    private fun writeFolders(preferences: MutablePreferences, folders: List<AppFolder>) {
        val newIds = folders.map { it.id }.toSet()
        // Drop the keys of deleted folders
        (preferences[folderIdsKey].orEmpty() - newIds).forEach { id ->
            preferences.remove(folderNameKey(id))
            preferences.remove(folderAppsKey(id))
        }
        folders.forEach { folder ->
            preferences[folderNameKey(folder.id)] = folder.name
            preferences[folderAppsKey(folder.id)] = folder.packageNames.joinToString(",")
        }
        preferences[folderIdsKey] = newIds
    }
}
