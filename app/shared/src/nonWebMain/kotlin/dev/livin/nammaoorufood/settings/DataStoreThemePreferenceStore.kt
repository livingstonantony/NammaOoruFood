package dev.livin.nammaoorufood.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DataStoreThemePreferenceStore(
    private val dataStore: DataStore<Preferences>,
) : ThemePreferenceStore {
    override val mode: Flow<ThemeMode> = dataStore.data.map { preferences ->
        ThemeMode.fromStoredValue(preferences[THEME_MODE_KEY])
    }

    override suspend fun setMode(mode: ThemeMode) {
        dataStore.edit { preferences -> preferences[THEME_MODE_KEY] = mode.name }
    }

    private companion object {
        val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
    }
}
