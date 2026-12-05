package com.infesto.raindrop.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.infesto.raindrop.data.models.AppFolder
import com.infesto.raindrop.data.models.LauncherItem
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
    private val showFavoriteLabelsKey = booleanPreferencesKey("home_show_labels")
    /** Whether the alphabet is drawn on the home screen (it stays usable when hidden). */
    private val showHomeIndexKey = booleanPreferencesKey("home_show_index")

    // Each folder is stored as plain keys: its id in folderIdsKey, plus a name key and an app list
    private val folderIdsKey = stringSetPreferencesKey("folder_ids")
    private fun folderNameKey(id: String) = stringPreferencesKey("folder_name_$id")
    private fun folderAppsKey(id: String) = stringPreferencesKey("folder_apps_$id")

    private val data = context.dataStore.data

    val favoritesFlow: Flow<List<String>> = data.map { it.list(favoritesKey) }
    val hiddenFlow: Flow<Set<String>> = data.map { it[hiddenKey].orEmpty() }
    val foldersFlow: Flow<List<AppFolder>> = data.map { readFolders(it) }
    val homeAnchorFlow: Flow<Float> = data.map { it[homeAnchorKey] ?: DEFAULT_HOME_ANCHOR }
    val showFavoriteLabelsFlow: Flow<Boolean> = data.map { it[showFavoriteLabelsKey] ?: true }
    val showHomeIndexFlow: Flow<Boolean> = data.map { it[showHomeIndexKey] ?: true }

    suspend fun setHomeAnchor(fraction: Float) = set(homeAnchorKey, fraction)
    suspend fun setShowFavoriteLabels(show: Boolean) = set(showFavoriteLabelsKey, show)
    suspend fun setShowHomeIndex(show: Boolean) = set(showHomeIndexKey, show)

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
