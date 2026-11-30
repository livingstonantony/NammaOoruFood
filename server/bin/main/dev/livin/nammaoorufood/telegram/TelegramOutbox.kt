package dev.livin.nammaoorufood.telegram

import dev.livin.nammaoorufood.order.Order
import dev.livin.nammaoorufood.order.OrderStatus
import java.math.BigDecimal
import java.sql.Connection

object TelegramOutbox {
    fun orderChanged(conn: Connection, order: Order) {
        val text = orderMessage(order)
        conn.prepareStatement(
            """INSERT INTO telegram_outbox (user_id, order_id, order_status, message)
               SELECT ?, ?, ?, ? FROM telegram_identities WHERE user_id = ?""",
        ).use {
            it.setLong(1, order.customerId)
            it.setLong(2, order.id)
            it.setString(3, order.status.name)
            it.setString(4, text)
            it.setLong(5, order.customerId)
            it.executeUpdate()
        }
    }

    internal fun orderMessage(order: Order): String {
        val hotelName = escapeHtml(order.hotelName)
        val (icon, title, details) = when (order.status) {
            OrderStatus.PLACED -> Triple(
                "🛍️", "ORDER PLACED",
                placedStatusDetails(order),
            )
            OrderStatus.ACCEPTED -> Triple(
                "✅", "ORDER ACCEPTED",
                "<b>$hotelName</b> has accepted your order and will prepare it shortly." +
                    order.pickupToken?.let { "\n\n🎟️ <b>Pickup token</b>\n<code>$it</code>" }.orEmpty() +
                    "\n\nWe’ll let you know when it’s ready.",
            )
            OrderStatus.REJECTED -> Triple(
                "❌", "ORDER REJECTED",
                "Unfortunately, <b>$hotelName</b> can’t prepare this order.\n\nPlease choose another open hotel.",
            )
            OrderStatus.PREPARING -> Triple(
                "👨‍🍳", "BEING PREPARED",
                "Your order is being prepared at <b>$hotelName</b>.\n\nWe’ll message you when it’s ready for pickup.",
            )
            OrderStatus.READY_FOR_PICKUP -> Triple(
                "🔔", "READY FOR PICKUP",
                "Your order at <b>$hotelName</b> is ready." +
                    order.pickupToken?.let { "\n\n🎟️ <b>Pickup token</b>\n<code>$it</code>" }.orEmpty() +
                    "\n\nShow your token when you collect your order.",
            )
            OrderStatus.COMPLETED -> Triple(
                "🎉", "ORDER COMPLETED",
                "Your order at <b>$hotelName</b> is completed.\n\nEnjoy your meal, and thanks for choosing us!",
            )
            OrderStatus.CANCELLED -> Triple(
                "↩️", "ORDER CANCELLED",
                "Your order at <b>$hotelName</b> has been cancelled.",
            )
        }
        return "$icon <b>$title</b>\n\n" +
            "━━━━━━━━━━━━━━━━━━\n\n" +
            "🧾 <b>Order Information</b>\n" +
            "Order ID: #${order.id}\n" +
            "Hotel: $hotelName\n\n" +
            "${orderSummary(order)}\n\n" +
            "━━━━━━━━━━━━━━━━━━\n\n" +
            details
    }

    internal fun orderPlacedDetails(order: Order): String =
        "${orderSummary(order)}\n\n${placedStatusDetails(order)}"

    private fun orderSummary(order: Order): String = buildString {
        append("🍽️ <b>ORDER SUMMARY</b>\n")
        order.items.forEach { item ->
            append("\n<b>${escapeHtml(item.name)}</b>\n")
            append("Qty: ${item.quantity} × ₹${money(item.unitPrice)} = ₹${money(item.lineTotal)}\n")
        }
        append("\n━━━━━━━━━━━━━━━━━━\n\n")
        append("💰 <b>PRICE DETAILS</b>\n")
        append("Subtotal: ₹${money(order.total)}\n")
        append("Delivery Fee: ₹0\n")
        append("Discount: ₹0\n")
        append("Tax: ₹0\n\n")
        append("<b>Grand Total: ₹${money(order.total)}</b>\n\n")
        append("━━━━━━━━━━━━━━━━━━\n\n")
        append("💳 <b>PAYMENT INFORMATION</b>\n")
        append("Payment Method: Pay at Pickup\n")
        append("Payment Status: Pending")
    }

    private fun placedStatusDetails(order: Order): String = buildString {
        append("📦 Your order has been successfully sent to the hotel.\n\n")
        append("To cancel your order before the hotel responds, use:\n/cancel ${order.id}")
    }

    fun reply(conn: Connection, userId: Long, updateId: Long, text: String, openMiniApp: Boolean = false) {
        conn.prepareStatement("INSERT INTO telegram_outbox (user_id, update_id, message, open_mini_app) VALUES (?, ?, ?, ?)").use {
            it.setLong(1, userId)
            it.setLong(2, updateId)
            it.setString(3, text)
            it.setBoolean(4, openMiniApp)
            it.executeUpdate()
        }
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun money(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()
}
