package dev.livin.nammaoorufood

import dev.livin.nammaoorufood.auth.*
import dev.livin.nammaoorufood.config.AppConfig
import dev.livin.nammaoorufood.database.Database
import dev.livin.nammaoorufood.database.DatabaseFactory
import dev.livin.nammaoorufood.hotel.*
import dev.livin.nammaoorufood.notification.ExposedNotificationRepository
import dev.livin.nammaoorufood.order.*
import dev.livin.nammaoorufood.telegram.*
import dev.livin.nammaoorufood.user.ExposedUserRepository
import io.ktor.client.call.body
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import org.slf4j.LoggerFactory
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.*

class TelegramBotTest {
    @Test
    fun orderPlacedReceiptIncludesSavedItemAndPriceDetails() {
        val order = Order(
            id = 14,
            customerId = 1,
            customerName = "Ravi",
            hotelId = 1,
            hotelName = "Deva Hotel",
            status = OrderStatus.PLACED,
            total = java.math.BigDecimal("90.00"),
            note = null,
            items = listOf(
                OrderItem(1, "Dosa", java.math.BigDecimal("25.00"), 2, java.math.BigDecimal("50.00")),
                OrderItem(2, "Masala & Paneer", java.math.BigDecimal("40.00"), 1, java.math.BigDecimal("40.00")),
            ),
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
        )

        val receipt = TelegramOutbox.orderPlacedDetails(order)

        assertTrue(receipt.contains("<b>Dosa</b>\nQty: 2 × ₹25 = ₹50"))
        assertTrue(receipt.contains("<b>Masala &amp; Paneer</b>\nQty: 1 × ₹40 = ₹40"))
        assertTrue(receipt.contains("Subtotal: ₹90"))
        assertTrue(receipt.contains("<b>Grand Total: ₹90</b>"))
        assertTrue(receipt.contains("Delivery Fee: ₹0"))
        assertTrue(receipt.contains("Discount: ₹0"))
        assertTrue(receipt.contains("Tax: ₹0"))
        assertTrue(receipt.contains("Payment Method: Pay at Pickup"))
        assertTrue(receipt.contains("Payment Status: Pending"))
        assertTrue(receipt.contains("successfully sent to the hotel"))
        assertTrue(receipt.contains("use:\n/cancel 14"))

        for (status in OrderStatus.values()) {
            val message = TelegramOutbox.orderMessage(order.copy(status = status))
            assertTrue(message.contains("Order Number: #14"), "$status message should include the order number")
            assertTrue(message.contains("Hotel: Deva Hotel"), "$status message should include the hotel")
            assertTrue(message.contains("<b>Dosa</b>\nQty: 2 × ₹25 = ₹50"), "$status message should include items")
            assertTrue(message.contains("<b>Masala &amp; Paneer</b>\nQty: 1 × ₹40 = ₹40"), "$status message should escape item names")
            assertTrue(message.contains("Grand Total: ₹90"), "$status message should include the total")
            assertTrue(message.contains("Payment Method: Pay at Pickup"), "$status message should include payment details")
            assertTrue(message.contains("Date &amp; Time: 01 Jan 1970, 05:30 AM IST"), "$status message should include its update time")
            assertTrue(message.contains("<b>Powered by Namma Ooru Food</b>"), "$status message should include the footer")
        }
        val handedOver = TelegramOutbox.orderMessage(order.copy(status = OrderStatus.COMPLETED))
        assertTrue(handedOver.contains("ORDER HANDED OVER"))
        assertTrue(handedOver.contains("has been handed over to you"))
        assertFalse(handedOver.contains("ORDER COMPLETED"))

        val plainTextMessage = TelegramOutbox.orderMessage(order, html = false)
        assertTrue(plainTextMessage.contains("🛍️ ORDER PLACED"))
        assertTrue(plainTextMessage.contains("Hotel: Deva Hotel"))
        assertTrue(plainTextMessage.contains("Dosa\nQty: 2 × ₹25 = ₹50"))
        assertTrue(plainTextMessage.contains("Date & Time: 01 Jan 1970, 05:30 AM IST"))
        assertTrue(plainTextMessage.contains("Powered by Namma Ooru Food"))
        assertFalse(plainTextMessage.contains("<b>"))
    }

    private suspend inline fun <reified T> HttpClient.send(method: HttpMethod, path: String, token: String, body: T) = request(path) {
        this.method = method
        bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private class FakeTransport : TelegramTransport {
        val messages = mutableListOf<Pair<Long, String>>()
        val buttons = mutableListOf<String?>()
        val parseModes = mutableListOf<String?>()
        var commandRegistrationCount = 0
        var fail: Int? = null
        var incoming: List<TelegramUpdate> = emptyList()
        var lastOffset: Long? = null
        override fun setCommands() {
            commandRegistrationCount++
        }
        override fun updates(offset: Long?): List<TelegramUpdate> {
            lastOffset = offset
            return incoming
        }
        override fun send(chatId: Long, text: String, miniAppUrl: String?, parseMode: String?) {
            fail?.let { throw TelegramApiException(it, 1) }
            messages.add(chatId to text)
            buttons.add(miniAppUrl)
            parseModes.add(parseMode)
        }
    }

    @Test
    fun chatCancellationAndOrderNotifications() = testApplication {
        val config = AppConfig.fromEnv(System.getenv() + mapOf(
            "APP_ENV" to "test",
            "DB_URL" to testDatabaseUrl(),
            "LOGIN_RATE_LIMIT_PER_MINUTE" to "1000",
            "TELEGRAM_BOT_POLLING_ENABLED" to "false",
            "TELEGRAM_BOT_TOKEN" to "123:test-token",
        ))
        application { module(config, testImageKit()) }
        val http = createClient { install(ContentNegotiation) { json() } }
        http.get("/health")
        val source = DatabaseFactory.createDataSource(config.database)
        try {
            val db = Database(source)
            val users = ExposedUserRepository()
            val auth = AuthService(db, users, ExposedSessionRepository(), PasswordHasher(), TokenService(config.auth))
            val orders = OrderService(db, ExposedOrderRepository(), ExposedHotelRepository(), ExposedNotificationRepository())
            val fake = FakeTransport()
            val miniAppUrl = "https://miniapp.example.com"
            val bot = TelegramBot(db, auth, orders, fake, LoggerFactory.getLogger("TelegramBotTest"), miniAppUrl)
            val telegramId = System.currentTimeMillis()
            val chatId = telegramId
            db.transaction { conn -> conn.createStatement().use { it.executeUpdate("UPDATE telegram_bot_state SET next_offset = NULL, last_update_at = NULL WHERE id = 1") } }
            fun update(id: Long, userId: Long, text: String) = TelegramUpdate(
                id, TelegramMessage(TelegramSender(userId, "Ravi"), TelegramChat(userId, "private"), text),
            )
            val fields = sortedMapOf("auth_date" to Instant.now().epochSecond.toString(),
                "user" to """{"id":$telegramId,"first_name":"Ravi"}""")
            fun hmac(key: ByteArray, value: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(key, "HmacSHA256"))
                doFinal(value)
            }
            val secret = hmac("WebAppData".toByteArray(), "123:test-token".toByteArray())
            val signature = hmac(secret, fields.entries.joinToString("\n") { "${it.key}=${it.value}" }.toByteArray())
                .joinToString("") { "%02x".format(it) }
            val initData = fields.entries.joinToString("&") {
                "${it.key}=${URLEncoder.encode(it.value, StandardCharsets.UTF_8)}"
            } + "&hash=$signature"
            val loginResponse = http.post("/auth/telegram") {
                contentType(ContentType.Application.Json)
                setBody(TelegramLoginRequest(initData))
            }
            assertEquals(HttpStatusCode.OK, loginResponse.status)
            val telegramAccount = loginResponse.body<AuthResponse>()
            val customer = telegramAccount.accessToken
            suspend fun login(username: String, password: String): String = http.post("/auth/login") {
                contentType(ContentType.Application.Json)
                setBody(LoginRequest(username, password))
            }.body<AuthResponse>().accessToken
            val owner = login("owner", "owner12345")
            val admin = login("admin", "admin12345")
            val hotel = http.send(HttpMethod.Post, "/owner/hotels", owner, HotelRequest("Telegram Test", null, "Street")).body<HotelDto>()
            http.send(HttpMethod.Patch, "/admin/hotels/${hotel.id}/approval", admin, ApprovalRequest(ApprovalStatus.APPROVED))
            http.send(HttpMethod.Put, "/owner/hotels/${hotel.id}/hours", owner, OperatingHoursRequest((1..7).map { OperatingHourDto(it, "00:00", "23:59") }))
            http.send(HttpMethod.Patch, "/owner/hotels/${hotel.id}/accepting-orders", owner, AcceptingOrdersRequest(true))
            val item = http.send(HttpMethod.Post, "/hotels/${hotel.id}/menu/items", owner, FoodItemRequest("Dosa", null, "25")).body<FoodItemDto>()
            val secondItem = http.send(HttpMethod.Post, "/hotels/${hotel.id}/menu/items", owner, FoodItemRequest("Masala & Paneer", null, "40")).body<FoodItemDto>()
            suspend fun place(items: List<OrderLineRequest> = listOf(OrderLineRequest(item.id, 1))): OrderDto =
                http.send(HttpMethod.Post, "/orders", customer, PlaceOrderRequest(hotel.id, items)).body()
            val first = place(listOf(OrderLineRequest(item.id, 2), OrderLineRequest(secondItem.id, 1)))
            assertFailsWith<IllegalStateException> {
                db.transaction { conn ->
                    orders.cancelCustomerOrder(conn, telegramAccount.user.id, first.id)
                    throw IllegalStateException("rollback test")
                }
            }
            assertEquals(OrderStatus.PLACED, http.get("/orders/${first.id}") { bearerAuth(customer) }.body<OrderDto>().status)
            val cancelledBeforeCommit = db.transaction { conn ->
                conn.prepareStatement("SELECT COUNT(*) FROM telegram_outbox WHERE order_id = ? AND order_status = 'CANCELLED'").use {
                    it.setLong(1, first.id)
                    it.executeQuery().use { rs -> check(rs.next()); rs.getInt(1) }
                }
            }
            assertEquals(0, cancelledBeforeCommit)
            assertFalse(bot.deliverOnce(), "No messages should be sent before the customer starts the bot")
            fake.incoming = listOf(update(telegramId, telegramId, "/start"))
            bot.pollOnce()
            fake.incoming = emptyList()
            bot.pollOnce()
            assertEquals(telegramId + 1, fake.lastOffset)
            assertEquals(1, fake.commandRegistrationCount)
            assertEquals(
                listOf("start", "help", "orders", "cancel"),
                telegramCommandsRequest().commands.map { it.command },
            )
            bot.process(update(telegramId, telegramId, "/start"))
            bot.process(update(telegramId + 1, telegramId + 1, "/cancel ${first.id}"))
            assertEquals(OrderStatus.PLACED, http.get("/orders/${first.id}") { bearerAuth(customer) }.body<OrderDto>().status)
            bot.process(update(telegramId + 2, telegramId, "/cancel ${first.id}"))
            bot.process(update(telegramId + 2, telegramId, "/cancel ${first.id}"))
            assertEquals(OrderStatus.CANCELLED, http.get("/orders/${first.id}") { bearerAuth(customer) }.body<OrderDto>().status)

            val second = place()
            assertEquals(HttpStatusCode.OK, http.post("/orders/${second.id}/accept") { bearerAuth(owner) }.status)
            bot.process(update(telegramId + 3, telegramId, "/cancel ${second.id}"))
            for (status in listOf(OrderStatus.PREPARING, OrderStatus.READY_FOR_PICKUP, OrderStatus.COMPLETED)) {
                assertEquals(HttpStatusCode.OK, http.send(HttpMethod.Patch, "/orders/${second.id}/status", owner, StatusUpdateRequest(status)).status)
            }
            val rejected = place()
            assertEquals(HttpStatusCode.OK, http.post("/orders/${rejected.id}/reject") { bearerAuth(owner) }.status)

            fake.fail = 429
            assertTrue(bot.deliverOnce())
            val attempts = db.transaction { conn ->
                conn.prepareStatement("SELECT attempts FROM telegram_outbox WHERE user_id = ? ORDER BY id LIMIT 1").use {
                    it.setLong(1, telegramAccount.user.id)
                    it.executeQuery().use { rs -> check(rs.next()); rs.getInt(1) }
                }
            }
            assertEquals(1, attempts)
            db.transaction { conn ->
                conn.prepareStatement("UPDATE telegram_outbox SET next_attempt_at = UTC_TIMESTAMP(3) WHERE user_id = ?").use {
                    it.setLong(1, telegramAccount.user.id)
                    it.executeUpdate()
                }
            }
            fake.fail = null
            var count = 0
            while (count++ < 100 && bot.deliverOnce()) { }
            val messages = fake.messages.filter { it.first == chatId }.map { it.second }
            assertTrue(messages.any { it.contains("ORDER PLACED") && it.contains("#${first.id}") })
            val firstReceipt = messages.first { it.contains("ORDER PLACED") && it.contains("#${first.id}") }
            assertTrue(firstReceipt.contains("<b>Dosa</b>\nQty: 2 × ₹25 = ₹50"))
            assertTrue(firstReceipt.contains("<b>Masala &amp; Paneer</b>\nQty: 1 × ₹40 = ₹40"))
            assertTrue(firstReceipt.contains("Subtotal: ₹90"))
            assertTrue(firstReceipt.contains("<b>Grand Total: ₹90</b>"))
            assertTrue(firstReceipt.contains("Payment Method: Pay at Pickup"))
            assertTrue(firstReceipt.contains("Payment Status: Pending"))
            assertTrue(firstReceipt.contains("/cancel ${first.id}"))
            assertTrue(messages.any { it.contains("ORDER CANCELLED") && it.contains("#${first.id}") })
            assertTrue(messages.any { it.contains("ORDER ACCEPTED") && it.contains("order number shown above") })
            assertTrue(messages.any { it.contains("no longer be cancelled") })
            assertTrue(messages.any { it.contains("BEING PREPARED") })
            assertTrue(messages.any { it.contains("READY FOR PICKUP") })
            assertTrue(messages.any { it.contains("ORDER HANDED OVER") && it.contains("has been handed over to you") })
            assertFalse(messages.any { it.contains("ORDER COMPLETED") })
            assertTrue(messages.any { it.contains("ORDER REJECTED") })
            assertTrue(messages.any { it.contains("<b>ORDER ACCEPTED</b>") })
            val statusNotifications = messages.filter { message ->
                listOf("ORDER PLACED", "ORDER ACCEPTED", "ORDER REJECTED", "BEING PREPARED", "READY FOR PICKUP", "ORDER HANDED OVER", "ORDER CANCELLED")
                    .any { message.contains("<b>$it</b>") }
            }
            assertTrue(statusNotifications.isNotEmpty())
            assertTrue(statusNotifications.all { it.contains("🍽️ <b>ORDER SUMMARY</b>") })
            assertTrue(statusNotifications.all { it.contains("💰 <b>PRICE DETAILS</b>") })
            assertTrue(statusNotifications.all { it.contains("💳 <b>PAYMENT INFORMATION</b>") })
            assertTrue(statusNotifications.all { it.contains("Order Number: #") && !it.contains("Pickup token") })
            assertTrue(fake.parseModes.any { it == "HTML" })
            assertTrue(fake.parseModes.any { it == null }, "Command replies should remain plain text")
            assertTrue(fake.messages.any { it.first == telegramId + 1 && it.second == "Order not found." })
            assertEquals(1, messages.count { it.startsWith("Welcome") })
            assertEquals(1, fake.buttons.count { it == miniAppUrl })

            val activeOrder = place(listOf(OrderLineRequest(item.id, 2), OrderLineRequest(secondItem.id, 1)))
            bot.process(update(telegramId + 4, telegramId, "/orders"))
            assertTrue(bot.deliverOnce())
            assertTrue(bot.deliverOnce())
            val orderListMessage = fake.messages.last().second
            assertTrue(orderListMessage.contains("🛍️ ORDER PLACED"))
            assertTrue(orderListMessage.contains("Order Number: #${activeOrder.id}"))
            assertTrue(orderListMessage.contains("Hotel: Telegram Test"))
            assertTrue(orderListMessage.contains("Dosa\nQty: 2 × ₹25 = ₹50"))
            assertTrue(orderListMessage.contains("Grand Total: ₹90"))
            assertFalse(orderListMessage.contains("<b>"))

            bot.process(update(telegramId + 5, telegramId, "/orders"))
            fake.fail = 403
            assertTrue(bot.deliverOnce())
            val chatAfterBlock = db.transaction { conn ->
                conn.prepareStatement("SELECT private_chat_id FROM telegram_identities WHERE telegram_user_id = ?").use {
                    it.setLong(1, telegramId)
                    it.executeQuery().use { rs -> check(rs.next()); rs.getLong(1); rs.wasNull() }
                }
            }
            assertTrue(chatAfterBlock)
            fake.fail = null
            bot.process(update(telegramId + 6, telegramId, "/start"))
            assertTrue(bot.deliverOnce())
            assertEquals(2, fake.messages.count { it.first == chatId && it.second.startsWith("Welcome") })
        } finally {
            source.close()
        }
    }
}
