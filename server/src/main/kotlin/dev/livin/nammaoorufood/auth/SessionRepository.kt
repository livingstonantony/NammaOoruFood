package dev.livin.nammaoorufood.auth

import dev.livin.nammaoorufood.database.AuthSessionEntity
import dev.livin.nammaoorufood.database.AuthSessionJpaRepository
import jakarta.persistence.EntityManager
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.springframework.stereotype.Repository

data class AuthSession(val id: Long, val userId: Long)

interface SessionRepository {
    fun create(entityManager: EntityManager, userId: Long, refreshHash: String, expiresAt: Instant): Long
    fun findActiveByRefreshHash(entityManager: EntityManager, refreshHash: String, now: Instant): AuthSession?
    fun rotate(entityManager: EntityManager, sessionId: Long, oldHash: String, newHash: String, expiresAt: Instant): Boolean
    fun isActive(entityManager: EntityManager, sessionId: Long, now: Instant): Boolean
    fun revoke(entityManager: EntityManager, sessionId: Long, now: Instant)
    fun revokeByRefreshHash(entityManager: EntityManager, refreshHash: String, now: Instant)
    fun revokeAllForUser(entityManager: EntityManager, userId: Long, now: Instant)
    fun deleteInactiveBefore(entityManager: EntityManager, cutoff: Instant): Int
}

private fun Instant.utc() = LocalDateTime.ofInstant(this, ZoneOffset.UTC)

@Repository
class JpaSessionRepository(private val sessions: AuthSessionJpaRepository) : SessionRepository {
    override fun create(entityManager: EntityManager, userId: Long, refreshHash: String, expiresAt: Instant): Long {
        val entity = AuthSessionEntity().apply {
            this.userId = userId
            refreshTokenHash = refreshHash
            this.expiresAt = expiresAt.utc()
        }
        return requireNotNull(sessions.saveAndFlush(entity).id)
    }

    override fun findActiveByRefreshHash(entityManager: EntityManager, refreshHash: String, now: Instant): AuthSession? =
        sessions.findFirstByRefreshTokenHashAndRevokedAtIsNullAndExpiresAtAfter(refreshHash, now.utc())
            ?.let { AuthSession(requireNotNull(it.id), it.userId) }

    override fun rotate(entityManager: EntityManager, sessionId: Long, oldHash: String, newHash: String, expiresAt: Instant): Boolean =
        sessions.rotate(sessionId, oldHash, newHash, expiresAt.utc()) == 1

    override fun isActive(entityManager: EntityManager, sessionId: Long, now: Instant): Boolean =
        sessions.existsByIdAndRevokedAtIsNullAndExpiresAtAfter(sessionId, now.utc())

    override fun revoke(entityManager: EntityManager, sessionId: Long, now: Instant) {
        sessions.revoke(sessionId, now.utc())
    }

    override fun revokeByRefreshHash(entityManager: EntityManager, refreshHash: String, now: Instant) {
        sessions.revokeByRefreshHash(refreshHash, now.utc())
    }

    override fun revokeAllForUser(entityManager: EntityManager, userId: Long, now: Instant) {
        sessions.revokeAllForUser(userId, now.utc())
    }

    override fun deleteInactiveBefore(entityManager: EntityManager, cutoff: Instant): Int =
        sessions.deleteInactiveBefore(cutoff.utc())
}
