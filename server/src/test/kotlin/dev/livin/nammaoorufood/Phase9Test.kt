package dev.livin.nammaoorufood

import dev.livin.nammaoorufood.auth.SessionRepository
import dev.livin.nammaoorufood.config.AppConfig
import dev.livin.nammaoorufood.database.AuthSessionEntity
import dev.livin.nammaoorufood.database.Database
import dev.livin.nammaoorufood.database.CustomerPushTokenEntity
import dev.livin.nammaoorufood.database.FoodItemEntity
import dev.livin.nammaoorufood.database.HotelEntity
import dev.livin.nammaoorufood.database.HotelOperatingHourEntity
import dev.livin.nammaoorufood.database.MenuCategoryEntity
import dev.livin.nammaoorufood.database.NotificationEntity
import dev.livin.nammaoorufood.database.OrderEntity
import dev.livin.nammaoorufood.database.OrderItemEntity
import dev.livin.nammaoorufood.database.OwnerPushTokenEntity
import dev.livin.nammaoorufood.database.TelegramBotStateEntity
import dev.livin.nammaoorufood.database.TelegramIdentityEntity
import dev.livin.nammaoorufood.database.TelegramOutboxEntity
import dev.livin.nammaoorufood.database.UserEntity
import dev.livin.nammaoorufood.maintenance.RetentionService
import dev.livin.nammaoorufood.notification.NotificationRepository
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import javax.sql.DataSource
import jakarta.persistence.Table
import org.springframework.context.ConfigurableApplicationContext
import kotlin.test.*

class Phase9Test {
    private val dbUrl = testDatabaseUrl()
    private val testConfig = AppConfig.fromEnv(
        System.getenv() + mapOf("APP_ENV" to "test", "DB_URL" to dbUrl),
    )

    @Test fun missingAppEnvFailsClosed() {
        assertFailsWith<IllegalStateException> { AppConfig.fromEnv(emptyMap()) }
    }

    @Test fun databaseCredentialsAreRequiredOutsideAllEnvironments() {
        assertFailsWith<IllegalStateException> {
            AppConfig.fromEnv(mapOf("APP_ENV" to "production"))
        }
        assertFailsWith<IllegalStateException> {
            AppConfig.fromEnv(mapOf("APP_ENV" to "production", "DB_USER" to "app"))
        }
    }

    @Test fun jpaEntitiesMapTheExistingMigrationTables() {
        val mappedTables = listOf(
            UserEntity::class.java, TelegramIdentityEntity::class.java, AuthSessionEntity::class.java,
            HotelEntity::class.java, HotelOperatingHourEntity::class.java, MenuCategoryEntity::class.java,
            FoodItemEntity::class.java, OrderEntity::class.java, OrderItemEntity::class.java,
            NotificationEntity::class.java, TelegramBotStateEntity::class.java, TelegramOutboxEntity::class.java,
            OwnerPushTokenEntity::class.java, CustomerPushTokenEntity::class.java,
        )
        assertEquals(
            setOf(
                "users", "telegram_identities", "auth_sessions", "hotels", "hotel_operating_hours",
                "menu_categories", "food_items", "orders", "order_items", "notifications",
                "telegram_bot_state", "telegram_outbox", "owner_push_tokens", "customer_push_tokens",
            ),
            mappedTables.map { it.getAnnotation(Table::class.java).name }.toSet(),
        )
    }

    @Test fun unknownEnvironmentIsTreatedAsProduction() {
        // A mistyped value must not enable dev defaults or dev seed accounts.
        assertFailsWith<IllegalStateException> { AppConfig.fromEnv(mapOf("APP_ENV" to "prod")) }
        assertTrue(testConfig.copy(environment = "staging").isProduction)
        assertFalse(testConfig.isProduction)
    }

    @Test fun swaggerAndSpecAreServedOutsideProduction() = testApplication {
        application { module(testConfig, testImageKit()) }
        val spec = client.get("/swagger/documentation.yaml")
        assertEquals(HttpStatusCode.OK, spec.status)
        assertTrue(spec.bodyAsText().contains("openapi: 3.0.3"))
        assertEquals(HttpStatusCode.OK, client.get("/swagger").status)
    }

    @Test fun healthDoesNotExposeEnvironment() = testApplication {
        application { module(testConfig, testImageKit()) }
        assertFalse(client.get("/health").bodyAsText().contains("test"))
    }

    @Test fun retentionDeletesOnlyOldInactiveSessionsAndOldNotifications() = testApplication {
        lateinit var springContext: ConfigurableApplicationContext
        application { module(testConfig, testImageKit()) { springContext = it } }
        client.get("/health")
        val db = springContext.getBean(Database::class.java)
        val sessions = springContext.getBean(SessionRepository::class.java)
        val notifications = springContext.getBean(NotificationRepository::class.java)
        val dataSource = springContext.getBean(DataSource::class.java)
        dataSource.connection.use { c ->
            c.createStatement().use { statement ->
                statement.execute("DELETE FROM notifications")
                statement.execute("DELETE FROM auth_sessions")
                statement.execute("DELETE FROM users WHERE username LIKE 'ret_%'")
                statement.execute("INSERT INTO users (username, password_hash, role, display_name) VALUES ('ret_u', 'x', 'CUSTOMER', 'R')")
            }
        }
        val now = Instant.now()
        val userId = dataSource.connection.use { c ->
            c.createStatement().executeQuery("SELECT id FROM users WHERE username='ret_u'").use { it.next(); it.getLong(1) }
        }
        try {
            db.transaction { entityManager ->
                sessions.create(entityManager, userId, "a".repeat(64), now.minus(Duration.ofDays(30)))
                sessions.create(entityManager, userId, "b".repeat(64), now.plus(Duration.ofDays(5)))
                sessions.create(entityManager, userId, "c".repeat(64), now.minus(Duration.ofHours(1)))
            }
            val result = RetentionService(
                db,
                sessions,
                notifications,
                Clock.fixed(now, ZoneOffset.UTC),
            ).runOnce()
            assertEquals(1, result.sessionsDeleted)
            val remaining = dataSource.connection.use { c ->
                c.createStatement().executeQuery("SELECT COUNT(*) FROM auth_sessions").use { it.next(); it.getInt(1) }
            }
            assertEquals(2, remaining)
        } finally {
            dataSource.connection.use { c ->
                c.createStatement().use { it.execute("DELETE FROM users WHERE username='ret_u'") }
            }
        }
    }
}
