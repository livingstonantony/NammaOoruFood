package dev.livin.nammaoorufood.settings

import kotlinx.browser.window
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BrowserThemePreferenceStore : ThemePreferenceStore {
    private val mutableMode = MutableStateFlow(ThemeMode.fromStoredValue(window.localStorage.getItem(THEME_MODE_KEY)))
    override val mode: StateFlow<ThemeMode> = mutableMode.asStateFlow()

    override suspend fun setMode(mode: ThemeMode) {
        window.localStorage.setItem(THEME_MODE_KEY, mode.name)
        mutableMode.value = mode
    }

    private companion object {
        const val THEME_MODE_KEY = "namma-ooru-theme-mode"
    }
}
