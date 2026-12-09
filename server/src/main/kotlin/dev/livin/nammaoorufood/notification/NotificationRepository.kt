package dev.livin.nammaoorufood.notification

import dev.livin.nammaoorufood.database.NotificationEntity
import dev.livin.nammaoorufood.database.NotificationJpaRepository
import jakarta.persistence.EntityManager
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlinx.serialization.Serializable
import org.springframework.stereotype.Repository

enum class NotificationType { ORDER_ACCEPTED, ORDER_REJECTED, ORDER_PREPARING, ORDER_READY, ORDER_COMPLETED }

@Serializable
data class NotificationDto(
    val id: Long,
    val orderId: Long,
    val hotelName: String? = null,
    val orderStatus: String? = null,
    val type: NotificationType,
    val title: String,
    val message: String,
    val read: Boolean,
    val createdAt: String,
)

@Serializable
data class NotificationPage(val items: List<NotificationDto>, val unreadCount: Int)

interface NotificationRepository {
    fun insert(entityManager: EntityManager, userId: Long, orderId: Long, type: NotificationType, title: String, message: String): Boolean
    fun list(entityManager: EntityManager, userId: Long, unreadOnly: Boolean, limit: Int): List<NotificationDto>
    fun unreadCount(entityManager: EntityManager, userId: Long): Int
    fun markRead(entityManager: EntityManager, userId: Long, id: Long): Boolean
    fun markAllRead(entityManager: EntityManager, userId: Long)
    fun deleteCreatedBefore(entityManager: EntityManager, cutoff: Instant): Int
}

@Repository
class JpaNotificationRepository(private val notifications: NotificationJpaRepository) : NotificationRepository {
    override fun insert(
        entityManager: EntityManager,
        userId: Long,
        orderId: Long,
        type: NotificationType,
        title: String,
        message: String,
    ): Boolean {
        val now = LocalDateTime.now(ZoneOffset.UTC)
        val updated = entityManager.createNativeQuery(
            """INSERT INTO notifications (user_id, order_id, type, title, message, read_at, created_at)
                VALUES (:userId, :orderId, :type, :title, :message, NULL, :createdAt)
                ON DUPLICATE KEY UPDATE title = VALUES(title), message = VALUES(message),
                    read_at = NULL, created_at = VALUES(created_at)""",
        ).setParameter("userId", userId)
            .setParameter("orderId", orderId)
            .setParameter("type", type.name)
            .setParameter("title", title)
            .setParameter("message", message)
            .setParameter("createdAt", now)
            .executeUpdate()
        return updated > 0
    }

    override fun list(entityManager: EntityManager, userId: Long, unreadOnly: Boolean, limit: Int): List<NotificationDto> {
        val unreadClause = if (unreadOnly) "AND n.read_at IS NULL" else ""
        @Suppress("UNCHECKED_CAST")
        val rows = entityManager.createNativeQuery(
            """SELECT n.id, n.order_id, h.name, o.status, n.type, n.title, n.message, n.read_at, n.created_at
                FROM notifications n
                LEFT JOIN orders o ON o.id = n.order_id
                LEFT JOIN hotels h ON h.id = o.hotel_id
                WHERE n.user_id = :userId $unreadClause
                ORDER BY n.created_at DESC, n.id DESC LIMIT :limit""",
        ).setParameter("userId", userId)
            .setParameter("limit", limit)
            .resultList as List<Array<Any?>>
        return rows.map { row ->
            NotificationDto(
                id = (row[0] as Number).toLong(),
                orderId = (row[1] as Number).toLong(),
                hotelName = row[2] as String?,
                orderStatus = row[3]?.toString(),
                type = NotificationType.valueOf(row[4].toString()),
                title = row[5] as String,
                message = row[6] as String,
                read = row[7] != null,
                createdAt = dateTime(requireNotNull(row[8])).toInstant(ZoneOffset.UTC).toString(),
            )
        }
    }

    override fun unreadCount(entityManager: EntityManager, userId: Long): Int =
        entityManager.createQuery(
            "select count(n.id) from NotificationEntity n where n.userId = :userId and n.readAt is null",
            Long::class.javaObjectType,
        ).setParameter("userId", userId).singleResult.toInt()

    override fun markRead(entityManager: EntityManager, userId: Long, id: Long): Boolean {
        entityManager.createQuery(
            "update NotificationEntity n set n.readAt = :now where n.id = :id and n.userId = :userId and n.readAt is null",
        ).setParameter("now", LocalDateTime.now(ZoneOffset.UTC))
            .setParameter("id", id)
            .setParameter("userId", userId)
            .executeUpdate()
        return notifications.existsById(id) &&
            entityManager.createQuery(
                "select count(n.id) from NotificationEntity n where n.id = :id and n.userId = :userId",
                Long::class.javaObjectType,
            ).setParameter("id", id).setParameter("userId", userId).singleResult > 0
    }

    override fun markAllRead(entityManager: EntityManager, userId: Long) {
        entityManager.createQuery(
            "update NotificationEntity n set n.readAt = :now where n.userId = :userId and n.readAt is null",
        ).setParameter("now", LocalDateTime.now(ZoneOffset.UTC))
            .setParameter("userId", userId)
            .executeUpdate()
    }

    override fun deleteCreatedBefore(entityManager: EntityManager, cutoff: Instant): Int =
        entityManager.createQuery("delete from NotificationEntity n where n.createdAt < :cutoff")
            .setParameter("cutoff", LocalDateTime.ofInstant(cutoff, ZoneOffset.UTC))
            .executeUpdate()

    private fun dateTime(value: Any): LocalDateTime = when (value) {
        is LocalDateTime -> value
        is java.sql.Timestamp -> value.toLocalDateTime()
        else -> LocalDateTime.parse(value.toString().replace(' ', 'T'))
    }
}
