package dev.livin.nammaoorufood.push

import com.google.firebase.messaging.AndroidConfig
import com.google.firebase.messaging.AndroidNotification
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.MulticastMessage
import com.google.firebase.messaging.Notification
import dev.livin.nammaoorufood.auth.UserPrincipal
import dev.livin.nammaoorufood.database.CustomerPushTokenEntity
import dev.livin.nammaoorufood.database.CustomerPushTokenJpaRepository
import dev.livin.nammaoorufood.database.Database
import dev.livin.nammaoorufood.order.OrderStatus
import dev.livin.nammaoorufood.plugins.ValidationException
import dev.livin.nammaoorufood.user.Role
import jakarta.persistence.EntityManager
import kotlinx.serialization.Serializable
import org.slf4j.Logger
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.springframework.stereotype.Repository

@Serializable
data class CustomerPushTokenRequest(val token: String)

interface CustomerPushTokenRepository {
    fun register(entityManager: EntityManager, customerId: Long, token: String)
    fun tokensForCustomer(entityManager: EntityManager, customerId: Long): List<String>
    fun remove(entityManager: EntityManager, customerId: Long, tokens: Collection<String>)
}

@Repository
class JpaCustomerPushTokenRepository(private val tokenRepository: CustomerPushTokenJpaRepository) : CustomerPushTokenRepository {
    override fun register(entityManager: EntityManager, customerId: Long, token: String) {
        val now = LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC)
        val hash = pushTokenHash(token)
        val entity = tokenRepository.findById(hash).orElseGet {
            CustomerPushTokenEntity().apply { tokenHash = hash }
        }.apply {
            this.customerId = customerId
            this.token = token
            createdAt = now
            updatedAt = now
        }
        tokenRepository.save(entity)
    }

    override fun tokensForCustomer(entityManager: EntityManager, customerId: Long): List<String> =
        tokenRepository.findAllByCustomerId(customerId).map { it.token }

    override fun remove(entityManager: EntityManager, customerId: Long, tokens: Collection<String>) {
        val hashes = tokens.map(::pushTokenHash).toSet()
        if (hashes.isEmpty()) return
        tokenRepository.deleteAllByCustomerIdAndTokenHashIn(customerId, hashes)
    }
}

class CustomerPushTokenService(
    private val db: Database,
    private val repository: CustomerPushTokenRepository,
) {
    fun register(principal: UserPrincipal, token: String) {
        principal.requireCustomer()
        val normalized = token.trim()
        if (normalized.isEmpty() || normalized.length > 4096) throw ValidationException("Invalid push token")
        db.transaction { conn -> repository.register(conn, principal.userId, normalized) }
    }

    fun remove(principal: UserPrincipal, token: String) {
        principal.requireCustomer()
        val normalized = token.trim()
        if (normalized.isEmpty() || normalized.length > 4096) throw ValidationException("Invalid push token")
        db.transaction { conn -> repository.remove(conn, principal.userId, listOf(normalized)) }
    }
}

private fun UserPrincipal.requireCustomer() {
    if (role != Role.CUSTOMER) {
        throw dev.livin.nammaoorufood.plugins.ForbiddenException()
    }
}

interface CustomerOrderPushSender {
    /** Returns tokens that FCM has permanently invalidated. */
    fun sendStatusUpdate(tokens: List<String>, orderId: Long, status: OrderStatus, hotelName: String): Set<String>
}

class FirebaseCustomerOrderPushSender(
    private val messaging: FirebaseMessaging,
    private val log: Logger,
) : CustomerOrderPushSender {
    override fun sendStatusUpdate(
        tokens: List<String>,
        orderId: Long,
        status: OrderStatus,
        hotelName: String,
    ): Set<String> {
        val (title, body) = statusNotification(orderId, status, hotelName)
        val invalidTokens = mutableSetOf<String>()
        tokens.chunked(500).forEach { batch ->
            val result = messaging.sendEachForMulticast(
                MulticastMessage.builder()
                    .addAllTokens(batch)
                    .setNotification(Notification.builder().setTitle(title).setBody(body).build())
                    .setAndroidConfig(
                        AndroidConfig.builder()
                            .setPriority(AndroidConfig.Priority.HIGH)
                            .setNotification(AndroidNotification.builder().setChannelId("customer_order_updates").build())
                            .build(),
                    )
                    .putData("orderId", orderId.toString())
                    .putData("status", status.name)
                    .build(),
            )
            result.responses.forEachIndexed { index, response ->
                if (!response.isSuccessful) {
                    val errorCode = response.exception?.messagingErrorCode
                    if (errorCode == MessagingErrorCode.UNREGISTERED) {
                        invalidTokens += batch[index]
                    }
                    log.warn(
                        "Customer FCM delivery failed: code={}",
                        errorCode ?: response.exception?.javaClass?.simpleName ?: "UNKNOWN",
                    )
                }
            }
        }
        return invalidTokens
    }
}

class CustomerPushNotificationService(
    private val db: Database,
    private val repository: CustomerPushTokenRepository,
    private val sender: CustomerOrderPushSender,
    private val log: Logger,
) {
    fun notifyStatusUpdate(customerId: Long, orderId: Long, status: OrderStatus, hotelName: String) {
        if (status !in CUSTOMER_NOTIFIABLE_STATUSES) return
        val tokens = try {
            db.transaction { conn -> repository.tokensForCustomer(conn, customerId) }
        } catch (e: Exception) {
            log.warn("Could not load customer push tokens: {}", e.javaClass.simpleName)
            return
        }
        if (tokens.isEmpty()) {
            log.info("No customer FCM token registered for order status update: orderId={}, status={}", orderId, status)
            return
        }

        val invalidTokens = try {
            sender.sendStatusUpdate(tokens, orderId, status, hotelName)
        } catch (e: Exception) {
            log.warn("Customer order-status push delivery failed: {}", e.javaClass.simpleName)
            return
        }
        if (invalidTokens.isNotEmpty()) {
            try {
                db.transaction { conn -> repository.remove(conn, customerId, invalidTokens) }
            } catch (e: Exception) {
                log.warn("Could not remove invalid customer push tokens: {}", e.javaClass.simpleName)
            }
        }
    }
}

internal fun statusNotification(orderId: Long, status: OrderStatus, hotelName: String): Pair<String, String> =
    when (status) {
        OrderStatus.ACCEPTED -> "Order accepted" to "$hotelName accepted your order #$orderId."
        OrderStatus.REJECTED -> "Order rejected" to "$hotelName could not accept your order #$orderId."
        OrderStatus.PREPARING -> "Preparing your food" to "$hotelName is preparing order #$orderId."
        OrderStatus.READY_FOR_PICKUP -> "Order ready for pickup" to
            "Order #$orderId is ready at $hotelName. Show this order number at the counter."
        OrderStatus.COMPLETED -> "Order completed" to "Order #$orderId has been picked up. Thank you!"
        else -> throw IllegalArgumentException("Unsupported customer order status: $status")
    }

private val CUSTOMER_NOTIFIABLE_STATUSES = setOf(
    OrderStatus.ACCEPTED,
    OrderStatus.REJECTED,
    OrderStatus.PREPARING,
    OrderStatus.READY_FOR_PICKUP,
    OrderStatus.COMPLETED,
)
