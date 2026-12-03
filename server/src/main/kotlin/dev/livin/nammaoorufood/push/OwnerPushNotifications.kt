package dev.livin.nammaoorufood.push

import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.AndroidConfig
import com.google.firebase.messaging.AndroidNotification
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.MulticastMessage
import com.google.firebase.messaging.Notification
import dev.livin.nammaoorufood.auth.UserPrincipal
import dev.livin.nammaoorufood.config.AppConfig
import dev.livin.nammaoorufood.database.Database
import dev.livin.nammaoorufood.database.OwnerPushTokensTable
import dev.livin.nammaoorufood.plugins.ValidationException
import dev.livin.nammaoorufood.user.Role
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.upsert
import org.slf4j.Logger
import kotlinx.serialization.Serializable
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.sql.Connection
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

@Serializable
data class OwnerPushTokenRequest(val token: String)

internal fun pushTokenHash(token: String): String =
    MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

interface OwnerPushTokenRepository {
    fun register(conn: Connection, ownerId: Long, token: String)
    fun tokensForOwner(conn: Connection, ownerId: Long): List<String>
    fun remove(conn: Connection, ownerId: Long, tokens: Collection<String>)
}

class ExposedOwnerPushTokenRepository : OwnerPushTokenRepository {
    override fun register(conn: Connection, ownerId: Long, token: String) {
        val now = LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC)
        val hash = pushTokenHash(token)
        OwnerPushTokensTable.upsert {
            it[OwnerPushTokensTable.tokenHash] = hash
            it[OwnerPushTokensTable.ownerId] = ownerId
            it[OwnerPushTokensTable.token] = token
            it[createdAt] = now
            it[updatedAt] = now
        }
    }

    override fun tokensForOwner(conn: Connection, ownerId: Long): List<String> =
        OwnerPushTokensTable.selectAll()
            .where { OwnerPushTokensTable.ownerId eq ownerId }
            .map { it[OwnerPushTokensTable.token] }

    override fun remove(conn: Connection, ownerId: Long, tokens: Collection<String>) {
        val hashes = tokens.map(::pushTokenHash)
        if (hashes.isEmpty()) return
        OwnerPushTokensTable.deleteWhere {
            (OwnerPushTokensTable.ownerId eq ownerId) and (OwnerPushTokensTable.tokenHash inList hashes)
        }
    }
}

class OwnerPushTokenService(
    private val db: Database,
    private val repository: OwnerPushTokenRepository,
) {
    fun register(principal: UserPrincipal, token: String) {
        principal.requireOwner()
        val normalized = token.trim()
        if (normalized.isEmpty() || normalized.length > 4096) throw ValidationException("Invalid push token")
        db.transaction { conn -> repository.register(conn, principal.userId, normalized) }
    }

    fun remove(principal: UserPrincipal, token: String) {
        principal.requireOwner()
        val normalized = token.trim()
        if (normalized.isEmpty() || normalized.length > 4096) throw ValidationException("Invalid push token")
        db.transaction { conn -> repository.remove(conn, principal.userId, listOf(normalized)) }
    }
}

private fun UserPrincipal.requireOwner() {
    if (role != Role.HOTEL_OWNER) {
        throw dev.livin.nammaoorufood.plugins.ForbiddenException()
    }
}

interface OwnerOrderPushSender {
    /** Returns tokens that FCM has permanently invalidated. */
    fun sendNewOrder(tokens: List<String>, orderId: Long): Set<String>
}

class FirebaseOwnerOrderPushSender(private val messaging: FirebaseMessaging) : OwnerOrderPushSender {
    override fun sendNewOrder(tokens: List<String>, orderId: Long): Set<String> {
        val invalidTokens = mutableSetOf<String>()
        tokens.chunked(500).forEach { batch ->
            val message = MulticastMessage.builder()
                .addAllTokens(batch)
                .setNotification(
                    Notification.builder()
                        .setTitle("New order received")
                        .setBody("Order #$orderId is waiting for your response.")
                        .build(),
                )
                .setAndroidConfig(
                    AndroidConfig.builder()
                        .setNotification(AndroidNotification.builder().setChannelId("new_orders_v2").build())
                        .build(),
                )
                .putData("orderId", orderId.toString())
                .build()
            val result = messaging.sendEachForMulticast(message)
            result.responses.forEachIndexed { index, response ->
                if (!response.isSuccessful &&
                    response.exception?.messagingErrorCode == MessagingErrorCode.UNREGISTERED
                ) {
                    invalidTokens += batch[index]
                }
            }
        }
        return invalidTokens
    }
}

class OwnerPushNotificationService(
    private val db: Database,
    private val repository: OwnerPushTokenRepository,
    private val sender: OwnerOrderPushSender,
    private val log: Logger,
) {
    fun notifyNewOrder(ownerId: Long, orderId: Long) {
        val tokens = try {
            db.transaction { conn -> repository.tokensForOwner(conn, ownerId) }
        } catch (e: Exception) {
            log.warn("Could not load owner push tokens: {}", e.javaClass.simpleName)
            return
        }
        if (tokens.isEmpty()) return

        val invalidTokens = try {
            sender.sendNewOrder(tokens, orderId)
        } catch (e: Exception) {
            log.warn("New-order push delivery failed: {}", e.javaClass.simpleName)
            return
        }
        if (invalidTokens.isNotEmpty()) {
            try {
                db.transaction { conn -> repository.remove(conn, ownerId, invalidTokens) }
            } catch (e: Exception) {
                log.warn("Could not remove invalid owner push tokens: {}", e.javaClass.simpleName)
            }
        }
    }
}

fun initializeFirebaseMessaging(config: AppConfig): FirebaseMessaging? {
    val projectId = config.firebaseProjectId ?: return null
    val credentialsPath = Path.of(requireNotNull(config.firebaseServiceAccountPath)).toAbsolutePath().normalize()
    require(Files.isRegularFile(credentialsPath) && Files.isReadable(credentialsPath)) {
        "Firebase service account file is not readable"
    }
    val appName = "namma-ooru-food-owner-push"
    val app = FirebaseApp.getApps().firstOrNull { it.name == appName } ?: run {
        val credentials = Files.newInputStream(credentialsPath).use {
            com.google.auth.oauth2.GoogleCredentials.fromStream(it)
        }
        FirebaseApp.initializeApp(
            FirebaseOptions.builder()
                .setCredentials(credentials)
                .setProjectId(projectId)
                .build(),
            appName,
        )
    }
    return FirebaseMessaging.getInstance(app)
}
