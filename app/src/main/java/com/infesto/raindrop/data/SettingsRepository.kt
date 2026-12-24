// (size) values(), not entries: entries pulls in Kotlin's EnumEntries list classes
@file:Suppress("EnumValuesSoftDeprecate")

package com.infesto.raindrop.data

import android.content.Context
import android.content.SharedPreferences
import android.text.TextUtils
import com.infesto.raindrop.data.models.AppFolder
import com.infesto.raindrop.data.models.DateStyle
import com.infesto.raindrop.data.models.FontChoice
import com.infesto.raindrop.data.models.IconShape
import com.infesto.raindrop.data.models.ListAlign
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.SystemBarIcons
import com.infesto.raindrop.data.models.ThemeSettings
import com.infesto.raindrop.util.items
import com.infesto.raindrop.util.toId
import com.infesto.raindrop.util.without

/**
 * All launcher settings, stored as plain SharedPreferences. Lists are comma-separated strings.
 * Writes are in-memory and synchronous (saved to disk in the background), so callers can read,
 * transform and write without races as long as they do it on the main thread.
 * [onChange] is called after every write.
 */
class SettingsRepository(context: Context, private val onChange: () -> Unit) {
	companion object {
		/** Unset: the favorites start a quarter of the screen height down. */
		const val DEFAULT_HOME_ANCHOR = -1

		/** Package names and folder ids (package names are never numbers), in display order. */
		private const val FAVORITES = "favorites_list"
		private const val HIDDEN = "hidden"

		/** Where favorites start, in px from the top of the screen. */
		private const val HOME_ANCHOR = "home_anchor_px"

		/** Extra distance of the favorites and app list from the screen side, in px. */
		private const val HOME_SIDE_INSET = "home_side_inset_px"
		private const val SHOW_FAVORITE_LABELS = "home_show_labels"

		/** Whether the alphabet is drawn on the home screen (it stays usable when hidden). */
		private const val SHOW_HOME_INDEX = "home_show_index"
		private const val SHOW_HOME_CLOCK = "home_show_clock"
		private const val SHOW_HOME_MEDIA = "home_show_media"

		/** Ids of the other apps' widgets in the home screen's widget section, in order. */
		private const val HOME_WIDGETS = "home_widgets"
		private const val WIDGET_PLACE_PREFIX = "widget_place_"

		/** Whether the first-open notification access (media controls) prompt was shown. */
		private const val MEDIA_PROMPT_SHOWN = "media_prompt_shown"

		// Each folder is stored as plain keys: its id in FOLDER_IDS, plus a name key and an app list
		private const val FOLDER_IDS = "folder_ids"
		private fun folderNameKey(id: Int) = "folder_name_$id"
		private fun folderAppsKey(id: Int) = "folder_apps_$id"

		// List style. Fonts are FontChoice ids: a built-in font name or "file:<name>"
		private const val LIST_FONT = "list_font" // app names
		private const val INDEX_FONT = "index_font"
		private const val ICON_SHAPE = "icon_shape"
		private const val ICON_ROUNDNESS = "icon_roundness"
		private const val ICON_RIGHT = "icon_right"
		private const val INDEX_LEFT = "index_left"
		private const val HOME_ALIGN = "home_align"
		private const val LIST_ALIGN = "list_align"

		/** Replaced by the four above; still their default. */
		private const val OLD_MIRRORED = "list_mirrored"
		private const val ICON_SIZE = "icon_size" // dp
		private const val TEXT_SIZE = "text_size" // sp
		private const val ROW_SPACING = "row_spacing" // dp
		private const val INDEX_SIZE = "index_size" // sp
		private const val CLOCK_FONT = "clock_font"
		private const val CLOCK_SIZE = "clock_size" // sp
		private const val SHOW_DATE = "clock_show_date"
		private const val DATE_FORMAT = "date_format"
		private const val DATE_FONT = "date_font"
		private const val DATE_SIZE = "date_size" // sp

		// Theme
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

	fun favorites(): List<String> = prefs.list(FAVORITES)
	fun hidden(): Set<String> = prefs.set(HIDDEN)
	fun folders(): List<AppFolder> = readFolders()
	fun homeAnchor(): Int = prefs.getInt(HOME_ANCHOR, DEFAULT_HOME_ANCHOR)
	fun homeSideInset(): Int = prefs.getInt(HOME_SIDE_INSET, 0)
	fun showFavoriteLabels(): Boolean = prefs.getBoolean(SHOW_FAVORITE_LABELS, true)
	fun showHomeIndex(): Boolean = prefs.getBoolean(SHOW_HOME_INDEX, true)
	fun showHomeClock(): Boolean = prefs.getBoolean(SHOW_HOME_CLOCK, false)
	fun showHomeMedia(): Boolean = prefs.getBoolean(SHOW_HOME_MEDIA, false)
	fun homeWidgets(): List<Int> = prefs.list(HOME_WIDGETS).mapNotNull { it.toId() }
	fun mediaPromptShown(): Boolean = prefs.getBoolean(MEDIA_PROMPT_SHOWN, false)
	fun listStyle(): ListStyle {
		val p = prefs
		val appFont = p.getString(LIST_FONT, null)
		val clockFont = p.getString(CLOCK_FONT, null)
		val iconSize = size(ICON_SIZE, "app_scale", ListStyle.DEFAULT_ICON_SIZE)
		val mirrored = p.getBoolean(OLD_MIRRORED, false)
		return ListStyle(
			appFont = FontChoice.fromId(appFont),
			// Until set separately, the alphabet uses the app font
			indexFont = FontChoice.fromId(p.getString(INDEX_FONT, appFont)),
			iconSize = iconSize,
			// Until set separately, these follow the icon size (as they always did before)
			textSize = p.getInt(TEXT_SIZE, iconSize / 2),
			rowSpacing = p.getInt(ROW_SPACING, iconSize / 2),
			indexSize = size(INDEX_SIZE, "index_scale", ListStyle.DEFAULT_INDEX_SIZE),
			iconShape = IconShape.values().firstOrNull { it.name == p.getString(ICON_SHAPE, null) } ?: IconShape.SYSTEM,
			iconRoundness = p.getFloat(ICON_ROUNDNESS, ListStyle.DEFAULT_ICON_ROUNDNESS),
			iconRight = p.getBoolean(ICON_RIGHT, mirrored),
			indexLeft = p.getBoolean(INDEX_LEFT, mirrored),
			homeAlign = align(HOME_ALIGN, mirrored),
			listAlign = align(LIST_ALIGN, mirrored),
			clockFont = FontChoice.fromId(clockFont),
			clockSize = size(CLOCK_SIZE, "clock_scale", ListStyle.DEFAULT_CLOCK_SIZE),
			showDate = p.getBoolean(SHOW_DATE, true),
			dateFormat = DateStyle.values().firstOrNull { it.name == p.getString(DATE_FORMAT, null) } ?: DateStyle.TEXT,
			// Until set separately, the date uses the clock font
			dateFont = FontChoice.fromId(p.getString(DATE_FONT, clockFont)),
			dateSize = size(DATE_SIZE, "date_scale", ListStyle.DEFAULT_DATE_SIZE)
		)
	}

	private fun align(key: String, mirrored: Boolean) =
		ListAlign.values().firstOrNull { it.name == prefs.getString(key, null) } ?: if (mirrored) ListAlign.RIGHT else ListAlign.LEFT

	/** Until set, from [oldScaleKey]: sizes were stored as multipliers of the default before. */
	private fun size(key: String, oldScaleKey: String, default: Int) = prefs.getInt(key, Math.round(default * prefs.getFloat(oldScaleKey, 1f)))

	/** The color is [wallpaperHsl] (if known) until one is chosen (see setTheme). */
	fun theme(wallpaperHsl: FloatArray?): ThemeSettings {
		val p = prefs
		val defaults = ThemeSettings()
		val chosen = p.contains(THEME_HUE)
		val wallpaper = if (chosen) null else wallpaperHsl
		return ThemeSettings(
			systemBarIcons = SystemBarIcons.values().firstOrNull { it.name == p.getString(SYSTEM_BAR_STYLE, null) } ?: defaults.systemBarIcons,
			hue = wallpaper?.get(0) ?: p.getFloat(THEME_HUE, defaults.hue),
			saturation = wallpaper?.get(1) ?: p.getFloat(THEME_SATURATION, defaults.saturation),
			lightness = wallpaper?.get(2) ?: p.getFloat(THEME_LIGHTNESS, defaults.lightness),
			listBackgroundOpacity = p.getFloat(LIST_BACKGROUND, defaults.listBackgroundOpacity)
		)
	}

	fun savedColors(): List<String> = prefs.list(SAVED_COLORS)

	/** Package name -> custom name. */
	fun customNames(): Map<String, String> =
		prefs.all.entries
			.filter { it.key.startsWith(APP_NAME_PREFIX) }
			.associate { it.key.removePrefix(APP_NAME_PREFIX) to it.value as String }

	fun setHomeAnchor(px: Int) = edit { putInt(HOME_ANCHOR, px) }
	fun setHomeSideInset(px: Int) = edit { putInt(HOME_SIDE_INSET, px) }
	fun setShowFavoriteLabels(show: Boolean) = edit { putBoolean(SHOW_FAVORITE_LABELS, show) }
	fun setShowHomeIndex(show: Boolean) = edit { putBoolean(SHOW_HOME_INDEX, show) }
	fun setShowHomeClock(show: Boolean) = edit { putBoolean(SHOW_HOME_CLOCK, show) }
	fun setShowHomeMedia(show: Boolean) = edit { putBoolean(SHOW_HOME_MEDIA, show) }
	fun setHomeWidgets(ids: List<Int>) = edit { putList(HOME_WIDGETS, ids.map { it.toString() }) }

	/**
	 * Where the user put the home widget [key] ("clock", "media" or another app's widget id) and its
	 * size: x, y, width, height in dp. Null if it's at its default.
	 */
	fun widgetPlace(key: String): IntArray? {
		val parts = TextUtils.split(prefs.getString(WIDGET_PLACE_PREFIX + key, null) ?: return null, ",")
		if (parts.size != 4) return null
		val place = IntArray(4)
		for (i in 0 until 4) place[i] = parts[i].toId() ?: return null
		return place
	}

	/** Null goes back to the default. */
	fun setWidgetPlace(key: String, place: IntArray?) = edit {
		if (place == null) remove(WIDGET_PLACE_PREFIX + key)
		else putString(WIDGET_PLACE_PREFIX + key, "${place[0]},${place[1]},${place[2]},${place[3]}")
	}
	fun setMediaPromptShown() = edit { putBoolean(MEDIA_PROMPT_SHOWN, true) }

	fun setListStyle(style: ListStyle) = edit {
		putString(LIST_FONT, style.appFont.id)
		putString(INDEX_FONT, style.indexFont.id)
		putInt(ICON_SIZE, style.iconSize)
		putInt(TEXT_SIZE, style.textSize)
		putInt(ROW_SPACING, style.rowSpacing)
		putInt(INDEX_SIZE, style.indexSize)
		putString(ICON_SHAPE, style.iconShape.name)
		putFloat(ICON_ROUNDNESS, style.iconRoundness)
		putBoolean(ICON_RIGHT, style.iconRight)
		putBoolean(INDEX_LEFT, style.indexLeft)
		putString(HOME_ALIGN, style.homeAlign.name)
		putString(LIST_ALIGN, style.listAlign.name)
		putString(CLOCK_FONT, style.clockFont.id)
		putInt(CLOCK_SIZE, style.clockSize)
		putBoolean(SHOW_DATE, style.showDate)
		putString(DATE_FORMAT, style.dateFormat.name)
		putString(DATE_FONT, style.dateFont.id)
		putInt(DATE_SIZE, style.dateSize)
	}

	fun setTheme(theme: ThemeSettings, wallpaper: FloatArray?) = edit {
		putString(SYSTEM_BAR_STYLE, theme.systemBarIcons.name)
		// Only a color other than the wallpaper's counts as chosen: otherwise saving any style
		// setting would stop the theme following the wallpaper
		if (wallpaper != null && theme.hue == wallpaper[0] && theme.saturation == wallpaper[1] && theme.lightness == wallpaper[2]) {
			remove(THEME_HUE)
			remove(THEME_SATURATION)
			remove(THEME_LIGHTNESS)
		} else {
			putFloat(THEME_HUE, theme.hue)
			putFloat(THEME_SATURATION, theme.saturation)
			putFloat(THEME_LIGHTNESS, theme.lightness)
		}
		putFloat(LIST_BACKGROUND, theme.listBackgroundOpacity)
	}

	fun setSavedColors(colors: List<String>) = edit { putList(SAVED_COLORS, colors) }

	/** Switches back to the default font wherever [fileName] is chosen (e.g. it was deleted). */
	fun clearFontIfChosen(fileName: String) = edit {
		items(LIST_FONT, INDEX_FONT, CLOCK_FONT, DATE_FONT).forEach { key ->
			if (prefs.getString(key, null) == FontChoice.File(fileName).id) putString(key, FontChoice.Default.id)
		}
	}

	/** Sets a custom name for an app, or removes it when [name] is null. */
	fun setCustomName(packageName: String, name: String?) = edit {
		if (name == null) remove(APP_NAME_PREFIX + packageName) else putString(APP_NAME_PREFIX + packageName, name)
	}

	fun setFavorites(entries: List<String>) = edit { putList(FAVORITES, entries) }

	fun setHidden(packageNames: Set<String>) = edit { putStringSet(HIDDEN, packageNames) }

	fun setFolders(folders: List<AppFolder>) = edit { writeFolders(folders) }

	/** Deletes a folder, removes it from favorites and unhides its apps so they return to the main list. */
	fun deleteFolder(folderId: Int) = edit {
		val folders = readFolders()
		val apps = folders.firstOrNull { it.id == folderId }?.packageNames ?: ArrayList()
		writeFolders(folders.filterNot { it.id == folderId })
		putStringSet(HIDDEN, prefs.set(HIDDEN).without(apps))
		putList(FAVORITES, prefs.list(FAVORITES) - folderId.toString())
	}

	private inline fun edit(block: SharedPreferences.Editor.() -> Unit) {
		prefs.edit().apply(block).apply()
		onChange()
	}

	// TextUtils.split, not Kotlin's split: same result here (an empty string gives an empty list)
	// without pulling in Kotlin's split machinery
	private fun SharedPreferences.list(key: String): List<String> = TextUtils.split(getString(key, null).orEmpty(), ",").asList()

	/** A copy: the set returned by getStringSet must not be modified. */
	private fun SharedPreferences.set(key: String): Set<String> = getStringSet(key, null)?.let { HashSet(it) } ?: HashSet()

	private fun SharedPreferences.Editor.putList(key: String, list: List<String>) = putString(key, TextUtils.join(",", list))

	private fun readFolders(): List<AppFolder> =
		prefs.set(FOLDER_IDS).map {
			val id = it.toInt()
			AppFolder(id, prefs.getString(folderNameKey(id), null).orEmpty(), prefs.list(folderAppsKey(id)))
		}

	private fun SharedPreferences.Editor.writeFolders(folders: List<AppFolder>) {
		val newIds = folders.mapTo(HashSet()) { it.id.toString() }
		// Drop the keys of deleted folders
		prefs.set(FOLDER_IDS).without(newIds).forEach { stale ->
			val id = stale.toInt()
			remove(folderNameKey(id))
			remove(folderAppsKey(id))
		}
		folders.forEach { folder ->
			putString(folderNameKey(folder.id), folder.label)
			putList(folderAppsKey(folder.id), folder.packageNames)
		}
		putStringSet(FOLDER_IDS, newIds)
	}
}
