package com.infesto.raindrop.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.infesto.raindrop.data.SettingsRepository
import com.infesto.raindrop.data.models.AppInfo
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.util.getInstalledApps
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class LauncherViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)

    private val _allApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val allApps = _allApps.asStateFlow()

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

    val favoriteApps = combine(allApps, favorites) { apps, favs ->
        favs.mapNotNull { pkg -> apps.find { it.packageName == pkg } }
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

    val alphabeticalApps = combine(allApps, hidden) { apps, hideList ->
        apps.filter { it.packageName !in hideList }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refreshApps()
    }

    fun refreshApps() {
        viewModelScope.launch {
            val installed = getInstalledApps(getApplication())
            _allApps.value = installed
            
            // Cleanup: remove uninstalled apps from favorites and hidden lists
            val installedPackages = installed.map { it.packageName }.toSet()
            
            val currentFavs = favorites.value
            val validFavs = currentFavs.filter { it in installedPackages }
            if (validFavs.size != currentFavs.size) {
                repository.setFavorites(validFavs)
            }
            
            val currentHidden = hidden.value
            val validHidden = currentHidden.filter { it in installedPackages }.toSet()
            if (validHidden.size != currentHidden.size) {
                repository.setHidden(validHidden)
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
            _managementAppsSnapshot.value = _allApps.value
            _managementFavoritesSnapshot.value = favorites.value
        }
    }

    fun handleHomeButton() {
        when (_currentState.value) {
            LauncherState.MAIN -> setLauncherState(LauncherState.SEARCH)
            else -> setLauncherState(LauncherState.MAIN)
        }
    }

    fun toggleFavorite(packageName: String) {
        viewModelScope.launch {
            repository.toggleFavorite(packageName)
        }
    }

    fun toggleHidden(packageName: String) {
        viewModelScope.launch {
            repository.toggleHidden(packageName)
        }
    }

    fun reorderFavorites(packageNames: List<String>) {
        // Update snapshot immediately so the UI reflects the drag/swap
        _managementFavoritesSnapshot.value = packageNames
        viewModelScope.launch {
            repository.setFavorites(packageNames)
        }
    }
}
