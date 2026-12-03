package dev.livin.nammaoorufood.di

import androidx.compose.runtime.Composable
import androidx.compose.material3.ColorScheme
import dev.livin.nammaoorufood.auth.SessionStore
import dev.livin.nammaoorufood.settings.ThemePreferenceStore
import io.ktor.client.engine.HttpClientEngine

interface PlatformServices {
    val sessionStore: SessionStore
    val themePreferenceStore: ThemePreferenceStore
    val engine: HttpClientEngine
    val baseUrl: String
    val supportsDynamicColor: Boolean get() = false
    val supportsPushNotifications: Boolean get() = false
    val notificationsAllowed: Boolean get() = true

    suspend fun currentPushToken(): String? = null

    @Composable
    fun dynamicColorScheme(isDarkTheme: Boolean): ColorScheme? = null
}

@Composable
expect fun rememberPlatformServices(): PlatformServices
