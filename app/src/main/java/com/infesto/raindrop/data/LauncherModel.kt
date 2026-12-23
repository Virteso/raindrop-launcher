package com.infesto.raindrop.data

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.infesto.raindrop.data.models.AppFolder
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.ThemeSettings
import com.infesto.raindrop.ui.wallpaperHsl
import com.infesto.raindrop.util.deleteFontFile
import com.infesto.raindrop.util.getInstalledApps
import com.infesto.raindrop.util.importFontFile
import com.infesto.raindrop.util.listFontFiles
import com.infesto.raindrop.util.sortedByLabel
import com.infesto.raindrop.util.toId
import java.util.concurrent.Executors

/** Maximum length of custom app names and folder names. */
const val MAX_NAME_LENGTH = 30

/** Groups items by the first letter of their label (non-letters under '#'). */
private fun groupByLetter(items: List<LauncherItem>): List<Pair<Char, List<LauncherItem>>> =
	items.groupBy { item ->
		val firstChar = item.label.firstOrNull()?.uppercaseChar()
		if (firstChar != null && firstChar.isLetter()) firstChar else '#'
	}.toSortedMap().map { it.key to it.value }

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

		fun get(context: Context): LauncherModel =
			instance ?: LauncherModel(context.applicationContext).also { instance = it }
	}

	private val main = Handler(Looper.getMainLooper())
	private val worker = Executors.newSingleThreadExecutor()
	private val listeners = ArrayList<() -> Unit>()

	/** While set, repository writes don't reload (see [batch]). */
	private var batching = false
	private val repository = SettingsRepository(context) { if (!batching) reload() }

	/** Installed apps with their system names. */
	private var installedApps: List<AppInfo> = ArrayList()

	/** Installed apps with custom names applied, sorted by the shown name. */
	var allApps: List<AppInfo> = ArrayList(); private set
	var favorites: List<String> = ArrayList(); private set
	var hidden: Set<String> = HashSet(); private set
	var folders: List<AppFolder> = ArrayList(); private set
	var favoriteItems: List<LauncherItem> = ArrayList(); private set

	/** Visible apps plus all folders, sorted A-Z by label. */
	var alphabeticalItems: List<LauncherItem> = ArrayList(); private set

	/** [alphabeticalItems] grouped by first letter. */
	var letterGroups: List<Pair<Char, List<LauncherItem>>> = ArrayList(); private set

	private var folderItems: List<LauncherItem> = ArrayList()

	/** [letterGroups] with the hidden apps too, for managing them in the app list. */
	fun letterGroupsWithHidden() = groupByLetter(
		(allApps.map { LauncherItem.App(it) } + folderItems).sortedByLabel()
	)

	/** Where favorites start, in px from the top; negative means unset (see [homeAnchorY]). */
	var homeAnchor = SettingsRepository.DEFAULT_HOME_ANCHOR; private set

	/** Extra distance of the favorites and app list from the screen side, in px. */
	var homeSideInset = 0; private set

	/** [homeAnchor] for a screen [screenHeight] px tall: unset is a quarter of the way down. */
	fun homeAnchorY(screenHeight: Int) = if (homeAnchor < 0) screenHeight / 4 else homeAnchor
	var showFavoriteLabels = true; private set
	var showHomeIndex = true; private set
	var showHomeClock = false; private set
	var showHomeMedia = false; private set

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
			if (which and WallpaperManager.FLAG_SYSTEM != 0) {
				wallpaperColor = wallpaperHsl(context)
				reload()
			}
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

	/** Runs several writes, then reloads once. */
	private inline fun batch(block: () -> Unit) {
		batching = true
		try {
			block()
		} finally {
			batching = false
		}
		reload()
	}

	/** Reads the settings and derives the lists (in memory, fast). */
	private fun load() {
		val names = repository.customNames()
		allApps = if (names.isEmpty()) installedApps
		else installedApps.map { app ->
			names[app.packageName]?.let { app.copy(label = it) } ?: app
		}
			.sortedByLabel()
		favorites = repository.favorites()
		hidden = repository.hidden()
		folders = repository.folders()
		homeAnchor = repository.homeAnchor()
		homeSideInset = repository.homeSideInset()
		showFavoriteLabels = repository.showFavoriteLabels()
		showHomeIndex = repository.showHomeIndex()
		showHomeClock = repository.showHomeClock()
		showHomeMedia = repository.showHomeMedia()
		homeWidgets = repository.homeWidgets()
		listStyle = repository.listStyle()
		theme = repository.theme(wallpaperColor)
		savedColors = repository.savedColors()

		val appsByPackage = allApps.associateBy { it.packageName }

		// Folder contents intentionally include hidden apps: hiding is how users keep folder apps out of the A-Z list
		fun AppFolder.toItem() =
			LauncherItem.Folder(this, packageNames.mapNotNull { appsByPackage[it] })

		val foldersById = folders.associateBy { it.id }
		favoriteItems = favorites.mapNotNull { entry ->
			val folderId = entry.toId()
			if (folderId != null) foldersById[folderId]?.toItem()
			else appsByPackage[entry]?.let { LauncherItem.App(it) }
		}
		val appItems = allApps.filter { it.packageName !in hidden }.map { LauncherItem.App(it) }
		folderItems = folders.map { it.toItem() }
		alphabeticalItems = (appItems + folderItems).sortedByLabel()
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
				else (installedApps.filter { it.packageName != packageName } + loaded)
					.sortedByLabel()
				// Drop uninstalled apps from favorites, hidden apps and folders
				val installedPackages = installedApps.mapTo(HashSet()) { it.packageName }
				batch {
					repository.setFavorites(repository.favorites().filter {
						it in installedPackages || it.toId() != null
					})
					repository.setHidden(repository.hidden() intersect installedPackages)
					repository.retainCustomNames(installedPackages)
					repository.setFolders(repository.folders().map { folder ->
						folder.copy(packageNames = folder.packageNames.filter { it in installedPackages })
					})
				}
			}
		}
	}

	/** Adds or removes a favorite entry (package name or folder id). */
	fun toggleFavorite(entry: String) {
		val favorites = repository.favorites()
		repository.setFavorites(if (entry in favorites) favorites - entry else favorites + entry)
	}

	fun toggleHidden(packageName: String) {
		val hidden = repository.hidden()
		repository.setHidden(if (packageName in hidden) hidden - packageName else hidden + packageName)
	}

	private fun hide(packageName: String) = repository.setHidden(repository.hidden() + packageName)

	/** Creates a new folder, optionally moving [packageName] into it. */
	fun createFolder(name: String, packageName: String?, hideFromList: Boolean) = batch {
		val list = repository.folders()
		val folder = AppFolder(
			id = (list.maxOfOrNull { it.id } ?: 0) + 1,
			label = name.trim().take(MAX_NAME_LENGTH),
			packageNames = if (packageName == null) ArrayList() else listOf(packageName)
		)
		val withoutApp = if (packageName == null) list
		else list.map { it.copy(packageNames = it.packageNames - packageName) }
		repository.setFolders(withoutApp + folder)
		if (packageName != null && hideFromList) hide(packageName)
	}

	/** Moves an app into a folder (an app can only be in one folder at a time). */
	fun addToFolder(folderId: Int, packageName: String, hideFromList: Boolean) = batch {
		repository.setFolders(repository.folders().map { folder ->
			val others = folder.packageNames - packageName
			folder.copy(packageNames = if (folder.id == folderId) others + packageName else others)
		})
		if (hideFromList) hide(packageName)
	}

	/** Removes an app from its folder. The hidden state is left as-is for the user to manage. */
	fun removeFromFolder(packageName: String) {
		repository.setFolders(
			repository.folders().map { it.copy(packageNames = it.packageNames - packageName) })
	}

	fun renameFolder(folderId: Int, name: String) {
		repository.setFolders(repository.folders().map {
			if (it.id == folderId) it.copy(label = name.trim().take(MAX_NAME_LENGTH)) else it
		})
	}

	fun deleteFolder(folderId: Int) = repository.deleteFolder(folderId)

	fun setHomePosition(anchor: Int, sideInset: Int) = batch {
		repository.setHomeAnchor(anchor)
		repository.setHomeSideInset(sideInset)
	}

	/** Whether the media controls should still be offered on first open (asked only once). */
	fun shouldOfferMedia() = !repository.mediaPromptShown() && !showHomeMedia

	fun mediaOffered() = repository.setMediaPromptShown()

	fun setShowHomeMedia(show: Boolean) = repository.setShowHomeMedia(show)

	fun addHomeWidget(id: Int) = repository.setHomeWidgets(homeWidgets + id)

	fun removeHomeWidget(id: Int) = batch {
		repository.setHomeWidgets(homeWidgets - id)
		repository.setWidgetPlace(id.toString(), null)
	}

	/** Where home widget [key] was put and its size (x, y, width, height in dp); null at its default. */
	fun widgetPlace(key: String) = repository.widgetPlace(key)

	fun setWidgetPlace(key: String, place: IntArray?) = repository.setWidgetPlace(key, place)

	fun setHomeOptions(
		showLabels: Boolean,
		showIndex: Boolean,
		showClock: Boolean,
		showMedia: Boolean
	) = batch {
		repository.setShowFavoriteLabels(showLabels)
		repository.setShowHomeIndex(showIndex)
		repository.setShowHomeClock(showClock)
		repository.setShowHomeMedia(showMedia)
	}

	fun setLook(style: ListStyle, theme: ThemeSettings) {
		val resized = iconSize(style) != iconSize(listStyle)
		batch {
			repository.setListStyle(style)
			repository.setTheme(theme, wallpaperColor)
		}
		// Redrawn at the new size: shown until then, scaled
		if (resized) refreshApps()
	}

	/**
	 * Icon bitmap size in px: as drawn in the rows (32dp times the app scale), so no memory goes to
	 * pixels that are scaled away. Never under 32dp, the size of the fixed icons (folder picker).
	 */
	private fun iconSize(style: ListStyle) =
		Math.round(32 * maxOf(style.appScale, 1f) * context.resources.displayMetrics.density)

	fun saveColor(hex: String) {
		val colors = repository.savedColors()
		if (hex !in colors) repository.setSavedColors(colors + hex)
	}

	fun removeSavedColor(hex: String) = repository.setSavedColors(repository.savedColors() - hex)

	/** Copies a font file into the app. [onResult] gets its file name, or null if it isn't a usable font. */
	fun importFont(uri: Uri, onResult: (String?) -> Unit) {
		worker.execute {
			val name = importFontFile(context, uri)
			val files = listFontFiles(context)
			main.post {
				fontFiles = files
				onResult(name)
				notifyListeners()
			}
		}
	}

	fun deleteFont(fileName: String) {
		worker.execute {
			deleteFontFile(context, fileName)
			val files = listFontFiles(context)
			main.post {
				fontFiles = files
				repository.clearFontIfChosen(fileName)
			}
		}
	}

	/** The app's own (system) name, ignoring any custom name. */
	fun originalLabel(packageName: String): String? =
		installedApps.firstOrNull { it.packageName == packageName }?.label

	/** Renames an app. A blank name or the app's own name removes the custom name. */
	fun renameApp(packageName: String, name: String) {
		val trimmed = name.trim().take(MAX_NAME_LENGTH)
		val custom = trimmed.takeIf { it.isNotEmpty() && it != originalLabel(packageName) }
		repository.setCustomName(packageName, custom)
	}

	/** Saves [order] as the favorites, keeping any favorite not in it (minus [removed]). */
	fun saveFavoritesOrder(order: List<String>, removed: String? = null) {
		repository.setFavorites(
			order + repository.favorites().filter { it !in order && it != removed })
	}
}
