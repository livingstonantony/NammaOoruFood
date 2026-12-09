package dev.livin.nammaoorufood.maintenance

import dev.livin.nammaoorufood.auth.SessionRepository
import dev.livin.nammaoorufood.database.Database
import dev.livin.nammaoorufood.notification.NotificationRepository
import jakarta.persistence.EntityManager
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneOffset

data class RetentionResult(val sessionsDeleted: Int, val notificationsDeleted: Int)

/** Deletes expired/revoked refresh sessions and old notifications. Orders are never deleted (billing history). */
class RetentionService(
    private val db: Database,
    private val sessions: SessionRepository,
    private val notifications: NotificationRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val sessionGrace: Duration = Duration.ofDays(7),
    private val notificationRetention: Duration = Duration.ofDays(90),
) {
    fun runOnce(): RetentionResult = db.transaction { entityManager ->
        val now = clock.instant()
        val cutoff = LocalDateTime.ofInstant(now - notificationRetention, ZoneOffset.UTC)
        entityManager.createNativeQuery(
            "DELETE FROM telegram_outbox WHERE (sent_at IS NOT NULL AND sent_at < :cutoff) OR (failed_at IS NOT NULL AND failed_at < :cutoff)",
        ).setParameter("cutoff", cutoff).executeUpdate()
        RetentionResult(
            sessions.deleteInactiveBefore(entityManager, now - sessionGrace),
            notifications.deleteCreatedBefore(entityManager, now - notificationRetention),
        )
    }
}
