package dev.livin.nammaoorufood

import com.google.firebase.messaging.FirebaseMessaging
import com.zaxxer.hikari.HikariDataSource
import dev.livin.nammaoorufood.admin.AdminRepository
import dev.livin.nammaoorufood.admin.AdminService
import dev.livin.nammaoorufood.admin.ExposedAdminRepository
import dev.livin.nammaoorufood.auth.AccountSeeder
import dev.livin.nammaoorufood.auth.AuthService
import dev.livin.nammaoorufood.auth.ExposedSessionRepository
import dev.livin.nammaoorufood.auth.PasswordHasher
import dev.livin.nammaoorufood.auth.SessionRepository
import dev.livin.nammaoorufood.auth.TokenService
import dev.livin.nammaoorufood.config.AppConfig
import dev.livin.nammaoorufood.database.Database
import dev.livin.nammaoorufood.database.DatabaseFactory
import dev.livin.nammaoorufood.hotel.ExposedHotelRepository
import dev.livin.nammaoorufood.hotel.HotelRepository
import dev.livin.nammaoorufood.hotel.HotelService
import dev.livin.nammaoorufood.imagekit.ImageKitConfig
import dev.livin.nammaoorufood.maintenance.RetentionService
import dev.livin.nammaoorufood.notification.ExposedNotificationRepository
import dev.livin.nammaoorufood.notification.NotificationRepository
import dev.livin.nammaoorufood.notification.NotificationService
import dev.livin.nammaoorufood.order.ExposedOrderRepository
import dev.livin.nammaoorufood.order.OrderRepository
import dev.livin.nammaoorufood.order.OrderService
import dev.livin.nammaoorufood.push.CustomerPushNotificationService
import dev.livin.nammaoorufood.push.CustomerPushTokenService
import dev.livin.nammaoorufood.push.ExposedCustomerPushTokenRepository
import dev.livin.nammaoorufood.push.ExposedOwnerPushTokenRepository
import dev.livin.nammaoorufood.push.FirebaseCustomerOrderPushSender
import dev.livin.nammaoorufood.push.FirebaseOwnerOrderPushSender
import dev.livin.nammaoorufood.push.OwnerPushNotificationService
import dev.livin.nammaoorufood.push.OwnerPushTokenService
import dev.livin.nammaoorufood.push.initializeFirebaseMessaging
import dev.livin.nammaoorufood.telegram.TelegramBot
import dev.livin.nammaoorufood.telegram.TelegramHttpTransport
import dev.livin.nammaoorufood.user.ExposedUserRepository
import dev.livin.nammaoorufood.user.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import java.time.Clock

@Configuration
class ServerConfiguration {
    private val log = LoggerFactory.getLogger(ServerConfiguration::class.java)

    @Bean
    fun appConfig(environment: Environment): AppConfig =
        AppConfig.fromSpringEnvironment(environment::getProperty)

    @Bean
    fun imageKitConfig(environment: Environment): ImageKitConfig =
        ImageKitConfig.fromProperties(environment::getProperty)

    @Bean(destroyMethod = "close")
    fun dataSource(config: AppConfig): HikariDataSource {
        DatabaseFactory.migrate(config.database)
        val dataSource = DatabaseFactory.createDataSource(config.database)
        try {
            DatabaseFactory.validateConnection(dataSource)
        } catch (failure: Throwable) {
            dataSource.close()
            throw failure
        }
        return dataSource
    }

    @Bean
    fun database(dataSource: HikariDataSource) = Database(dataSource)

    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun userRepository(): UserRepository = ExposedUserRepository()

    @Bean
    fun sessionRepository(): SessionRepository = ExposedSessionRepository()

    @Bean
    fun hotelRepository(): HotelRepository = ExposedHotelRepository()

    @Bean
    fun orderRepository(): OrderRepository = ExposedOrderRepository()

    @Bean
    fun notificationRepository(): NotificationRepository = ExposedNotificationRepository()

    @Bean
    fun adminRepository(): AdminRepository = ExposedAdminRepository()

    @Bean
    fun passwordHasher() = PasswordHasher()

    @Bean
    fun tokenService(config: AppConfig) = TokenService(config.auth)

    @Bean
    fun authService(
        database: Database,
        users: UserRepository,
        sessions: SessionRepository,
        hasher: PasswordHasher,
        tokens: TokenService,
        clock: Clock,
    ) = AuthService(database, users, sessions, hasher, tokens, clock)

    @Bean
    fun hotelService(
        database: Database,
        hotels: HotelRepository,
        users: UserRepository,
        hasher: PasswordHasher,
        clock: Clock,
    ) = HotelService(database, hotels, users, hasher, clock)

    @Bean
    fun notificationService(database: Database, repository: NotificationRepository) =
        NotificationService(database, repository)

    @Bean
    fun customerPushTokenService(database: Database) =
        CustomerPushTokenService(database, ExposedCustomerPushTokenRepository())

    @Bean
    fun ownerPushTokenService(database: Database) =
        OwnerPushTokenService(database, ExposedOwnerPushTokenRepository())

    @Bean
    fun firebaseMessaging(config: AppConfig) =
        FirebaseMessagingProvider(initializeFirebaseMessaging(config))

    @Bean
    fun pushServices(
        database: Database,
        firebaseMessaging: FirebaseMessagingProvider,
    ): PushServices {
        val messaging = firebaseMessaging.messaging ?: return PushServices(null, null)
        val ownerTokens = ExposedOwnerPushTokenRepository()
        val customerTokens = ExposedCustomerPushTokenRepository()
        val logger = LoggerFactory.getLogger("PushNotifications")
        return PushServices(
            OwnerPushNotificationService(database, ownerTokens, FirebaseOwnerOrderPushSender(messaging), logger),
            CustomerPushNotificationService(database, customerTokens, FirebaseCustomerOrderPushSender(messaging, logger), logger),
        )
    }

    @Bean
    fun orderService(
        database: Database,
        orders: OrderRepository,
        hotels: HotelRepository,
        notifications: NotificationRepository,
        pushServices: PushServices,
    ) = OrderService(
        database,
        orders,
        hotels,
        notifications,
        pushNotifications = pushServices.owner,
        customerPushNotifications = pushServices.customer,
    )

    @Bean
    fun adminService(
        database: Database,
        admin: AdminRepository,
        orders: OrderRepository,
        sessions: SessionRepository,
        users: UserRepository,
        hasher: PasswordHasher,
        clock: Clock,
    ) = AdminService(database, admin, orders, sessions, users, hasher, clock)

    @Bean
    fun accountSeeder(
        database: Database,
        users: UserRepository,
        hasher: PasswordHasher,
        config: AppConfig,
    ) = AccountSeeder(database, users, hasher, config.auth)

    @Bean
    fun retentionService(
        database: Database,
        sessions: SessionRepository,
        notifications: NotificationRepository,
        clock: Clock,
    ) = RetentionService(database, sessions, notifications, clock)

    @Bean
    fun telegramBot(
        database: Database,
        auth: AuthService,
        orders: OrderService,
        config: AppConfig,
    ): TelegramBotProvider = TelegramBotProvider(config.telegramBotToken?.let { token ->
        TelegramBot(
            database,
            auth,
            orders,
            TelegramHttpTransport(token),
            LoggerFactory.getLogger(TelegramBot::class.java),
            config.telegramMiniAppUrl,
        )
    })

    @Bean
    fun backgroundWorkers(
        retention: RetentionService,
        telegramBot: TelegramBotProvider,
        config: AppConfig,
    ) = BackgroundWorkers(retention, telegramBot, config.telegramBotPollingEnabled, log)

    @Bean
    fun startupRunner(seeder: AccountSeeder, workers: BackgroundWorkers) =
        ApplicationRunner {
            seeder.run()
            workers.start()
        }
}

data class PushServices(
    val owner: OwnerPushNotificationService?,
    val customer: CustomerPushNotificationService?,
)

data class FirebaseMessagingProvider(val messaging: FirebaseMessaging?)

data class TelegramBotProvider(val bot: TelegramBot?)
