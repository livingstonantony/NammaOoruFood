package dev.livin.nammaoorufood

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.livin.nammaoorufood.auth.AuthState
import dev.livin.nammaoorufood.auth.SessionManager
import dev.livin.nammaoorufood.di.appModule
import dev.livin.nammaoorufood.di.rememberPlatformServices
import dev.livin.nammaoorufood.customer.ui.CustomerApp
import dev.livin.nammaoorufood.network.Role
import dev.livin.nammaoorufood.network.UserDto
import dev.livin.nammaoorufood.owner.ui.OwnerApp
import dev.livin.nammaoorufood.admin.ui.AdminApp
import dev.livin.nammaoorufood.ui.NammaTheme
import dev.livin.nammaoorufood.ui.ProvideThemeSettings
import dev.livin.nammaoorufood.ui.SplashScreen
import dev.livin.nammaoorufood.ui.ThemeSettingsState
import dev.livin.nammaoorufood.ui.login.LoginScreen
import dev.livin.nammaoorufood.settings.ThemeMode
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject

@Composable
fun App(variant: AppVariant = AppVariant.CUSTOMER) {
    val platform = rememberPlatformServices()
    val storedThemeMode by platform.themePreferenceStore.mode.collectAsState(ThemeMode.SYSTEM)
    val themeMode = if (storedThemeMode == ThemeMode.DYNAMIC && !platform.supportsDynamicColor) {
        ThemeMode.SYSTEM
    } else {
        storedThemeMode
    }
    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM, ThemeMode.DYNAMIC -> systemDarkTheme
    }
    val dynamicColorScheme = if (themeMode == ThemeMode.DYNAMIC && platform.supportsDynamicColor) {
        platform.dynamicColorScheme(darkTheme)
    } else {
        null
    }
    val scope = rememberCoroutineScope()
    val themeSettings = ThemeSettingsState(
        mode = themeMode,
        dynamicColorAvailable = platform.supportsDynamicColor,
        onModeSelected = { mode -> scope.launch { platform.themePreferenceStore.setMode(mode) } },
    )
    KoinApplication(application = { modules(appModule(platform)) }) {
        NammaTheme(darkTheme = darkTheme, dynamicColorScheme = dynamicColorScheme) {
            ProvideThemeSettings(themeSettings) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AuthGate(variant, platform)
                }
            }
        }
    }
}

/** Protected content is only composed while [AuthState.Authenticated]; session restore happens before anything else. */
@Composable
private fun AuthGate(variant: AppVariant, platform: dev.livin.nammaoorufood.di.PlatformServices) {
    val session = koinInject<SessionManager>()
    LaunchedEffect(session) { session.restore() }
    val state by session.state.collectAsStateWithLifecycle()
    val logoutNotice by session.logoutNotice.collectAsStateWithLifecycle()
    when (val s = state) {
        AuthState.Initializing -> SplashScreen()
        AuthState.Unauthenticated -> LoginScreen(variant = variant, notice = logoutNotice)
        is AuthState.ReauthenticationRequired -> LoginScreen(variant = variant, notice = s.reason)
        is AuthState.Authenticated -> AuthenticatedContent(s.user, variant, session, platform)
    }
}

@Composable
private fun AuthenticatedContent(
    user: UserDto,
    variant: AppVariant,
    session: SessionManager,
    platform: dev.livin.nammaoorufood.di.PlatformServices,
) {
    val sessionOwner = remember(user.id) { SessionViewModelStoreOwner() }
    DisposableEffect(sessionOwner) {
        onDispose { sessionOwner.viewModelStore.clear() }
    }

    CompositionLocalProvider(LocalViewModelStoreOwner provides sessionOwner) {
        if (user.role != variant.role) WrongAppScreen(variant, user.role, session)
        else when (user.role) {
            Role.CUSTOMER -> CustomerApp(user, session, platform)
            Role.HOTEL_OWNER -> OwnerApp(user, session, platform)
            Role.ADMIN -> AdminApp(user, session)
        }
    }
}

private class SessionViewModelStoreOwner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

@Composable
private fun WrongAppScreen(variant: AppVariant, actual: Role, session: SessionManager) {
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().safeContentPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(variant.title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        Text(
            "This account is a ${actual.name.lowercase().replace('_', ' ')} account and cannot be used in this app.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = { scope.launch { session.logout() } }) { Text("Sign out") }
    }
}
