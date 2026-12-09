package dev.livin.nammaoorufood.hotel

import dev.livin.nammaoorufood.database.FoodItemEntity
import dev.livin.nammaoorufood.database.FoodItemJpaRepository
import dev.livin.nammaoorufood.database.HotelEntity
import dev.livin.nammaoorufood.database.HotelJpaRepository
import dev.livin.nammaoorufood.database.HotelOperatingHourEntity
import dev.livin.nammaoorufood.database.HotelOperatingHourJpaRepository
import dev.livin.nammaoorufood.database.MenuCategoryEntity
import dev.livin.nammaoorufood.database.MenuCategoryJpaRepository
import jakarta.persistence.EntityManager
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import org.springframework.stereotype.Repository

interface HotelRepository {
    fun create(entityManager: EntityManager, ownerId: Long, name: String, description: String?, address: String, phone: String?, imageUrl: String?): Hotel
    fun update(entityManager: EntityManager, id: Long, name: String, description: String?, address: String, phone: String?, imageUrl: String?)
    fun findById(entityManager: EntityManager, id: Long): Hotel?
    fun search(entityManager: EntityManager, query: String?, approvedOnly: Boolean, ownerId: Long?): List<Hotel>
    fun setApproval(entityManager: EntityManager, id: Long, status: ApprovalStatus)
    fun setAcceptingOrders(entityManager: EntityManager, id: Long, accepting: Boolean)
    fun hoursFor(entityManager: EntityManager, hotelIds: Collection<Long>): Map<Long, List<OperatingHour>>
    fun replaceHours(entityManager: EntityManager, hotelId: Long, hours: List<OperatingHour>)
    fun categories(entityManager: EntityManager, hotelId: Long): List<MenuCategory>
    fun createCategory(entityManager: EntityManager, hotelId: Long, name: String, sortOrder: Int): MenuCategory
    fun categoryBelongsToHotel(entityManager: EntityManager, categoryId: Long, hotelId: Long): Boolean
    fun foodItems(entityManager: EntityManager, hotelId: Long): List<FoodItem>
    fun findFoodItem(entityManager: EntityManager, hotelId: Long, itemId: Long): FoodItem?
    fun createFoodItem(entityManager: EntityManager, hotelId: Long, categoryId: Long?, name: String, description: String?, price: BigDecimal, available: Boolean, quantityAvailable: Int? = null, imageUrl: String? = null): FoodItem
    fun updateFoodItem(entityManager: EntityManager, hotelId: Long, itemId: Long, categoryId: Long?, name: String, description: String?, price: BigDecimal, available: Boolean, quantityAvailable: Int? = null, imageUrl: String? = null): Boolean
    fun setItemAvailability(entityManager: EntityManager, hotelId: Long, itemId: Long, available: Boolean? = null, quantityAvailable: Int? = null, updateQuantity: Boolean = false): Boolean
    fun decrementStock(entityManager: EntityManager, hotelId: Long, itemId: Long, amount: Int): Boolean
    fun deleteFoodItem(entityManager: EntityManager, hotelId: Long, itemId: Long): Boolean
}

@Repository
class JpaHotelRepository(
    private val hotels: HotelJpaRepository,
    private val hours: HotelOperatingHourJpaRepository,
    private val categories: MenuCategoryJpaRepository,
    private val foodItems: FoodItemJpaRepository,
) : HotelRepository {
    override fun create(
        entityManager: EntityManager,
        ownerId: Long,
        name: String,
        description: String?,
        address: String,
        phone: String?,
        imageUrl: String?,
    ): Hotel {
        val entity = HotelEntity().apply {
            this.ownerId = ownerId
            this.name = name
            this.description = description
            this.address = address
            this.phone = phone
            this.imageUrl = imageUrl
        }
        return hotels.saveAndFlush(entity).toHotel()
    }

    override fun update(
        entityManager: EntityManager,
        id: Long,
        name: String,
        description: String?,
        address: String,
        phone: String?,
        imageUrl: String?,
    ) {
        val entity = hotels.findById(id).orElseThrow()
        entity.name = name
        entity.description = description
        entity.address = address
        entity.phone = phone
        entity.imageUrl = imageUrl
        entity.updatedAt = utcNow()
    }

    override fun findById(entityManager: EntityManager, id: Long): Hotel? =
        hotels.findById(id).orElse(null)?.toHotel()

    override fun search(entityManager: EntityManager, query: String?, approvedOnly: Boolean, ownerId: Long?): List<Hotel> {
        val criteria = entityManager.criteriaBuilder
        val selection = criteria.createQuery(HotelEntity::class.java)
        val root = selection.from(HotelEntity::class.java)
        val predicates = buildList {
            if (approvedOnly) add(criteria.equal(root.get<ApprovalStatus>("approvalStatus"), ApprovalStatus.APPROVED))
            if (ownerId != null) add(criteria.equal(root.get<Long>("ownerId"), ownerId))
            if (!query.isNullOrBlank()) {
                val escaped = query.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
                val pattern = "%${escaped.lowercase()}%"
                add(
                    criteria.or(
                        criteria.like(criteria.lower(root.get("name")), pattern, '\\'),
                        criteria.like(criteria.lower(root.get("address")), pattern, '\\'),
                    ),
                )
            }
        }
        selection.select(root).where(*predicates.toTypedArray())
            .orderBy(criteria.asc(root.get<String>("name")))
        return entityManager.createQuery(selection).resultList.map { it.toHotel() }
    }

    override fun setApproval(entityManager: EntityManager, id: Long, status: ApprovalStatus) {
        val entity = hotels.findById(id).orElseThrow()
        entity.approvalStatus = status
        if (status != ApprovalStatus.APPROVED) entity.acceptingOrders = false
        entity.updatedAt = utcNow()
    }

    override fun setAcceptingOrders(entityManager: EntityManager, id: Long, accepting: Boolean) {
        val entity = hotels.findById(id).orElseThrow()
        entity.acceptingOrders = accepting
        entity.updatedAt = utcNow()
    }

    override fun hoursFor(entityManager: EntityManager, hotelIds: Collection<Long>): Map<Long, List<OperatingHour>> {
        if (hotelIds.isEmpty()) return emptyMap()
        return hours.findAllByHotelIdInOrderByDayOfWeekAsc(hotelIds)
            .map { it.hotelId to OperatingHour(it.dayOfWeek, it.opensAt, it.closesAt) }
            .groupBy({ it.first }, { it.second })
    }

    override fun replaceHours(entityManager: EntityManager, hotelId: Long, hours: List<OperatingHour>) {
        this.hours.deleteAllByHotelId(hotelId)
        this.hours.flush()
        this.hours.saveAll(hours.map { hour ->
            HotelOperatingHourEntity().apply {
                this.hotelId = hotelId
                dayOfWeek = hour.dayOfWeek
                opensAt = hour.opensAt
                closesAt = hour.closesAt
            }
        })
    }

    override fun categories(entityManager: EntityManager, hotelId: Long): List<MenuCategory> =
        categories.findAllByHotelIdOrderBySortOrderAscNameAsc(hotelId).map {
            MenuCategory(requireNotNull(it.id), it.hotelId, it.name, it.sortOrder)
        }

    override fun createCategory(entityManager: EntityManager, hotelId: Long, name: String, sortOrder: Int): MenuCategory {
        val entity = categories.saveAndFlush(
            MenuCategoryEntity().apply {
                this.hotelId = hotelId
                this.name = name
                this.sortOrder = sortOrder
            },
        )
        return MenuCategory(requireNotNull(entity.id), entity.hotelId, entity.name, entity.sortOrder)
    }

    override fun categoryBelongsToHotel(entityManager: EntityManager, categoryId: Long, hotelId: Long): Boolean =
        categories.existsByIdAndHotelId(categoryId, hotelId)

    override fun foodItems(entityManager: EntityManager, hotelId: Long): List<FoodItem> =
        foodItems.findAllByHotelIdOrderByNameAsc(hotelId).map { it.toFoodItem() }

    override fun findFoodItem(entityManager: EntityManager, hotelId: Long, itemId: Long): FoodItem? =
        foodItems.findByIdAndHotelId(itemId, hotelId)?.toFoodItem()

    override fun createFoodItem(
        entityManager: EntityManager,
        hotelId: Long,
        categoryId: Long?,
        name: String,
        description: String?,
        price: BigDecimal,
        available: Boolean,
        quantityAvailable: Int?,
        imageUrl: String?,
    ): FoodItem {
        val entity = foodItems.saveAndFlush(
            FoodItemEntity().apply {
                this.hotelId = hotelId
                this.categoryId = categoryId
                this.name = name
                this.description = description
                this.price = price
                this.available = available
                this.quantityAvailable = quantityAvailable
                this.imageUrl = imageUrl
            },
        )
        return entity.toFoodItem()
    }

    override fun updateFoodItem(
        entityManager: EntityManager,
        hotelId: Long,
        itemId: Long,
        categoryId: Long?,
        name: String,
        description: String?,
        price: BigDecimal,
        available: Boolean,
        quantityAvailable: Int?,
        imageUrl: String?,
    ): Boolean {
        val item = foodItems.findByIdAndHotelId(itemId, hotelId) ?: return false
        item.categoryId = categoryId
        item.name = name
        item.description = description
        item.price = price
        item.available = available
        item.quantityAvailable = quantityAvailable
        item.imageUrl = imageUrl
        item.updatedAt = utcNow()
        return true
    }

    override fun setItemAvailability(
        entityManager: EntityManager,
        hotelId: Long,
        itemId: Long,
        available: Boolean?,
        quantityAvailable: Int?,
        updateQuantity: Boolean,
    ): Boolean {
        val item = foodItems.findByIdAndHotelId(itemId, hotelId) ?: return false
        if (available != null) item.available = available
        if (updateQuantity || quantityAvailable != null) {
            item.quantityAvailable = quantityAvailable
            if (quantityAvailable != null && quantityAvailable > 0 && available == null) item.available = true
        }
        item.updatedAt = utcNow()
        return true
    }

    override fun decrementStock(entityManager: EntityManager, hotelId: Long, itemId: Long, amount: Int): Boolean {
        val item = foodItems.findByIdAndHotelId(itemId, hotelId) ?: return false
        val current = item.quantityAvailable ?: return true
        item.quantityAvailable = (current - amount).coerceAtLeast(0)
        if (item.quantityAvailable == 0) item.available = false
        item.updatedAt = utcNow()
        return true
    }

    override fun deleteFoodItem(entityManager: EntityManager, hotelId: Long, itemId: Long): Boolean {
        val item = foodItems.findByIdAndHotelId(itemId, hotelId) ?: return false
        foodItems.delete(item)
        return true
    }

    private fun HotelEntity.toHotel() = Hotel(
        requireNotNull(id),
        ownerId,
        name,
        description,
        address,
        phone,
        approvalStatus,
        acceptingOrders,
        imageUrl,
    )

    private fun FoodItemEntity.toFoodItem() = FoodItem(
        requireNotNull(id),
        hotelId,
        categoryId,
        name,
        description,
        price,
        available,
        quantityAvailable,
        imageUrl,
    )

    private fun utcNow() = LocalDateTime.now(ZoneOffset.UTC)
}
