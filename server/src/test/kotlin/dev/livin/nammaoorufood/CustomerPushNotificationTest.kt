package dev.livin.nammaoorufood

import dev.livin.nammaoorufood.order.OrderStatus
import dev.livin.nammaoorufood.push.statusNotification
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class CustomerPushNotificationTest {
    @Test
    fun customerPushContentCoversOwnerStatusTransitions() {
        val statuses = listOf(
            OrderStatus.ACCEPTED,
            OrderStatus.REJECTED,
            OrderStatus.PREPARING,
            OrderStatus.READY_FOR_PICKUP,
            OrderStatus.COMPLETED,
        )

        statuses.forEach { status ->
            val (title, body) = statusNotification(42, status, "Amma Hotel")
            assertFalse(title.isBlank())
            assertContains(body, "#42")
        }

        assertFailsWith<IllegalArgumentException> {
            statusNotification(42, OrderStatus.PLACED, "Amma Hotel")
        }
    }
}
