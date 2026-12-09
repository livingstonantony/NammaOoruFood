package dev.livin.nammaoorufood.telegram

import dev.livin.nammaoorufood.hotel.BUSINESS_ZONE
import dev.livin.nammaoorufood.order.Order
import dev.livin.nammaoorufood.order.OrderStatus
import dev.livin.nammaoorufood.database.TelegramOutboxEntity
import jakarta.persistence.EntityManager
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.util.Locale

object TelegramOutbox {
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH)

    fun orderChanged(entityManager: EntityManager, order: Order) {
        val text = orderMessage(order)
        entityManager.createNativeQuery(
            """INSERT INTO telegram_outbox (user_id, order_id, order_status, message)
               SELECT :userId, :orderId, :status, :message FROM telegram_identities WHERE user_id = :identityUserId""",
        ).setParameter("userId", order.customerId)
            .setParameter("orderId", order.id)
            .setParameter("status", order.status.name)
            .setParameter("message", text)
            .setParameter("identityUserId", order.customerId)
            .executeUpdate()
    }

    internal fun orderMessage(order: Order, html: Boolean = true): String {
        val hotelName = order.hotelName
        val formattedHotelName = formatText(hotelName, html)
        val (icon, title, details) = when (order.status) {
            OrderStatus.PLACED -> Triple(
                "🛍️", "ORDER PLACED",
                placedStatusDetails(order),
            )
            OrderStatus.ACCEPTED -> Triple(
                "✅", "ORDER ACCEPTED",
                "${bold(hotelName, html)} has accepted your order and will prepare it shortly." +
                    "\n\nUse the order number shown above when collecting your order." +
                    "\n\nWe’ll let you know when it’s ready.",
            )
            OrderStatus.REJECTED -> Triple(
                "❌", "ORDER REJECTED",
                "Unfortunately, ${bold(hotelName, html)} can’t prepare this order.\n\nPlease choose another open hotel.",
            )
            OrderStatus.PREPARING -> Triple(
                "👨‍🍳", "BEING PREPARED",
                "Your order is being prepared at ${bold(hotelName, html)}.\n\nWe’ll message you when it’s ready for pickup.",
            )
            OrderStatus.READY_FOR_PICKUP -> Triple(
                "🔔", "READY FOR PICKUP",
                "Your order at ${bold(hotelName, html)} is ready." +
                    "\n\nShow the order number above when you collect your order.",
            )
            OrderStatus.COMPLETED -> Triple(
                "🎉", "ORDER HANDED OVER",
                "Your order at ${bold(hotelName, html)} has been handed over to you.\n\nEnjoy your meal, and thanks for choosing us!",
            )
            OrderStatus.CANCELLED -> Triple(
                "↩️", "ORDER CANCELLED",
                "Your order at ${bold(hotelName, html)} has been cancelled.",
            )
        }
        return "$icon ${bold(title, html)}\n\n" +
            "━━━━━━━━━━━━━━━━━━\n\n" +
            "🧾 ${bold("Order Information", html)}\n" +
            "Order Number: #${order.id}\n" +
            "Hotel: $formattedHotelName\n\n" +
            "${orderSummary(order, html)}\n\n" +
            "━━━━━━━━━━━━━━━━━━\n\n" +
            details + "\n\n" +
            "━━━━━━━━━━━━━━━━━━\n\n" +
            footer(order, html)
    }

    internal fun orderPlacedDetails(order: Order): String =
        "${orderSummary(order)}\n\n${placedStatusDetails(order)}"

    private fun orderSummary(order: Order, html: Boolean = true): String = buildString {
        append("🍽️ ${bold("ORDER SUMMARY", html)}\n")
        order.items.forEach { item ->
            append("\n${bold(item.name, html)}\n")
            append("Qty: ${item.quantity} × ₹${money(item.unitPrice)} = ₹${money(item.lineTotal)}\n")
        }
        append("\n━━━━━━━━━━━━━━━━━━\n\n")
        append("💰 ${bold("PRICE DETAILS", html)}\n")
        append("Subtotal: ₹${money(order.total)}\n")
        append("Delivery Fee: ₹0\n")
        append("Discount: ₹0\n")
        append("Tax: ₹0\n\n")
        append("${bold("Grand Total: ₹${money(order.total)}", html)}\n\n")
        append("━━━━━━━━━━━━━━━━━━\n\n")
        append("💳 ${bold("PAYMENT INFORMATION", html)}\n")
        append("Payment Method: Pay at Pickup\n")
        append("Payment Status: Pending")
    }

    private fun placedStatusDetails(order: Order): String = buildString {
        append("📦 Your order has been successfully sent to the hotel.\n\n")
        append("To cancel your order before the hotel responds, use:\n/cancel ${order.id}")
    }

    private fun footer(order: Order, html: Boolean): String {
        val dateTime = order.updatedAt.atZone(BUSINESS_ZONE).format(dateTimeFormatter)
        return "🕒 ${formatText("Date & Time:", html)} $dateTime IST\n" +
            bold("Powered by Namma Ooru Food", html)
    }

    fun reply(entityManager: EntityManager, userId: Long, updateId: Long, text: String, openMiniApp: Boolean = false) {
        replies(entityManager, userId, updateId, listOf(text), openMiniApp)
    }

    fun replies(entityManager: EntityManager, userId: Long, updateId: Long, messages: List<String>, openMiniApp: Boolean = false) {
        require(messages.isNotEmpty()) { "At least one Telegram reply is required" }
        messages.forEachIndexed { index, text ->
            entityManager.persist(
                TelegramOutboxEntity().apply {
                    this.userId = userId
                    this.updateId = updateId.takeIf { index == 0 }
                    message = text
                    this.openMiniApp = openMiniApp && index == 0
                },
            )
        }
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun bold(value: String, html: Boolean): String =
        if (html) "<b>${escapeHtml(value)}</b>" else value

    private fun formatText(value: String, html: Boolean): String =
        if (html) escapeHtml(value) else value

    private fun money(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()
}
