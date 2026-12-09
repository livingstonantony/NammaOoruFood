package dev.livin.nammaoorufood.admin

import dev.livin.nammaoorufood.database.HotelJpaRepository
import dev.livin.nammaoorufood.database.UserJpaRepository
import dev.livin.nammaoorufood.database.UserEntity
import dev.livin.nammaoorufood.hotel.ApprovalStatus
import dev.livin.nammaoorufood.order.OrderStatus
import dev.livin.nammaoorufood.user.Role
import jakarta.persistence.EntityManager
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.springframework.stereotype.Repository

data class HotelSalesRaw(
    val hotelId: Long,
    val hotelName: String,
    val placed: Int,
    val completed: Int,
    val rejected: Int,
    val sales: BigDecimal,
)

interface AdminRepository {
    fun searchCustomers(entityManager: EntityManager, query: String?, active: Boolean?, limit: Int, offset: Int): List<CustomerDto>
    fun countCustomers(entityManager: EntityManager, query: String?, active: Boolean?): Int
    fun findCustomer(entityManager: EntityManager, id: Long): CustomerDto?
    fun setCustomerActive(entityManager: EntityManager, id: Long, active: Boolean)
    fun hotelSales(entityManager: EntityManager, from: Instant, to: Instant): List<HotelSalesRaw>
    fun customerCounts(entityManager: EntityManager): Pair<Int, Int>
    fun hotelCounts(entityManager: EntityManager): Pair<Int, Int>
}

@Repository
class JpaAdminRepository(
    private val users: UserJpaRepository,
    private val hotels: HotelJpaRepository,
) : AdminRepository {
    override fun searchCustomers(
        entityManager: EntityManager,
        query: String?,
        active: Boolean?,
        limit: Int,
        offset: Int,
    ): List<CustomerDto> {
        val criteria = entityManager.criteriaBuilder
        val selection = criteria.createQuery(UserEntity::class.java)
        val root = selection.from(UserEntity::class.java)
        selection.select(root).where(*customerPredicates(criteria, root, query, active).toTypedArray())
            .orderBy(criteria.desc(root.get<LocalDateTime>("createdAt")), criteria.desc(root.get<Long>("id")))
        val customers = entityManager.createQuery(selection).setFirstResult(offset).setMaxResults(limit).resultList
        if (customers.isEmpty()) return emptyList()

        val ids = customers.map { requireNotNull(it.id) }
        val orderCounts = entityManager.createQuery(
            "select o.customerId, count(o.id) from OrderEntity o where o.customerId in :ids group by o.customerId",
            Array<Any>::class.java,
        ).setParameter("ids", ids).resultList.associate { row ->
            (row[0] as Number).toLong() to (row[1] as Number).toInt()
        }
        return customers.map { it.toCustomer(orderCounts[requireNotNull(it.id)] ?: 0) }
    }

    override fun countCustomers(entityManager: EntityManager, query: String?, active: Boolean?): Int {
        val criteria = entityManager.criteriaBuilder
        val selection = criteria.createQuery(Long::class.javaObjectType)
        val root = selection.from(UserEntity::class.java)
        selection.select(criteria.count(root))
            .where(*customerPredicates(criteria, root, query, active).toTypedArray())
        return entityManager.createQuery(selection).singleResult.toInt()
    }

    override fun findCustomer(entityManager: EntityManager, id: Long): CustomerDto? {
        val customer = users.findById(id).orElse(null)?.takeIf { it.role == Role.CUSTOMER } ?: return null
        val orderCount = entityManager.createQuery(
            "select count(o.id) from OrderEntity o where o.customerId = :id",
            Long::class.javaObjectType,
        ).setParameter("id", id).singleResult.toInt()
        return customer.toCustomer(orderCount)
    }

    override fun setCustomerActive(entityManager: EntityManager, id: Long, active: Boolean) {
        val customer = users.findById(id).orElse(null)?.takeIf { it.role == Role.CUSTOMER } ?: return
        customer.active = active
        customer.updatedAt = LocalDateTime.now(ZoneOffset.UTC)
    }

    override fun hotelSales(entityManager: EntityManager, from: Instant, to: Instant): List<HotelSalesRaw> {
        val start = LocalDateTime.ofInstant(from, ZoneOffset.UTC)
        val end = LocalDateTime.ofInstant(to, ZoneOffset.UTC)
        @Suppress("UNCHECKED_CAST")
        val rows = entityManager.createNativeQuery(
            """SELECT h.id, h.name,
                SUM(CASE WHEN o.created_at >= :start AND o.created_at < :end THEN 1 ELSE 0 END) AS placed,
                SUM(CASE WHEN o.status = 'COMPLETED' AND o.updated_at >= :start AND o.updated_at < :end THEN 1 ELSE 0 END) AS completed,
                SUM(CASE WHEN o.status = 'REJECTED' AND o.updated_at >= :start AND o.updated_at < :end THEN 1 ELSE 0 END) AS rejected,
                COALESCE(SUM(CASE WHEN o.status = 'COMPLETED' AND o.updated_at >= :start AND o.updated_at < :end THEN o.total ELSE 0 END), 0) AS sales
            FROM hotels h LEFT JOIN orders o ON o.hotel_id = h.id
            GROUP BY h.id, h.name
            ORDER BY sales DESC, h.name ASC""",
        ).setParameter("start", start).setParameter("end", end).resultList as List<Array<Any?>>
        return rows.map { row ->
            HotelSalesRaw(
                (row[0] as Number).toLong(),
                row[1] as String,
                (row[2] as Number).toInt(),
                (row[3] as Number).toInt(),
                (row[4] as Number).toInt(),
                row[5] as BigDecimal,
            )
        }
    }

    override fun customerCounts(entityManager: EntityManager): Pair<Int, Int> =
        users.countByRole(Role.CUSTOMER).toInt() to users.countByRoleAndActive(Role.CUSTOMER, true).toInt()

    override fun hotelCounts(entityManager: EntityManager): Pair<Int, Int> =
        hotels.countByApprovalStatus(ApprovalStatus.APPROVED).toInt() to
            hotels.countByApprovalStatus(ApprovalStatus.PENDING).toInt()

    private fun customerPredicates(
        criteria: jakarta.persistence.criteria.CriteriaBuilder,
        root: jakarta.persistence.criteria.Root<UserEntity>,
        query: String?,
        active: Boolean?,
    ) = buildList {
        add(criteria.equal(root.get<Role>("role"), Role.CUSTOMER))
        if (!query.isNullOrBlank()) {
            val escaped = query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            val pattern = "%${escaped.lowercase()}%"
            add(
                criteria.or(
                    criteria.like(criteria.lower(root.get<String>("username")), pattern, '\\'),
                    criteria.like(criteria.lower(root.get("displayName")), pattern, '\\'),
                    criteria.like(criteria.lower(root.get("phone")), pattern, '\\'),
                ),
            )
        }
        if (active != null) add(criteria.equal(root.get<Boolean>("active"), active))
    }

    private fun UserEntity.toCustomer(orderCount: Int) = CustomerDto(
        requireNotNull(id),
        username,
        displayName,
        phone,
        active,
        createdAt.toInstant(ZoneOffset.UTC).toString(),
        orderCount,
    )
}
