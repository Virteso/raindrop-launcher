package com.infesto.raindrop.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.infesto.raindrop.data.SettingsRepository
import com.infesto.raindrop.data.models.AppFolder
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherItem
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.data.models.ListStyle
import com.infesto.raindrop.data.models.ThemeSettings
import com.infesto.raindrop.util.deleteFontFile
import com.infesto.raindrop.util.getInstalledApps
import com.infesto.raindrop.util.importFontFile
import com.infesto.raindrop.util.listFontFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Maximum length of custom app names and folder names. */
const val MAX_NAME_LENGTH = 30

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)

    /** Installed apps with their system names. */
    private val installedApps = MutableStateFlow<List<AppInfo>>(emptyList())

    private val customNames = repository.customNamesFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Installed apps with custom names applied, sorted by the shown name. */
    val allApps = combine(installedApps, customNames) { apps, names ->
        if (names.isEmpty()) apps
        else apps.map { app -> names[app.packageName]?.let { app.copy(label = it) } ?: app }
            .sortedBy { it.label.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _currentState = MutableStateFlow(LauncherState.MAIN)
    val currentState = _currentState.asStateFlow()

    // Snapshots for management views to prevent items from jumping around while toggling checkboxes
    private val _managementAppsSnapshot = MutableStateFlow<List<AppInfo>>(emptyList())
    val managementAppsSnapshot = _managementAppsSnapshot.asStateFlow()

    private val _managementFavoritesSnapshot = MutableStateFlow<List<String>>(emptyList())
    val managementFavoritesSnapshot = _managementFavoritesSnapshot.asStateFlow()

    val favorites = repository.favoritesFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val hidden = repository.hiddenFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val folders = repository.foldersFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    // Updated immediately on set (not only after DataStore round-trips) to avoid a visible jump
    private val _homeAnchor = MutableStateFlow(SettingsRepository.DEFAULT_HOME_ANCHOR)
    val homeAnchor = _homeAnchor.asStateFlow()
    private val _homeSideInset = MutableStateFlow(0f)
    /** Extra distance (dp) of the favorites and app list from the screen side. */
    val homeSideInset = _homeSideInset.asStateFlow()
    val showFavoriteLabels = repository.showFavoriteLabelsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val showHomeIndex = repository.showHomeIndexFlow.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val showHomeClock = repository.showHomeClockFlow.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val showHomeMedia = repository.showHomeMediaFlow.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val listStyle = repository.listStyleFlow.stateIn(viewModelScope, SharingStarted.Eagerly, ListStyle())
    val theme = repository.themeFlow.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeSettings())
    /** User-saved colors as "#RRGGBB". */
    val savedColors = repository.savedColorsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** File names of the user's font files. */
    private val _fontFiles = MutableStateFlow<List<String>>(emptyList())
    val fontFiles = _fontFiles.asStateFlow()

    /** Folder contents intentionally include hidden apps: hiding is how users keep folder apps out of the A-Z list. */
    private fun AppFolder.toItem(appsByPackage: Map<String, AppInfo>) =
        LauncherItem.Folder(this, packageNames.mapNotNull { appsByPackage[it] })

    val favoriteItems = combine(allApps, favorites, folders) { apps, favs, folderList ->
        val appsByPackage = apps.associateBy { it.packageName }
        val foldersById = folderList.associateBy { it.id }
        favs.mapNotNull { entry ->
            if (entry.startsWith(LauncherItem.FOLDER_PREFIX)) {
                foldersById[entry.removePrefix(LauncherItem.FOLDER_PREFIX)]?.toItem(appsByPackage)
            } else {
                appsByPackage[entry]?.let { LauncherItem.App(it) }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredSearchApps = combine(allApps, searchQuery) { apps, query ->
        if (query.isEmpty()) {
            emptyList()
        } else {
            apps.filter { it.label.contains(query, ignoreCase = true) }
                .sortedWith(
                    compareByDescending<AppInfo> { it.label.startsWith(query, ignoreCase = true) }
                        .thenBy { it.label.lowercase() }
                )
                .take(5)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Visible apps plus all folders, sorted A-Z by label. */
    val alphabeticalItems = combine(allApps, hidden, folders) { apps, hideList, folderList ->
        val appsByPackage = apps.associateBy { it.packageName }
        val appItems = apps.filter { it.packageName !in hideList }.map { LauncherItem.App(it) }
        val folderItems = folderList.map { it.toItem(appsByPackage) }
        (appItems + folderItems).sortedBy { it.label.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch { repository.homeAnchorFlow.collect { _homeAnchor.value = it } }
        viewModelScope.launch { repository.homeSideInsetFlow.collect { _homeSideInset.value = it } }
        refreshApps()
        viewModelScope.launch { refreshFontFiles() }
    }

    fun refreshApps() {
        viewModelScope.launch {
            // Loading labels and icons for every app is slow: keep it off the main thread
            val installed = withContext(Dispatchers.Default) { getInstalledApps(getApplication()) }
            installedApps.value = installed

            // Drop uninstalled apps from favorites, hidden apps and folders
            val installedPackages = installed.map { it.packageName }.toSet()
            repository.updateFavorites { favs ->
                favs.filter { it in installedPackages || it.startsWith(LauncherItem.FOLDER_PREFIX) }
            }
            repository.updateHidden { it intersect installedPackages }
            repository.retainCustomNames(installedPackages)
            repository.updateFolders { list ->
                list.map { folder ->
                    folder.copy(packageNames = folder.packageNames.filter { it in installedPackages })
                }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setLauncherState(state: LauncherState) {
        _currentState.value = state
        if (state != LauncherState.SEARCH) {
            _searchQuery.value = ""
        }
        
        // Populate snapshots when entering management modes
        if (state == LauncherState.MANAGE_HIDDEN || state == LauncherState.MANAGE_FAVORITES) {
            _managementAppsSnapshot.value = allApps.value
            _managementFavoritesSnapshot.value = favorites.value
        }
    }

    /** Where the clock settings return to: they're reachable from the settings and the home screen settings. */
    var clockSettingsParent = LauncherState.SETTINGS
        private set

    fun openClockSettings(from: LauncherState) {
        clockSettingsParent = from
        setLauncherState(LauncherState.CLOCK_SETTINGS)
    }

    fun handleHomeButton() {
        when (_currentState.value) {
            LauncherState.MAIN -> setLauncherState(LauncherState.SEARCH)
            else -> setLauncherState(LauncherState.MAIN)
        }
    }

    /** Adds or removes a favorite entry (package name or folder key). */
    fun toggleFavorite(entry: String) {
        viewModelScope.launch { repository.updateFavorites { if (entry in it) it - entry else it + entry } }
    }

    fun toggleHidden(packageName: String) {
        viewModelScope.launch { repository.updateHidden { if (packageName in it) it - packageName else it + packageName } }
    }

    /** Creates a new folder, optionally moving [packageName] into it. */
    fun createFolder(name: String, packageName: String?, hideFromList: Boolean) {
        val folder = AppFolder(
            id = UUID.randomUUID().toString(),
            name = name.trim().take(MAX_NAME_LENGTH),
            packageNames = listOfNotNull(packageName)
        )
        viewModelScope.launch {
            repository.updateFolders { list ->
                val withoutApp = if (packageName == null) list
                else list.map { it.copy(packageNames = it.packageNames - packageName) }
                withoutApp + folder
            }
            if (packageName != null && hideFromList) repository.updateHidden { it + packageName }
        }
    }

    /** Moves an app into a folder (an app can only be in one folder at a time). */
    fun addToFolder(folderId: String, packageName: String, hideFromList: Boolean) {
        viewModelScope.launch {
            repository.updateFolders { list ->
                list.map { folder ->
                    val others = folder.packageNames - packageName
                    folder.copy(packageNames = if (folder.id == folderId) others + packageName else others)
                }
            }
            if (hideFromList) repository.updateHidden { it + packageName }
        }
    }

    /** Removes an app from its folder. The hidden state is left as-is for the user to manage. */
    fun removeFromFolder(packageName: String) {
        viewModelScope.launch {
            repository.updateFolders { list ->
                list.map { it.copy(packageNames = it.packageNames - packageName) }
            }
        }
    }

    fun renameFolder(folderId: String, name: String) {
        viewModelScope.launch {
            repository.updateFolders { list ->
                list.map { if (it.id == folderId) it.copy(name = name.trim().take(MAX_NAME_LENGTH)) else it }
            }
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            repository.deleteFolder(folderId)
        }
    }

    /** Set when the home screen should open in favorites-position editing (e.g. from home settings). */
    private val _homePositionEditRequested = MutableStateFlow(false)
    val homePositionEditRequested = _homePositionEditRequested.asStateFlow()

    fun editHomePosition() {
        setLauncherState(LauncherState.MAIN)
        _homePositionEditRequested.value = true
    }

    fun homePositionEditStarted() {
        _homePositionEditRequested.value = false
    }

    fun setHomePosition(anchor: Float, sideInset: Float) {
        _homeAnchor.value = anchor
        _homeSideInset.value = sideInset
        viewModelScope.launch {
            repository.setHomeAnchor(anchor)
            repository.setHomeSideInset(sideInset)
        }
    }

    fun setShowFavoriteLabels(show: Boolean) {
        viewModelScope.launch { repository.setShowFavoriteLabels(show) }
    }

    fun setShowHomeIndex(show: Boolean) {
        viewModelScope.launch { repository.setShowHomeIndex(show) }
    }

    fun setShowHomeClock(show: Boolean) {
        viewModelScope.launch { repository.setShowHomeClock(show) }
    }

    fun setShowHomeMedia(show: Boolean) {
        viewModelScope.launch { repository.setShowHomeMedia(show) }
    }

    fun setListStyle(style: ListStyle) {
        viewModelScope.launch { repository.setListStyle(style) }
    }

    fun setTheme(theme: ThemeSettings) {
        viewModelScope.launch { repository.setTheme(theme) }
    }

    fun saveColor(hex: String) {
        viewModelScope.launch { repository.updateSavedColors { if (hex in it) it else it + hex } }
    }

    fun removeSavedColor(hex: String) {
        viewModelScope.launch { repository.updateSavedColors { it - hex } }
    }

    private suspend fun refreshFontFiles() {
        _fontFiles.value = withContext(Dispatchers.IO) { listFontFiles(getApplication()) }
    }

    /** Copies a font file into the app. [onResult] gets its file name, or null if it isn't a usable font. */
    fun importFont(uri: Uri, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { importFontFile(getApplication(), uri) }
            refreshFontFiles()
            onResult(name)
        }
    }

    fun deleteFont(fileName: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { deleteFontFile(getApplication(), fileName) }
            repository.clearFontIfChosen(fileName)
            refreshFontFiles()
        }
    }

    /** The app's own (system) name, ignoring any custom name. */
    fun originalLabel(packageName: String): String? =
        installedApps.value.firstOrNull { it.packageName == packageName }?.label

    /** Renames an app. A blank name or the app's own name removes the custom name. */
    fun renameApp(packageName: String, name: String) {
        val trimmed = name.trim().take(MAX_NAME_LENGTH)
        val custom = trimmed.takeIf { it.isNotEmpty() && it != originalLabel(packageName) }
        viewModelScope.launch { repository.setCustomName(packageName, custom) }
    }

    /*
     * Favorites manager: the snapshot is the displayed favorites order and is updated immediately
     * (adding appends, removing drops the row), then saved.
     */

    fun toggleFavoriteInManager(entry: String) {
        val list = _managementFavoritesSnapshot.value
        val newList = if (entry in list) list - entry else list + entry
        _managementFavoritesSnapshot.value = newList
        saveFavoritesOrder(newList, removed = entry.takeIf { it !in newList })
    }

    /** Moves [entry] one step up (-1) or down (+1). Returns false at either end of the list. */
    fun moveFavorite(entry: String, direction: Int): Boolean {
        val list = _managementFavoritesSnapshot.value.toMutableList()
        val from = list.indexOf(entry)
        val to = from + direction
        if (from < 0 || to !in list.indices) return false
        list.add(to, list.removeAt(from))
        _managementFavoritesSnapshot.value = list
        saveFavoritesOrder(list)
        return true
    }

    /** Saves [order] as the favorites, keeping any favorite not shown in the manager (minus [removed]). */
    private fun saveFavoritesOrder(order: List<String>, removed: String? = null) {
        viewModelScope.launch {
            repository.updateFavorites { current ->
                order + current.filter { it !in order && it != removed }
            }
        }
    }
}
