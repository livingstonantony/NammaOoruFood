package dev.livin.nammaoorufood.user

import dev.livin.nammaoorufood.database.UserEntity
import dev.livin.nammaoorufood.database.UserJpaRepository
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.springframework.stereotype.Repository

interface UserRepository {
    fun findByUsername(username: String): User?
    fun findById(id: Long): User?
    fun create(username: String, passwordHash: String, role: Role, displayName: String, phone: String?): User
    fun updatePasswordHashByUsername(username: String, passwordHash: String): Boolean
    fun existsWithRole(role: Role): Boolean
    fun createTelegramCustomer(displayName: String): User
}

@Repository
class JpaUserRepository(private val users: UserJpaRepository) : UserRepository {
    override fun findByUsername(username: String): User? =
        users.findFirstByUsername(username)?.toUser()

    override fun findById(id: Long): User? =
        users.findById(id).orElse(null)?.toUser()

    override fun create(username: String, passwordHash: String, role: Role, displayName: String, phone: String?): User {
        val entity = UserEntity().apply {
            this.username = username
            this.passwordHash = passwordHash
            this.role = role
            this.displayName = displayName
            this.phone = phone
        }
        return users.saveAndFlush(entity).toUser()
    }

    override fun updatePasswordHashByUsername(username: String, passwordHash: String): Boolean {
        val entity = users.findFirstByUsername(username) ?: return false
        entity.passwordHash = passwordHash
        entity.updatedAt = LocalDateTime.now(ZoneOffset.UTC)
        users.save(entity)
        return true
    }

    override fun existsWithRole(role: Role): Boolean = users.existsByRole(role)

    override fun createTelegramCustomer(displayName: String): User {
        val entity = UserEntity().apply {
            this.displayName = displayName
            role = Role.CUSTOMER
        }
        return users.saveAndFlush(entity).toUser()
    }

    private fun UserEntity.toUser() = User(
        id = requireNotNull(id),
        username = username,
        passwordHash = passwordHash,
        role = role,
        displayName = displayName,
        active = active,
    )
}
