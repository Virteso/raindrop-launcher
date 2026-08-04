package com.infesto.raindrop.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "launcher_settings")

class SettingsRepository(private val context: Context) {
    private val favoritesKey = stringPreferencesKey("favorites_list")
    private val hiddenKey = stringSetPreferencesKey("hidden")

    val favoritesFlow: Flow<List<String>> = context.dataStore.data.map { preferences ->
        val csv = preferences[favoritesKey] ?: ""
        if (csv.isEmpty()) emptyList() else csv.split(",")
    }

    val hiddenFlow: Flow<Set<String>> = context.dataStore.data.map { preferences ->
        preferences[hiddenKey] ?: emptySet()
    }

    suspend fun toggleFavorite(packageName: String) {
        context.dataStore.edit { preferences ->
            val csv = preferences[favoritesKey] ?: ""
            val current = if (csv.isEmpty()) emptyList() else csv.split(",")
            val newList = if (packageName in current) {
                current - packageName
            } else {
                current + packageName
            }
            preferences[favoritesKey] = newList.joinToString(",")
        }
    }

    suspend fun toggleHidden(packageName: String) {
        context.dataStore.edit { preferences ->
            val current = preferences[hiddenKey] ?: emptySet()
            if (packageName in current) {
                preferences[hiddenKey] = current - packageName
            } else {
                preferences[hiddenKey] = current + packageName
            }
        }
    }

    suspend fun setFavorites(packageNames: List<String>) {
        context.dataStore.edit { preferences ->
            preferences[favoritesKey] = packageNames.joinToString(",")
        }
    }

    suspend fun setHidden(packageNames: Set<String>) {
        context.dataStore.edit { preferences ->
            preferences[hiddenKey] = packageNames
        }
    }
}
