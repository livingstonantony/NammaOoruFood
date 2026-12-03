package dev.livin.nammaoorufood.di

import dev.livin.nammaoorufood.auth.AuthApi
import dev.livin.nammaoorufood.auth.KtorAuthApi
import dev.livin.nammaoorufood.auth.SessionManager
import dev.livin.nammaoorufood.network.createAuthenticatedClient
import dev.livin.nammaoorufood.network.createPublicClient
import dev.livin.nammaoorufood.network.CustomerPushTokenRequest
import dev.livin.nammaoorufood.network.OwnerPushTokenRequest
import dev.livin.nammaoorufood.network.Role
import dev.livin.nammaoorufood.network.UserDto
import dev.livin.nammaoorufood.network.LiveEventBus
import dev.livin.nammaoorufood.customer.cart.CartStore
import dev.livin.nammaoorufood.customer.data.KtorShopRepository
import dev.livin.nammaoorufood.customer.data.KtorCustomerPushRepository
import dev.livin.nammaoorufood.customer.data.CustomerPushRepository
import dev.livin.nammaoorufood.customer.data.ShopRepository
import dev.livin.nammaoorufood.customer.ui.*
import dev.livin.nammaoorufood.ui.login.LoginViewModel
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import dev.livin.nammaoorufood.admin.data.AdminRepository
import dev.livin.nammaoorufood.admin.data.KtorAdminRepository
import dev.livin.nammaoorufood.admin.ui.*
import dev.livin.nammaoorufood.owner.data.KtorOwnerRepository
import dev.livin.nammaoorufood.owner.data.OwnerRepository
import dev.livin.nammaoorufood.owner.data.ImageKitUploadRepository
import dev.livin.nammaoorufood.owner.data.KtorImageKitUploadRepository
import dev.livin.nammaoorufood.owner.data.ImageKitClientConfig
import dev.livin.nammaoorufood.owner.ui.*
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

val AuthenticatedClient = named("authenticated")
private val PushTokenCleanupClient = named("push-token-cleanup")

fun appModule(platform: PlatformServices) = module {
    single<AuthApi> { KtorAuthApi(createPublicClient(platform.engine, platform.baseUrl)) }
    single<HttpClient>(PushTokenCleanupClient) { createPublicClient(platform.engine, platform.baseUrl) }
    single { CartStore() }
    single {
        val cart = get<CartStore>()
        val cleanupClient = get<HttpClient>(PushTokenCleanupClient)
        SessionManager(
            get(),
            platform.sessionStore,
            onSessionCleared = { cart.clear() },
            beforeSessionCleared = { user, accessToken ->
                val role = user?.role
                if ((role == Role.HOTEL_OWNER || role == Role.CUSTOMER) && accessToken != null) {
                    val token = platform.currentPushToken()
                    if (!token.isNullOrBlank()) {
                        val response = if (role == Role.HOTEL_OWNER) {
                            cleanupClient.delete("owner/push-tokens") {
                                bearerAuth(accessToken)
                                contentType(ContentType.Application.Json)
                                setBody(OwnerPushTokenRequest(token))
                            }
                        } else {
                            cleanupClient.delete("customer/push-tokens") {
                                bearerAuth(accessToken)
                                contentType(ContentType.Application.Json)
                                setBody(CustomerPushTokenRequest(token))
                            }
                        }
                        if (!response.status.isSuccess()) {
                            error("Push token removal request failed with status ${response.status.value}")
                        }
                    }
                }
            },
        )
    }
    single<HttpClient>(AuthenticatedClient) {
        createAuthenticatedClient(platform.engine, platform.baseUrl, get())
    }
    single { LiveEventBus(get(AuthenticatedClient), platform.baseUrl) }

    single<ShopRepository> { KtorShopRepository(get(AuthenticatedClient)) }
    single<CustomerPushRepository> { KtorCustomerPushRepository(get(AuthenticatedClient)) }
    single<AdminRepository> { KtorAdminRepository(get(AuthenticatedClient)) }
    viewModel { AdminOverviewViewModel(get(), get()) }
    viewModel { AdminHotelsViewModel(get(), get()) }
    viewModel { AdminCustomersViewModel(get()) }
    viewModel { AdminOrdersViewModel(get(), get()) }

    single<OwnerRepository> { KtorOwnerRepository(get(AuthenticatedClient)) }
    single<ImageKitUploadRepository> {
        KtorImageKitUploadRepository(
            get(AuthenticatedClient), createPublicClient(platform.engine, platform.baseUrl),
            ImageKitClientConfig.publicKey, ImageKitClientConfig.urlEndpoint,
        )
    }
    viewModel { OwnerHotelViewModel(get(), get(), get()) }
    viewModel { OwnerDashboardViewModel(get(), get()) }
    viewModel { (hotelId: Long) -> OwnerOrdersViewModel(hotelId, get(), get()) }
    viewModel { (hotelId: Long) -> OwnerMenuViewModel(hotelId, get(), get(), get()) }

    viewModel { LoginViewModel(get()) }
    viewModel { HotelListViewModel(get(), get()) }
    viewModel { (hotelId: Long) -> MenuViewModel(hotelId, get(), get(), get()) }
    viewModel { CartViewModel(get(), get()) }
    viewModel { OrdersViewModel(get(), get()) }
    viewModel { (orderId: Long) -> OrderDetailViewModel(orderId, get(), get()) }
}
