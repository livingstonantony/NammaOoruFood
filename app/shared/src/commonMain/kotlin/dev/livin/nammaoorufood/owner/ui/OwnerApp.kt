package dev.livin.nammaoorufood.owner.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.livin.nammaoorufood.auth.ApiResult
import dev.livin.nammaoorufood.auth.SessionManager
import dev.livin.nammaoorufood.di.PlatformServices
import dev.livin.nammaoorufood.customer.data.Load
import dev.livin.nammaoorufood.customer.ui.CenteredLoading
import dev.livin.nammaoorufood.customer.ui.ErrorState
import dev.livin.nammaoorufood.network.HotelDto
import dev.livin.nammaoorufood.network.UserDto
import dev.livin.nammaoorufood.owner.data.OwnerRepository
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.koin.compose.koinInject
import kotlinx.coroutines.CancellationException

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.ui.graphics.vector.ImageVector

enum class OwnerTab(val title: String, val icon: ImageVector) {
    Dashboard("Dashboard", Icons.Default.Dashboard),
    Orders("Orders", Icons.AutoMirrored.Filled.Assignment),
    Menu("Menu", Icons.Default.RestaurantMenu),
    Hotel("Hotel", Icons.Default.Storefront),
}

@Composable
fun OwnerApp(user: UserDto, session: SessionManager, platform: PlatformServices) {
    val ownerRepository: OwnerRepository = koinInject()
    val lifecycleOwner = LocalLifecycleOwner.current
    var pushSetupMessage by remember(user.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(user.id, lifecycleOwner, platform) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!platform.notificationsAllowed) {
                pushSetupMessage = "Enable notifications for Namma Hotel Owner in Android settings to receive new orders."
            } else {
                val result: ApiResult<Unit> = try {
                    val token = platform.currentPushToken()
                    if (token.isNullOrBlank()) {
                        ApiResult.NetworkError("Firebase did not provide a device token.")
                    } else {
                        ownerRepository.registerPushToken(token)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ApiResult.NetworkError("Could not register this device for notifications.")
                }
                pushSetupMessage = when (result) {
                    is ApiResult.Success<*> -> null
                    is ApiResult.Rejected -> "Could not register for notifications: ${result.message}"
                    is ApiResult.NetworkError -> result.message
                }
            }
        }
    }
    val hotelVm: OwnerHotelViewModel = koinViewModel(key = "${user.id}-owner-hotel")
    val state by hotelVm.state.collectAsStateWithLifecycle()
    when (val h = state.hotels) {
        Load.Loading -> CenteredLoading()
        is Load.Error -> ErrorState(h.message) { hotelVm.onIntent(OwnerHotelIntent.Refresh) }
        is Load.Success -> {
            val hotel = state.hotel
            if (hotel == null) {
                HotelFormScreen(null, state.saving, state.message, hotelVm, session, Modifier.fillMaxSize())
            } else {
                OwnerShell(user, hotel, hotelVm, session, pushSetupMessage)
            }
        }
    }
}

@Composable
private fun OwnerShell(
    user: UserDto,
    hotel: HotelDto,
    hotelVm: OwnerHotelViewModel,
    session: SessionManager,
    pushSetupMessage: String?,
) {
    var tab by remember { mutableStateOf(OwnerTab.Orders) }
    val state by hotelVm.state.collectAsStateWithLifecycle()
    val dashboardVm: OwnerDashboardViewModel = koinViewModel(key = "${user.id}-owner-dash")
    val dashboardState by dashboardVm.state.collectAsStateWithLifecycle()
    val dashboard = (dashboardState.dashboard as? Load.Success)?.data
    val tabCounts = OrderTab.entries.associateWith { dashboard?.orderCount(it) ?: 0 }

    Scaffold(
        bottomBar = {
            NavigationBar {
                OwnerTab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            if (t == OwnerTab.Orders && (dashboard?.actionableOrderCount ?: 0) > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge {
                                            val count = dashboard?.actionableOrderCount ?: 0
                                            Text(if (count > 9) "9+" else count.toString(), style = MaterialTheme.typography.labelSmall)
                                        }
                                    },
                                ) {
                                    Icon(t.icon, contentDescription = t.title)
                                }
                            } else {
                                Icon(t.icon, contentDescription = t.title)
                            }
                        },
                        label = { Text(t.title, style = MaterialTheme.typography.labelMedium) },
                        alwaysShowLabel = true,
                    )
                }
            }
        }
    ) { paddingValues ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (hotel.approvalStatus != null && hotel.approvalStatus != "APPROVED") {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Hotel status: ${hotel.approvalStatus}. Customers cannot order until an admin approves it.",
                        Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            pushSetupMessage?.let { message ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(message, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Box(Modifier.weight(1f)) {
                when (tab) {
                    OwnerTab.Dashboard -> DashboardScreen(dashboardVm)
                    OwnerTab.Orders -> OrdersBoardScreen(
                        koinViewModel(key = "${user.id}-owner-orders-${hotel.id}") { parametersOf(hotel.id) },
                        tabCounts,
                        dashboardVm,
                    )
                    OwnerTab.Menu -> OwnerMenuScreen(koinViewModel(key = "${user.id}-owner-menu-${hotel.id}") { parametersOf(hotel.id) })
                    OwnerTab.Hotel -> HotelFormScreen(hotel, state.saving, state.message, hotelVm, session, Modifier)
                }
            }
        }
    }
}
