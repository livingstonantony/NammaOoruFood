package dev.livin.nammaoorufood.di

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.Manifest
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import dev.livin.nammaoorufood.auth.DataStoreSessionStore
import dev.livin.nammaoorufood.auth.SessionStore
import dev.livin.nammaoorufood.settings.DataStoreThemePreferenceStore
import dev.livin.nammaoorufood.settings.ThemePreferenceStore
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okio.Path.Companion.toPath

private fun createAndroidDataStore(context: Context): DataStore<Preferences> =
    PreferenceDataStoreFactory.createWithPath(
        produceFile = { context.applicationContext.filesDir.resolve("namma_session.preferences_pb").absolutePath.toPath() }
    )

private object AndroidDataStore {
    @Volatile
    private var instance: DataStore<Preferences>? = null

    fun get(context: Context): DataStore<Preferences> = instance ?: synchronized(this) {
        instance ?: createAndroidDataStore(context.applicationContext).also { instance = it }
    }
}

private class AndroidPlatformServices(context: Context) : PlatformServices {
    private val appContext = context.applicationContext
    private val preferenceDataStore = AndroidDataStore.get(context)
    override val sessionStore: SessionStore = DataStoreSessionStore(preferenceDataStore)
    override val themePreferenceStore: ThemePreferenceStore = DataStoreThemePreferenceStore(preferenceDataStore)
    override val engine: HttpClientEngine = OkHttp.create()
    override val supportsDynamicColor: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    override val supportsPushNotifications: Boolean = true
    override val notificationsAllowed: Boolean
        get() = NotificationManagerCompat.from(appContext).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED)

    override suspend fun currentPushToken(): String = suspendCancellableCoroutine { continuation ->
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                if (continuation.isActive) continuation.resume(token)
            }
            .addOnFailureListener { failure ->
                if (continuation.isActive) continuation.resumeWithException(failure)
            }
    }

    @Composable
    override fun dynamicColorScheme(isDarkTheme: Boolean): ColorScheme? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val context = LocalContext.current
        return if (isDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }

    // Set by the app manifest from the `nammaApiUrl` Gradle property; 10.0.2.2 is the host machine from the emulator.
    override val baseUrl: String = run {
        val rawUrl = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    context.packageName,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong())
                ).metaData?.getString("namma.api.url")
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
                    .metaData?.getString("namma.api.url")
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "http://10.0.2.2:8080"

        val isEmulator = android.os.Build.FINGERPRINT.startsWith("generic") ||
            android.os.Build.MODEL.contains("google_sdk") ||
            android.os.Build.MODEL.contains("Emulator") ||
            android.os.Build.MODEL.contains("Android SDK built for x86") ||
            android.os.Build.HARDWARE.contains("goldfish") ||
            android.os.Build.HARDWARE.contains("ranchu")

        if (!isEmulator && rawUrl.contains("10.0.2.2")) {
            rawUrl.replace("10.0.2.2", "10.0.2.2")
        } else {
            rawUrl
        }
    }
}

@Composable
actual fun rememberPlatformServices(): PlatformServices {
    val context = LocalContext.current.applicationContext
    return remember { AndroidPlatformServices(context) }
}
