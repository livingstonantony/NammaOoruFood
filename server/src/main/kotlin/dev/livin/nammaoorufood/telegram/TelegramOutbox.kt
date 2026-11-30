package dev.livin.nammaoorufood.telegram

import dev.livin.nammaoorufood.order.Order
import dev.livin.nammaoorufood.order.OrderStatus
import java.sql.Connection

object TelegramOutbox {
    fun orderChanged(conn: Connection, order: Order) {
        val hotelName = escapeHtml(order.hotelName)
        val (icon, title, details) = when (order.status) {
            OrderStatus.PLACED -> Triple(
                "🛍️", "ORDER PLACED",
                "Your order has been sent to the hotel.\n\n" +
                    "💳 <b>Payment</b>\nPay when you pick up your order.\n\n" +
                    "To cancel before the hotel responds, send /cancel ${order.id}.",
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
        val text = "$icon <b>$title</b>\n" +
            "━━━━━━━━━━━━━━\n\n" +
            "🧾 <b>Order</b> <code>#${order.id}</code>\n" +
            "🏪 <b>Hotel</b> $hotelName\n\n" +
            details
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
}
