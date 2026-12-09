package dev.livin.nammaoorufood.database

import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceContext
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

@Component
class Database(transactionManager: PlatformTransactionManager) {
    @PersistenceContext
    private lateinit var entityManager: EntityManager

    private val transactionTemplate = TransactionTemplate(transactionManager)

    fun <T> transaction(block: (EntityManager) -> T): T {
        var result: TransactionResult<T>? = null
        transactionTemplate.executeWithoutResult {
            result = TransactionResult(block(entityManager))
        }
        return checkNotNull(result).value
    }

    private data class TransactionResult<T>(val value: T)
}
