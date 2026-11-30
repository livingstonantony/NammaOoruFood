package dev.livin.nammaoorufood.miniapp

import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.promise
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals

class CustomerApiTest {
    @Test
    fun telegramBackButtonUsesSingleRegisteredHandlerAndCanBeHidden() {
        val originalTelegram = window.asDynamic().Telegram
        val button = js(
            """({
                shown: false,
                handler: null,
                show: function() { this.shown = true; },
                hide: function() { this.shown = false; },
                onClick: function(handler) { this.handler = handler; },
                offClick: function(handler) { if (this.handler === handler) this.handler = null; }
            })"""
        )
        val webApp = js("({})")
        webApp.BackButton = button
        val telegram = js("({})")
        telegram.WebApp = webApp
        window.asDynamic().Telegram = telegram
        var backCount = 0
        val onBack: () -> Unit = { backCount++ }
        try {
            showTelegramBackButton(onBack)
            assertEquals(true, button.shown as Boolean)
            button.handler()
            assertEquals(1, backCount)

            hideTelegramBackButton()
            assertEquals(false, button.shown as Boolean)
            assertEquals(null, button.handler)
        } finally {
            hideTelegramBackButton()
            window.asDynamic().Telegram = originalTelegram
        }
    }

    @Test
    fun signsInWithTelegramDataAndRequestsHotelsFromConfiguredApi(): Promise<Unit> = MainScope().promise {
        val original = window.asDynamic().fetch
        val urls = mutableListOf<String>()
        var authBody = ""
        val authHeaders = mutableListOf<String>()
        val fakeFetch: (String, dynamic) -> Promise<dynamic> = { url, options ->
            urls.add(url)
            val response = js("({})")
            response.status = 200
            val body = when {
                url == "https://vintage-headers-queue-discipline.trycloudflare.com/auth/telegram" -> {
                    authBody = options.body as String
                    """{"accessToken":"access","refreshToken":"refresh","expiresInSeconds":900,"user":{"id":1,"displayName":"Ravi","role":"CUSTOMER"}}"""
                }
                url.endsWith("/hotels/7/menu") ->
                    """{"categories":[],"items":[{"id":7,"name":"Chicken Biryani","price":"180.00","available":true,"quantityAvailable":null,"trackInventory":false,"imageUrl":"https://ik.imagekit.io/example/biryani.jpg"}]}"""
                url.contains("/hotels?openOnly=true&page=1&pageSize=20") ->
                    """{"items":[],"page":1,"pageSize":20,"total":0}""".also {
                        authHeaders.add(options.headers.Authorization as String)
                    }
                else -> error("Unexpected request: $url")
            }
            val text: () -> Promise<String> = { Promise.resolve(body) }
            response.text = text
            Promise.resolve<dynamic>(response)
        }
        window.asDynamic().fetch = fakeFetch
        try {
            val client = CustomerApi.connect("signed-init-data")
            assertEquals(1L, client.customerId)
            assertEquals(0, client.hotels(1).total)
            val item = client.menu(7).items.single()
            assertEquals("https://ik.imagekit.io/example/biryani.jpg", item.imageUrl)
            assertEquals(true, item.available)
            assertEquals("""{"initData":"signed-init-data"}""", authBody)
            assertEquals(listOf("Bearer " + "access"), authHeaders)
            assertEquals(
                listOf(
                    "https://vintage-headers-queue-discipline.trycloudflare.com/auth/telegram",
                    "https://vintage-headers-queue-discipline.trycloudflare.com/hotels?openOnly=true&page=1&pageSize=20",
                    "https://vintage-headers-queue-discipline.trycloudflare.com/hotels/7/menu",
                ),
                urls,
            )
        } finally {
            window.asDynamic().fetch = original
        }
    }

    @Test
    fun refreshesAndRetriesOrderWithSameIdempotencyKey(): Promise<Unit> = MainScope().promise {
        val original = window.asDynamic().fetch
        val keys = mutableListOf<String>()
        val tokens = mutableListOf<String>()
        var refreshCount = 0
        val fakeFetch: (String, dynamic) -> Promise<dynamic> = { url, options ->
            val response = js("({})")
            val body: String
            if (url.endsWith("/auth/refresh")) {
                refreshCount++
                response.status = 200
                body = """{"accessToken":"new","refreshToken":"rotated","expiresInSeconds":900,"user":{"id":1,"displayName":"Ravi","role":"CUSTOMER"}}"""
            } else {
                keys.add(options.headers["Idempotency-Key"] as String)
                tokens.add(options.headers.Authorization as String)
                response.status = if (keys.size == 1) 401 else 201
                body = if (keys.size == 1) """{"message":"expired"}""" else
                    """{"id":42,"hotelName":"Hotel","status":"PLACED","total":"25.00"}"""
            }
            val text: () -> Promise<String> = { Promise.resolve(body) }
            response.text = text
            Promise.resolve<dynamic>(response)
        }
        window.asDynamic().fetch = fakeFetch
        try {
            val api = CustomerApi(Config.apiBaseUrl, Session("old", "refresh", 900, User(1, "Ravi", "CUSTOMER")))
            val result = api.place(PlaceOrder(2, listOf(OrderLine(3, 1))), "retry-key-123456")
            assertEquals(42L, result.id)
            assertEquals(listOf("retry-key-123456", "retry-key-123456"), keys)
            assertEquals(listOf("old", "new").map { "Bearer " + it }, tokens)
            assertEquals(1, refreshCount)
        } finally {
            window.asDynamic().fetch = original
        }
    }
}
