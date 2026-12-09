package dev.livin.nammaoorufood.order

import dev.livin.nammaoorufood.auth.UserPrincipal
import dev.livin.nammaoorufood.database.Database
import dev.livin.nammaoorufood.hotel.ApprovalStatus
import dev.livin.nammaoorufood.hotel.BUSINESS_ZONE
import dev.livin.nammaoorufood.hotel.HotelRepository
import dev.livin.nammaoorufood.hotel.OperatingHours
import dev.livin.nammaoorufood.notification.NotificationRepository
import dev.livin.nammaoorufood.notification.NotificationType
import dev.livin.nammaoorufood.push.CustomerPushNotificationService
import dev.livin.nammaoorufood.push.OwnerPushNotificationService
import dev.livin.nammaoorufood.plugins.ConflictException
import dev.livin.nammaoorufood.plugins.ForbiddenException
import dev.livin.nammaoorufood.plugins.NotFoundException
import dev.livin.nammaoorufood.plugins.ValidationException
import dev.livin.nammaoorufood.user.Role
import dev.livin.nammaoorufood.websocket.ServerEventBus
import dev.livin.nammaoorufood.telegram.TelegramOutbox
import jakarta.persistence.EntityManager
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import org.springframework.dao.DataIntegrityViolationException

class OrderService(
    private val db: Database,
    private val orders: OrderRepository,
    private val hotels: HotelRepository,
    private val notifications: NotificationRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val pushNotifications: OwnerPushNotificationService? = null,
    private val customerPushNotifications: CustomerPushNotificationService? = null,
) {
    private data class PlacedOrder(val order: OrderDto, val ownerId: Long, val created: Boolean)
    private data class StatusTransition(
        val order: OrderDto,
        val customerId: Long,
        val status: OrderStatus,
        val hotelName: String,
    )

    fun place(p: UserPrincipal, req: PlaceOrderRequest, idempotencyKey: String?): Pair<OrderDto, Boolean> {
        if (p.role != Role.CUSTOMER) throw ForbiddenException()
        if (idempotencyKey != null && !KEY.matches(idempotencyKey)) throw ValidationException("Invalid Idempotency-Key")
        val note = req.note?.trim()?.takeIf { it.isNotEmpty() }
        if (note != null && note.length > 255) throw ValidationException("Note must be at most 255 characters")
        if (req.items.isEmpty()) throw ValidationException("Order must contain at least one item")
        if (req.items.any { it.quantity !in 1..MAX_QUANTITY }) throw ValidationException("Quantity must be between 1 and $MAX_QUANTITY")
        // Duplicate lines for the same item are merged.
        val quantities = req.items.groupBy { it.foodItemId }.mapValues { (_, lines) -> lines.sumOf { it.quantity } }
        if (quantities.size > MAX_LINES || quantities.values.any { it > MAX_QUANTITY }) throw ValidationException("Order is too large")

        if (idempotencyKey != null) {
            db.transaction { orders.findByIdempotencyKey(it, p.userId, idempotencyKey) }?.let { return it.toDto() to false }
        }

        val result = try {
            db.transaction { conn ->
                val hotel = hotels.findById(conn, req.hotelId)?.takeIf { it.approvalStatus == ApprovalStatus.APPROVED }
                    ?: throw NotFoundException("Hotel not found")
                val hours = hotels.hoursFor(conn, listOf(hotel.id))[hotel.id].orEmpty()
                val open = hotel.acceptingOrders && OperatingHours.isOpenAt(hours, ZonedDateTime.now(clock.withZone(BUSINESS_ZONE)))
                if (!open) throw ConflictException("Hotel is not accepting orders right now")

                val lines = quantities.map { (itemId, qty) ->
                    val item = hotels.findFoodItem(conn, hotel.id, itemId)
                        ?: throw ValidationException("Item $itemId does not belong to this hotel")
                    if (!item.available) throw ConflictException("'${item.name}' is currently unavailable")
                    val stock = item.quantityAvailable
                    if (stock != null) {
                        if (stock <= 0) throw ConflictException("'${item.name}' is out of stock")
                        if (qty > stock) throw ConflictException("Only $stock left for '${item.name}'")
                    }
                    NewOrderItem(item.id, item.name, item.price, qty)
                }
                val total = lines.fold(BigDecimal.ZERO) { acc, l -> acc + l.lineTotal }
                val id = orders.create(conn, p.userId, hotel.id, total, note, idempotencyKey, lines)
                quantities.forEach { (itemId, qty) ->
                    hotels.decrementStock(conn, hotel.id, itemId, qty)
                }
                ServerEventBus.broadcast("MENU_UPDATED", hotel.id)
                val order = orders.findById(conn, id)!!
                TelegramOutbox.orderChanged(conn, order)
                val dto = order.toDto()
                ServerEventBus.broadcast("ORDER_UPDATED", dto.id)
                PlacedOrder(dto, hotel.ownerId, true)
            }
        } catch (e: DataIntegrityViolationException) {
            // A concurrent request with the same key won the race; return its order.
            val existing = idempotencyKey?.let { key -> db.transaction { orders.findByIdempotencyKey(it, p.userId, key) } } ?: throw e
            return existing.toDto() to false
        }
        if (result.created) pushNotifications?.notifyNewOrder(result.ownerId, result.order.id)
        return result.order to result.created
    }

    fun list(p: UserPrincipal, status: OrderStatus?, page: Int, pageSize: Int): OrderPage {
        if (p.role != Role.CUSTOMER) throw ForbiddenException()
        val size = pageSize.coerceIn(1, 50)
        val pageNo = page.coerceAtLeast(1)
        return db.transaction { conn ->
            OrderPage(
                items = orders.listForCustomer(conn, p.userId, status, size, (pageNo - 1) * size).map { it.toDto() },
                page = pageNo,
                pageSize = size,
                total = orders.countForCustomer(conn, p.userId, status),
            )
        }
    }

    // Anyone not entitled to see the order gets 404 so order ids cannot be probed.
    fun get(p: UserPrincipal, id: Long): OrderDto = db.transaction { conn ->
        val order = orders.findById(conn, id) ?: throw NotFoundException("Order not found")
        val allowed = when (p.role) {
            Role.CUSTOMER -> order.customerId == p.userId
            Role.HOTEL_OWNER -> hotels.findById(conn, order.hotelId)?.ownerId == p.userId
            Role.ADMIN -> true
        }
        if (!allowed) throw NotFoundException("Order not found")
        order.toDto()
    }

    fun accept(p: UserPrincipal, orderId: Long): OrderDto = transition(p, orderId, OrderStatus.ACCEPTED)

    fun reject(p: UserPrincipal, orderId: Long): OrderDto = transition(p, orderId, OrderStatus.REJECTED)

    // Customers may cancel only their own order, and only before the hotel has responded.
    fun cancel(p: UserPrincipal, orderId: Long): OrderDto {
        if (p.role != Role.CUSTOMER) throw ForbiddenException()
        val dto = db.transaction { conn ->
            cancelCustomerOrder(conn, p.userId, orderId)
        }

        ServerEventBus.broadcast("ORDER_UPDATED", dto.id)
        ServerEventBus.broadcast("MENU_UPDATED", dto.hotelId)
        return dto
    }

    fun cancelCustomerOrder(conn: EntityManager, customerId: Long, orderId: Long): OrderDto {
        val order = orders.findByIdForUpdate(conn, orderId)?.takeIf { it.customerId == customerId }
            ?: throw NotFoundException("Order not found")
        if (!OrderStateMachine.canTransition(order.status, OrderStatus.CANCELLED)) {
            throw ConflictException("Order can no longer be cancelled")
        }
        orders.updateStatus(conn, order.id, OrderStatus.CANCELLED)
        val updated = orders.findById(conn, order.id)!!
        TelegramOutbox.orderChanged(conn, updated)
        return updated.toDto()
    }

    fun updateStatus(p: UserPrincipal, orderId: Long, status: OrderStatus): OrderDto {
        if (status == OrderStatus.ACCEPTED || status == OrderStatus.REJECTED || status == OrderStatus.PLACED || status == OrderStatus.CANCELLED) {
            throw ValidationException("Use the accept or reject endpoints for this transition")
        }
        return transition(p, orderId, status)
    }

    // The order row is locked for the whole transition, so a duplicate accept sees ACCEPTED and fails.
    private fun transition(p: UserPrincipal, orderId: Long, target: OrderStatus): OrderDto {
        if (p.role != Role.HOTEL_OWNER) throw ForbiddenException()
        val transition = db.transaction { conn ->
            val order = orders.findByIdForUpdate(conn, orderId) ?: throw NotFoundException("Order not found")
            if (hotels.findById(conn, order.hotelId)?.ownerId != p.userId) throw NotFoundException("Order not found")
            if (!OrderStateMachine.canTransition(order.status, target)) {
                throw ConflictException("Cannot change order from ${order.status} to $target")
            }
            orders.updateStatus(conn, order.id, target)
            val updated = orders.findById(conn, order.id)!!
            notify(conn, updated)
            TelegramOutbox.orderChanged(conn, updated)
            val dto = updated.toDto()
            ServerEventBus.broadcast("ORDER_UPDATED", dto.id)
            StatusTransition(dto, updated.customerId, updated.status, updated.hotelName)
        }
        customerPushNotifications?.notifyStatusUpdate(
            transition.customerId,
            transition.order.id,
            transition.status,
            transition.hotelName,
        )
        return transition.order
    }

    // Written in the same transaction as the status change, so a notification exists iff the status was persisted.
    private fun notify(conn: EntityManager, o: Order) {
        val (type, title, message) = when (o.status) {
            OrderStatus.ACCEPTED -> Triple(NotificationType.ORDER_ACCEPTED, "Order accepted", "${o.hotelName} accepted your order. Use order #${o.id} when you collect it.")
            OrderStatus.REJECTED -> Triple(NotificationType.ORDER_REJECTED, "Order rejected", "${o.hotelName} could not accept your order.")
            OrderStatus.PREPARING -> Triple(NotificationType.ORDER_PREPARING, "Preparing your food", "${o.hotelName} is preparing your order.")
            OrderStatus.READY_FOR_PICKUP -> Triple(NotificationType.ORDER_READY, "Order ready for pickup", "Your order is ready at ${o.hotelName}. Show order #${o.id} at the counter.")
            OrderStatus.COMPLETED -> Triple(NotificationType.ORDER_COMPLETED, "Order completed", "Order #${o.id} has been picked up. Thank you!")
            else -> return
        }
        notifications.insert(conn, o.customerId, o.id, type, title, message)
    }

    fun active(p: UserPrincipal): List<OrderDto> {
        if (p.role != Role.CUSTOMER) throw ForbiddenException()
        return db.transaction { conn ->
            activeCustomerOrders(conn, p.userId)
        }
    }

    fun activeCustomerOrders(conn: EntityManager, customerId: Long): List<OrderDto> =
        activeCustomerOrderDetails(conn, customerId).map { it.toDto() }

    fun activeCustomerOrderDetails(conn: EntityManager, customerId: Long): List<Order> =
        orders.listActiveForCustomer(conn, customerId)

    fun ownerOrders(p: UserPrincipal, hotelId: Long?, statuses: Set<OrderStatus>, page: Int, pageSize: Int): OrderPage {
        if (p.role != Role.HOTEL_OWNER) throw ForbiddenException()
        val size = pageSize.coerceIn(1, 100)
        val pageNo = page.coerceAtLeast(1)
        return db.transaction { conn ->
            OrderPage(
                items = orders.listForOwner(conn, p.userId, hotelId, statuses, size, (pageNo - 1) * size).map { it.toDto() },
                page = pageNo,
                pageSize = size,
                total = orders.countForOwner(conn, p.userId, hotelId, statuses),
            )
        }
    }

    fun dashboard(p: UserPrincipal): OwnerDashboard {
        if (p.role != Role.HOTEL_OWNER) throw ForbiddenException()
        val startOfDay = ZonedDateTime.now(clock.withZone(BUSINESS_ZONE)).with(LocalTime.MIN).toInstant()
        return db.transaction { conn ->
            val counts = orders.statusCountsForOwner(conn, p.userId, startOfDay)
            OwnerDashboard(
                todaySales = orders.salesForOwner(conn, p.userId, startOfDay).setScale(2).toPlainString(),
                placed = counts[OrderStatus.PLACED] ?: 0,
                accepted = counts[OrderStatus.ACCEPTED] ?: 0,
                preparing = counts[OrderStatus.PREPARING] ?: 0,
                readyForPickup = counts[OrderStatus.READY_FOR_PICKUP] ?: 0,
                completedToday = counts[OrderStatus.COMPLETED] ?: 0,
                rejectedToday = counts[OrderStatus.REJECTED] ?: 0,
            )
        }
    }

    fun salesReport(p: UserPrincipal, period: String?, fromText: String?, toText: String?): OwnerSalesReport {
        if (p.role != Role.HOTEL_OWNER) throw ForbiddenException()
        val today = clock.instant().atZone(BUSINESS_ZONE).toLocalDate()
        val (from, to) = when (period?.lowercase() ?: "today") {
            "today" -> today to today
            "week" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) to today
            "month" -> today.withDayOfMonth(1) to today
            "custom" -> {
                val fromDate = parseReportDate(fromText, "from")
                val toDate = parseReportDate(toText, "to")
                fromDate to toDate
            }
            else -> throw ValidationException("Invalid sales report period")
        }
        if (to.isBefore(from)) throw ValidationException("'to' must not be before 'from'")
        if (from.isAfter(today) || to.isAfter(today)) throw ValidationException("Future dates are not allowed")
        if (ChronoUnit.DAYS.between(from, to) > 366) throw ValidationException("Date range must not exceed 366 days")

        val start = from.atStartOfDay(BUSINESS_ZONE).toInstant()
        val endExclusive = to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant()
        return db.transaction { conn ->
            val completedOrders = orders.completedOrderSalesForOwner(conn, p.userId, start, endExclusive)
            val totalSales = completedOrders.fold(BigDecimal.ZERO) { total, order -> total + order.total }
            val dailySales = completedOrders
                .groupBy { it.completedAt.atZone(BUSINESS_ZONE).toLocalDate() }
                .mapValues { (_, sales) -> sales.fold(BigDecimal.ZERO) { total, order -> total + order.total } }
            val dailyRows = generateSequence(from) { date -> if (date == to) null else date.plusDays(1) }
                .map { date ->
                    OwnerDailySales(date.toString(), (dailySales[date] ?: BigDecimal.ZERO).moneyString())
                }
                .toList()
            val bestSellingItems = orders.bestSellingItemsForOwner(conn, p.userId, start, endExclusive)
                .map { OwnerBestSellingItem(it.name, it.quantitySold, it.sales.moneyString()) }

            OwnerSalesReport(
                from = from.toString(),
                to = to.toString(),
                today = today.toString(),
                todayEpochMillis = today.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
                totalSales = totalSales.moneyString(),
                completedOrderCount = completedOrders.size,
                averageOrderValue = if (completedOrders.isEmpty()) {
                    BigDecimal.ZERO.moneyString()
                } else {
                    totalSales.divide(BigDecimal.valueOf(completedOrders.size.toLong()), 2, RoundingMode.HALF_UP).toPlainString()
                },
                dailySales = dailyRows,
                bestSellingItems = bestSellingItems,
            )
        }
    }

    private fun parseReportDate(value: String?, name: String): LocalDate {
        if (value == null) throw ValidationException("'$name' date is required")
        return try {
            LocalDate.parse(value)
        } catch (_: DateTimeParseException) {
            throw ValidationException("'$name' must be a date in yyyy-MM-dd format")
        }
    }

    private fun BigDecimal.moneyString(): String = setScale(2, RoundingMode.HALF_UP).toPlainString()

    private companion object {
        const val MAX_QUANTITY = 20
        const val MAX_LINES = 30
        val KEY = Regex("^[A-Za-z0-9_-]{8,64}$")
    }
}
