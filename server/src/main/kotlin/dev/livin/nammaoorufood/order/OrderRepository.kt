package dev.livin.nammaoorufood.order

import dev.livin.nammaoorufood.database.HotelEntity
import dev.livin.nammaoorufood.database.OrderEntity
import dev.livin.nammaoorufood.database.OrderItemEntity
import dev.livin.nammaoorufood.database.OrderItemJpaRepository
import dev.livin.nammaoorufood.database.OrderJpaRepository
import dev.livin.nammaoorufood.database.UserEntity
import dev.livin.nammaoorufood.user.Role
import jakarta.persistence.EntityManager
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.springframework.stereotype.Repository

interface OrderRepository {
    fun create(entityManager: EntityManager, customerId: Long, hotelId: Long, total: BigDecimal, note: String?, idempotencyKey: String?, items: List<NewOrderItem>): Long
    fun findById(entityManager: EntityManager, id: Long): Order?
    fun findByIdempotencyKey(entityManager: EntityManager, customerId: Long, key: String): Order?
    fun listForCustomer(entityManager: EntityManager, customerId: Long, status: OrderStatus?, limit: Int, offset: Int): List<Order>
    fun countForCustomer(entityManager: EntityManager, customerId: Long, status: OrderStatus?): Int
    fun listActiveForCustomer(entityManager: EntityManager, customerId: Long): List<Order>
    fun listForAdmin(entityManager: EntityManager, filter: AdminOrderFilter, limit: Int, offset: Int): List<Order>
    fun countForAdmin(entityManager: EntityManager, filter: AdminOrderFilter): Int
    fun findByIdForUpdate(entityManager: EntityManager, id: Long): Order?
    fun updateStatus(entityManager: EntityManager, id: Long, status: OrderStatus)
    fun listForOwner(entityManager: EntityManager, ownerId: Long, hotelId: Long?, statuses: Collection<OrderStatus>, limit: Int, offset: Int): List<Order>
    fun countForOwner(entityManager: EntityManager, ownerId: Long, hotelId: Long?, statuses: Collection<OrderStatus>): Int
    fun statusCountsForOwner(entityManager: EntityManager, ownerId: Long, since: Instant): Map<OrderStatus, Int>
    fun salesForOwner(entityManager: EntityManager, ownerId: Long, since: Instant): BigDecimal
    fun completedOrderSalesForOwner(entityManager: EntityManager, ownerId: Long, from: Instant, to: Instant): List<CompletedOrderSale>
    fun bestSellingItemsForOwner(entityManager: EntityManager, ownerId: Long, from: Instant, to: Instant): List<BestSellingItemSale>
}

@Repository
class JpaOrderRepository(
    private val orders: OrderJpaRepository,
    private val items: OrderItemJpaRepository,
) : OrderRepository {
    override fun create(
        entityManager: EntityManager,
        customerId: Long,
        hotelId: Long,
        total: BigDecimal,
        note: String?,
        idempotencyKey: String?,
        items: List<NewOrderItem>,
    ): Long {
        val entity = orders.saveAndFlush(
            OrderEntity().apply {
                this.customerId = customerId
                this.hotelId = hotelId
                status = OrderStatus.PLACED
                this.total = total
                this.note = note
                this.idempotencyKey = idempotencyKey
            },
        )
        val id = requireNotNull(entity.id)
        this.items.saveAll(items.map { item ->
            OrderItemEntity().apply {
                orderId = id
                foodItemId = item.foodItemId
                itemName = item.name
                unitPrice = item.unitPrice
                quantity = item.quantity
                lineTotal = item.lineTotal
            }
        })
        return id
    }

    override fun findById(entityManager: EntityManager, id: Long): Order? =
        detailQuery(entityManager, "o.id = :id").setParameter("id", id).resultList.firstOrNull()?.toOrder()

    override fun findByIdempotencyKey(entityManager: EntityManager, customerId: Long, key: String): Order? =
        detailQuery(entityManager, "o.customerId = :customerId and o.idempotencyKey = :key")
            .setParameter("customerId", customerId)
            .setParameter("key", key)
            .resultList.firstOrNull()?.toOrder()

    override fun listForCustomer(
        entityManager: EntityManager,
        customerId: Long,
        status: OrderStatus?,
        limit: Int,
        offset: Int,
    ): List<Order> {
        val query = detailQuery(entityManager, buildString {
            append("o.customerId = :customerId")
            if (status != null) append(" and o.status = :status")
        }).setParameter("customerId", customerId)
        status?.let { query.setParameter("status", it) }
        return query.setFirstResult(offset).setMaxResults(limit).resultList.map { requireNotNull(it).toOrder() }
    }

    override fun countForCustomer(entityManager: EntityManager, customerId: Long, status: OrderStatus?): Int {
        val jpql = buildString {
            append("select count(o.id) from OrderEntity o where o.customerId = :customerId")
            if (status != null) append(" and o.status = :status")
        }
        val query = entityManager.createQuery(jpql, Long::class.javaObjectType).setParameter("customerId", customerId)
        status?.let { query.setParameter("status", it) }
        return query.singleResult.toInt()
    }

    override fun listActiveForCustomer(entityManager: EntityManager, customerId: Long): List<Order> =
        detailQuery(entityManager, "o.customerId = :customerId and o.status in :statuses")
            .setParameter("customerId", customerId)
            .setParameter("statuses", ACTIVE_STATUSES)
            .resultList.map { requireNotNull(it).toOrder() }

    override fun listForAdmin(
        entityManager: EntityManager,
        filter: AdminOrderFilter,
        limit: Int,
        offset: Int,
    ): List<Order> {
        val query = detailQuery(entityManager, adminWhere(filter))
        bindAdminFilter(query, filter)
        return query.setFirstResult(offset).setMaxResults(limit).resultList.map { requireNotNull(it).toOrder() }
    }

    override fun countForAdmin(entityManager: EntityManager, filter: AdminOrderFilter): Int {
        val query = entityManager.createQuery(
            "select count(o.id) from OrderEntity o where ${adminWhere(filter)}",
            Long::class.javaObjectType,
        )
        bindAdminFilter(query, filter)
        return query.singleResult.toInt()
    }

    override fun findByIdForUpdate(entityManager: EntityManager, id: Long): Order? =
        orders.findByIdForUpdate(id)?.let { findById(entityManager, id) }

    override fun updateStatus(entityManager: EntityManager, id: Long, status: OrderStatus) {
        val entity = orders.findById(id).orElseThrow()
        entity.status = status
        entity.updatedAt = utcNow()
    }

    override fun listForOwner(
        entityManager: EntityManager,
        ownerId: Long,
        hotelId: Long?,
        statuses: Collection<OrderStatus>,
        limit: Int,
        offset: Int,
    ): List<Order> {
        val where = ownerWhere(ownerId, hotelId, statuses)
        val query = detailQuery(entityManager, where)
        bindOwnerFilter(query, ownerId, hotelId, statuses)
        return query.setFirstResult(offset).setMaxResults(limit).resultList.map { requireNotNull(it).toOrder() }
    }

    override fun countForOwner(
        entityManager: EntityManager,
        ownerId: Long,
        hotelId: Long?,
        statuses: Collection<OrderStatus>,
    ): Int {
        val query = entityManager.createQuery(
            "select count(o.id) from OrderEntity o, HotelEntity h where h.id = o.hotelId and ${ownerWhere(ownerId, hotelId, statuses)}",
            Long::class.javaObjectType,
        )
        bindOwnerFilter(query, ownerId, hotelId, statuses)
        return query.singleResult.toInt()
    }

    override fun statusCountsForOwner(entityManager: EntityManager, ownerId: Long, since: Instant): Map<OrderStatus, Int> {
        val rows = entityManager.createQuery(
            """select o.status, count(o.id) from OrderEntity o, HotelEntity h
                where h.id = o.hotelId and h.ownerId = :ownerId
                and (o.status in :activeStatuses or o.updatedAt >= :since)
                group by o.status""",
        ).setParameter("ownerId", ownerId)
            .setParameter("activeStatuses", ACTIVE_STATUSES)
            .setParameter("since", since.utc())
            .resultList
        return rows.associate { row ->
            val values = row as Array<*>
            values[0] as OrderStatus to (values[1] as Number).toInt()
        }
    }

    override fun salesForOwner(entityManager: EntityManager, ownerId: Long, since: Instant): BigDecimal =
        entityManager.createQuery(
            """select coalesce(sum(o.total), 0) from OrderEntity o, HotelEntity h
                where h.id = o.hotelId and h.ownerId = :ownerId
                and o.status = :status and o.updatedAt >= :since""",
            BigDecimal::class.java,
        ).setParameter("ownerId", ownerId)
            .setParameter("status", OrderStatus.COMPLETED)
            .setParameter("since", since.utc())
            .singleResult

    override fun completedOrderSalesForOwner(
        entityManager: EntityManager,
        ownerId: Long,
        from: Instant,
        to: Instant,
    ): List<CompletedOrderSale> {
        val rows = entityManager.createQuery(
            """select o.updatedAt, o.total from OrderEntity o, HotelEntity h
                where h.id = o.hotelId and h.ownerId = :ownerId and o.status = :status
                and o.updatedAt >= :from and o.updatedAt < :to""",
        ).setParameter("ownerId", ownerId)
            .setParameter("status", OrderStatus.COMPLETED)
            .setParameter("from", from.utc())
            .setParameter("to", to.utc())
            .resultList
        return rows.map { row ->
            val values = row as Array<*>
            CompletedOrderSale((values[0] as LocalDateTime).toInstant(ZoneOffset.UTC), values[1] as BigDecimal)
        }
    }

    override fun bestSellingItemsForOwner(
        entityManager: EntityManager,
        ownerId: Long,
        from: Instant,
        to: Instant,
    ): List<BestSellingItemSale> {
        val rows = entityManager.createQuery(
            """select i.itemName, sum(i.quantity), sum(i.lineTotal)
                from OrderItemEntity i, OrderEntity o, HotelEntity h
                where o.id = i.orderId and h.id = o.hotelId and h.ownerId = :ownerId
                and o.status = :status and o.updatedAt >= :from and o.updatedAt < :to
                group by i.itemName order by sum(i.quantity) desc""",
        ).setParameter("ownerId", ownerId)
            .setParameter("status", OrderStatus.COMPLETED)
            .setParameter("from", from.utc())
            .setParameter("to", to.utc())
            .setMaxResults(5)
            .resultList
        return rows.map { row ->
            val values = row as Array<*>
            BestSellingItemSale(
                values[0] as String,
                (values[1] as Number).toLong(),
                values[2] as BigDecimal,
            )
        }
    }

    private fun detailQuery(entityManager: EntityManager, where: String) =
        entityManager.createQuery(
            """select o, u.displayName, h.name from OrderEntity o, UserEntity u, HotelEntity h
                where u.id = o.customerId and h.id = o.hotelId and $where
                order by o.createdAt desc, o.id desc""",
        )

    private fun detailRowToOrder(row: Any): Order {
        val values = row as Array<*>
        val entity = values[0] as OrderEntity
        return Order(
            id = requireNotNull(entity.id),
            customerId = entity.customerId,
            customerName = values[1] as String,
            hotelId = entity.hotelId,
            hotelName = values[2] as String,
            status = entity.status,
            total = entity.total,
            note = entity.note,
            items = items.findAllByOrderIdOrderByIdAsc(requireNotNull(entity.id)).map {
                OrderItem(it.foodItemId, it.itemName, it.unitPrice, it.quantity, it.lineTotal)
            },
            createdAt = entity.createdAt.toInstant(ZoneOffset.UTC),
            updatedAt = entity.updatedAt.toInstant(ZoneOffset.UTC),
        )
    }

    private fun Any.toOrder() = detailRowToOrder(this)

    private fun adminWhere(filter: AdminOrderFilter) = buildString {
        append("1 = 1")
        if (filter.status != null) append(" and o.status = :status")
        if (filter.hotelId != null) append(" and o.hotelId = :hotelId")
        if (filter.customerId != null) append(" and o.customerId = :customerId")
        if (filter.from != null) append(" and o.createdAt >= :from")
        if (filter.to != null) append(" and o.createdAt < :to")
    }

    private fun bindAdminFilter(query: jakarta.persistence.Query, filter: AdminOrderFilter) {
        filter.status?.let { query.setParameter("status", it) }
        filter.hotelId?.let { query.setParameter("hotelId", it) }
        filter.customerId?.let { query.setParameter("customerId", it) }
        filter.from?.let { query.setParameter("from", it.utc()) }
        filter.to?.let { query.setParameter("to", it.utc()) }
    }

    private fun ownerWhere(ownerId: Long, hotelId: Long?, statuses: Collection<OrderStatus>) = buildString {
        append("h.ownerId = :ownerId")
        if (hotelId != null) append(" and o.hotelId = :hotelId")
        if (statuses.isNotEmpty()) append(" and o.status in :statuses")
    }

    private fun bindOwnerFilter(query: jakarta.persistence.Query, ownerId: Long, hotelId: Long?, statuses: Collection<OrderStatus>) {
        query.setParameter("ownerId", ownerId)
        hotelId?.let { query.setParameter("hotelId", it) }
        if (statuses.isNotEmpty()) query.setParameter("statuses", statuses)
    }

    private fun Instant.utc() = LocalDateTime.ofInstant(this, ZoneOffset.UTC)
    private fun utcNow() = LocalDateTime.now(ZoneOffset.UTC)

    private companion object {
        val ACTIVE_STATUSES = listOf(
            OrderStatus.PLACED,
            OrderStatus.ACCEPTED,
            OrderStatus.PREPARING,
            OrderStatus.READY_FOR_PICKUP,
        )
    }
}
