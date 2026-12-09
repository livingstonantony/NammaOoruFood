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
import dev.livin.nammaoorufood.database.OwnerPushTokenEntity
import dev.livin.nammaoorufood.database.OwnerPushTokenJpaRepository
import jakarta.persistence.EntityManager
import dev.livin.nammaoorufood.plugins.ValidationException
import dev.livin.nammaoorufood.user.Role
import org.slf4j.Logger
import kotlinx.serialization.Serializable
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.springframework.stereotype.Repository

@Serializable
data class OwnerPushTokenRequest(val token: String)

internal fun pushTokenHash(token: String): String =
    MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

interface OwnerPushTokenRepository {
    fun register(entityManager: EntityManager, ownerId: Long, token: String)
    fun tokensForOwner(entityManager: EntityManager, ownerId: Long): List<String>
    fun remove(entityManager: EntityManager, ownerId: Long, tokens: Collection<String>)
}

@Repository
class JpaOwnerPushTokenRepository(private val tokenRepository: OwnerPushTokenJpaRepository) : OwnerPushTokenRepository {
    override fun register(entityManager: EntityManager, ownerId: Long, token: String) {
        val now = LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC)
        val hash = pushTokenHash(token)
        val entity = tokenRepository.findById(hash).orElseGet {
            OwnerPushTokenEntity().apply { tokenHash = hash }
        }.apply {
            this.ownerId = ownerId
            this.token = token
            createdAt = now
            updatedAt = now
        }
        tokenRepository.save(entity)
    }

    override fun tokensForOwner(entityManager: EntityManager, ownerId: Long): List<String> =
        tokenRepository.findAllByOwnerId(ownerId).map { it.token }

    override fun remove(entityManager: EntityManager, ownerId: Long, tokens: Collection<String>) {
        val hashes = tokens.map(::pushTokenHash).toSet()
        if (hashes.isEmpty()) return
        tokenRepository.deleteAllByOwnerIdAndTokenHashIn(ownerId, hashes)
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
