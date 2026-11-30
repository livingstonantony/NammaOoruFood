package dev.livin.nammaoorufood.settings

import kotlinx.coroutines.flow.Flow

enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System settings"),
    DYNAMIC("Dynamic");

    companion object {
        fun fromStoredValue(value: String?): ThemeMode =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

interface ThemePreferenceStore {
    val mode: Flow<ThemeMode>
    suspend fun setMode(mode: ThemeMode)
}
