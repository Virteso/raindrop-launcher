package com.infesto.raindrop.data

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.infesto.raindrop.data.models.AppFolder
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.HomeOptions
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.ThemeSettings
import com.infesto.raindrop.ui.WidgetPlace
import com.infesto.raindrop.ui.dp
import com.infesto.raindrop.ui.wallpaperHsl
import com.infesto.raindrop.util.deleteFontFile
import com.infesto.raindrop.util.getInstalledApps
import com.infesto.raindrop.util.importFontFile
import com.infesto.raindrop.util.listFontFiles
import com.infesto.raindrop.util.sortedByLabel
import java.util.TreeMap
import java.util.concurrent.Executors

/** Maximum length of custom app names and folder names. */
const val MAX_NAME_LENGTH = 30

/** Groups items by the first letter of their label (non-letters under '#'). */
private fun groupByLetter(items: List<LauncherItem>): List<Pair<Char, List<LauncherItem>>> {
	val groups = TreeMap<Char, ArrayList<LauncherItem>>()
	items.forEach {
		val first = if (it.label.isEmpty()) '#' else it.label[0].uppercaseChar()
		groups.getOrPut(if (first.isLetter()) first else '#') { ArrayList() } += it
	}
	return groups.map { it.key to it.value }
}

/**
 * The launcher's data: installed apps and all settings, with the lists the UI shows derived from
 * them. One instance per process (it outlives activity recreation). Main thread only; slow work
 * (loading apps, font files) runs on a background thread. [addListener] callbacks run after every change.
 */
class LauncherModel private constructor(private val context: Context) {
	companion object {
		// The application context: lives as long as the process anyway
		@SuppressLint("StaticFieldLeak")
		private var instance: LauncherModel? = null

		fun get(context: Context): LauncherModel = instance ?: LauncherModel(context.applicationContext).also { instance = it }
	}

	private val main = Handler(Looper.getMainLooper())
	private val worker = Executors.newSingleThreadExecutor()
	private val listeners = ArrayList<() -> Unit>()

	private val repository = SettingsRepository(context) { reload() }

	/** Installed apps with their system names. */
	private var installedApps: List<AppInfo> = ArrayList()

	/** Installed apps with custom names applied, sorted by the shown name. */
	private var allApps: List<AppInfo> = ArrayList()
	var favorites: List<String> = ArrayList(); private set
	var hidden: Set<String> = HashSet(); private set
	var folders: List<AppFolder> = ArrayList(); private set
	var favoriteItems: List<LauncherItem> = ArrayList(); private set

	/** Visible apps plus all folders, sorted A-Z by label. */
	var alphabeticalItems: List<LauncherItem> = ArrayList(); private set

	/** [alphabeticalItems] grouped by first letter. */
	var letterGroups: List<Pair<Char, List<LauncherItem>>> = ArrayList(); private set

	/** All apps, hidden ones too, and folders. */
	private var allItems: List<LauncherItem> = ArrayList()

	/** [letterGroups] with the hidden apps too, for managing them in the app list. */
	fun letterGroupsWithHidden() = groupByLetter(allItems.sortedByLabel())

	/** Where favorites start, in px from the top; negative means unset (see [homeAnchorY]). */
	var homeAnchor = SettingsRepository.DEFAULT_HOME_ANCHOR; private set

	/** Extra distance of the favorites and app list from the screen side, in px. */
	var homeSideInset = 0; private set

	/** [homeAnchor] for a screen [screenHeight] px tall: unset is a quarter of the way down. */
	fun homeAnchorY(screenHeight: Int) = if (homeAnchor < 0) screenHeight / 4 else homeAnchor
	var homeOptions = HomeOptions(); private set

	/** Ids of the other apps' widgets on the home screen, in order. */
	var homeWidgets: List<Int> = ArrayList(); private set
	var listStyle = ListStyle(); private set
	var theme = ThemeSettings(); private set

	/** The wallpaper's main color as HSL (see [wallpaperHsl]), kept up to date while the process runs. */
	var wallpaperColor: FloatArray? = wallpaperHsl(context); private set

	/** User-saved colors as "#RRGGBB". */
	var savedColors: List<String> = ArrayList(); private set

	/** File names of the user's font files. */
	var fontFiles: List<String> = ArrayList(); private set

	init {
		load()
		refreshApps()
		// A new wallpaper: the theme color follows it until one is chosen
		WallpaperManager.getInstance(context).addOnColorsChangedListener({ _, which ->
			if (which and WallpaperManager.FLAG_SYSTEM != 0) { wallpaperColor = wallpaperHsl(context); reload() }
		}, main)
		worker.execute {
			val files = listFontFiles(context)
			main.post { fontFiles = files; notifyListeners() }
		}
	}

	fun addListener(listener: () -> Unit) {
		listeners += listener
	}

	fun removeListener(listener: () -> Unit) {
		listeners -= listener
	}

	private fun notifyListeners() = ArrayList(listeners).forEach { it() }

	private fun reload() {
		load()
		notifyListeners()
	}

	/** Reads the settings and derives the lists (in memory, fast). */
	private fun load() {
		val names = repository.customNames()
		allApps = if (names.isEmpty()) installedApps
		else installedApps.map { app ->
			names[app.packageName]?.let { app.copy(label = it) } ?: app
		}.sortedByLabel()
		favorites = repository.favorites()
		hidden = repository.hidden()
		folders = repository.folders()
		homeAnchor = repository.homeAnchor()
		homeSideInset = repository.homeSideInset()
		homeOptions = repository.homeOptions()
		homeWidgets = repository.homeWidgets()
		listStyle = repository.listStyle()
		theme = repository.theme(wallpaperColor)
		savedColors = repository.savedColors()

		// By their favorites entry: package name or folder id
		val byKey = HashMap<String, LauncherItem>()
		val items = ArrayList<LauncherItem>()
		fun add(item: LauncherItem) { items += item; byKey[item.key] = item }
		allApps.forEach { add(LauncherItem.App(it)) }
		// Folder contents intentionally include hidden apps: hiding is how users keep folder apps out of the A-Z list
		folders.forEach { folder -> add(LauncherItem.Folder(folder, folder.packageNames.mapNotNull { (byKey[it] as? LauncherItem.App)?.app })) }
		allItems = items
		favoriteItems = favorites.mapNotNull { byKey[it] }
		alphabeticalItems = items.filter { it.key !in hidden }.sortedByLabel()
		letterGroups = groupByLetter(alphabeticalItems)
	}

	/** Up to five apps matching [query], those starting with it first. */
	fun search(query: String): List<AppInfo> {
		if (query.isEmpty()) return ArrayList()
		val lower = query.lowercase()
		val starting = ArrayList<AppInfo>()
		val containing = ArrayList<AppInfo>()
		// Already in A-Z order
		allApps.forEach {
			val label = it.label.lowercase()
			if (label.startsWith(lower)) starting += it else if (label.contains(lower)) containing += it
		}
		starting += containing
		return if (starting.size > 5) starting.subList(0, 5) else starting
	}

	/** Reloads all apps, or with a [packageName] only that one (installed, changed or uninstalled). */
	fun refreshApps(packageName: String? = null) {
		// Loading labels and icons for every app is slow: keep it off the main thread
		val iconSize = iconSize(listStyle)
		worker.execute {
			val loaded = getInstalledApps(context, iconSize, packageName)
			main.post {
				// Merged here rather than on the worker, so it builds on the latest list
				installedApps = if (packageName == null) loaded
				else (installedApps.filter { it.packageName != packageName } + loaded).sortedByLabel()
				reload()
			}
		}
	}

	/** Adds or removes a favorite entry (package name or folder id). */
	fun toggleFavorite(entry: String) = repository.setFavorites(if (entry in favorites) favorites - entry else favorites + entry)

	fun toggleHidden(packageName: String) = repository.setHidden(if (packageName in hidden) hidden - packageName else hidden + packageName)

	/** Creates a new folder and moves [packageName] into it. */
	fun createFolder(name: String, packageName: String, hideFromList: Boolean) {
		var id = 1
		folders.forEach { id = maxOf(id, it.id + 1) }
		moveToFolder(folders + AppFolder(id, cleanName(name), ArrayList()), id, packageName, hideFromList)
	}

	/** Moves an app into a folder (an app can only be in one folder at a time). */
	fun addToFolder(folderId: Int, packageName: String, hideFromList: Boolean) = moveToFolder(folders, folderId, packageName, hideFromList)

	/** Removes an app from its folder. The hidden state is left as-is for the user to manage. */
	fun removeFromFolder(packageName: String) = moveToFolder(folders, 0, packageName, false)

	/** Saves [folders] with [packageName] only in the one with [folderId] (0: in none). */
	private fun moveToFolder(folders: List<AppFolder>, folderId: Int, packageName: String, hide: Boolean) =
		repository.setFolders(folders.map {
			val others = it.packageNames - packageName
			AppFolder(it.id, it.label, if (it.id == folderId) others + packageName else others)
		}, if (hide) packageName else null)

	fun renameFolder(folderId: Int, name: String) =
		repository.setFolders(folders.map { if (it.id == folderId) AppFolder(folderId, cleanName(name), it.packageNames) else it })

	private fun cleanName(name: String) = name.trim().take(MAX_NAME_LENGTH)

	fun deleteFolder(folderId: Int) = repository.deleteFolder(folderId)

	fun setHomePosition(anchor: Int, sideInset: Int) = repository.setHomePosition(anchor, sideInset)

	/** Whether the media controls should still be offered on first open (asked only once). */
	fun shouldOfferMedia() = !repository.mediaPromptShown() && !homeOptions.media

	fun mediaOffered() = repository.setMediaPromptShown()

	fun addHomeWidget(id: Int) = repository.setHomeWidgets(homeWidgets + id)

	fun removeHomeWidget(id: Int) = repository.setHomeWidgets(homeWidgets - id, id)

	/** Where home widget [key] was put and its size, in px; null at its default. */
	fun widgetPlace(key: String) = repository.widgetPlace(key)?.scaled(density)

	fun setWidgetPlace(key: String, place: WidgetPlace?) = repository.setWidgetPlace(key, place?.scaled(1 / density))

	private val density get() = context.resources.displayMetrics.density

	fun setHomeOptions(options: HomeOptions) = repository.setHomeOptions(options)

	fun setLook(style: ListStyle, theme: ThemeSettings) {
		val resized = iconSize(style) != iconSize(listStyle)
		repository.setLook(style, theme, wallpaperColor)
		// Redrawn at the new size: shown until then, scaled
		if (resized) refreshApps()
	}

	/**
	 * Icon bitmap size in px: as drawn in the rows, so no memory goes to
	 * pixels that are scaled away. Never under 32dp, the size of the fixed icons (folder picker).
	 */
	private fun iconSize(style: ListStyle) = context.dp(maxOf(style.iconSize, 32))

	fun saveColor(hex: String) {
		if (hex !in savedColors) repository.setSavedColors(savedColors + hex)
	}

	fun removeSavedColor(hex: String) = repository.setSavedColors(savedColors - hex)

	/** Copies a font file into the app. [onResult] gets its file name, or null if it isn't a usable font. */
	fun importFont(uri: Uri, onResult: (String?) -> Unit) {
		worker.execute {
			val name = importFontFile(context, uri)
			val files = listFontFiles(context)
			main.post { fontFiles = files; onResult(name); notifyListeners() }
		}
	}

	fun deleteFont(fileName: String) {
		worker.execute {
			deleteFontFile(context, fileName)
			val files = listFontFiles(context)
			main.post { fontFiles = files; repository.clearFontIfChosen(fileName) }
		}
	}

	/** The app's own (system) name, ignoring any custom name. */
	fun originalLabel(packageName: String): String? = installedApps.firstOrNull { it.packageName == packageName }?.label

	/** Renames an app. A blank name or the app's own name removes the custom name. */
	fun renameApp(packageName: String, name: String) {
		val custom = cleanName(name)
		repository.setCustomName(packageName, if (custom.isEmpty() || custom == originalLabel(packageName)) null else custom)
	}

	/** Saves [order] as the favorites, keeping any favorite not in it. */
	fun saveFavoritesOrder(order: List<String>) {
		repository.setFavorites(order + favorites.filter { it !in order })
	}
}
