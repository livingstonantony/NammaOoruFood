package dev.livin.nammaoorufood

import dev.livin.nammaoorufood.auth.AuthResponse
import dev.livin.nammaoorufood.auth.LoginRequest
import dev.livin.nammaoorufood.config.AppConfig
import dev.livin.nammaoorufood.imagekit.ImageKitConfig
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ImageKitTest {
    private fun config() = testImageKit()

    @Test
    fun signsAccordingToOfficialSdkTestVector() {
        assertEquals("e71bcd6031016b060d349d212e23e85c791decdd", config().sign("your_token", 1582269249))
    }

    @Test
    fun credentialsAreUniqueAndExpireAfterThirtyMinutes() {
        val clock = Clock.fixed(Instant.ofEpochSecond(1_000), ZoneOffset.UTC)
        val first = config().credentials(clock)
        val second = config().credentials(clock)
        assertEquals(2_800L, first.expire)
        assertEquals("public_test", first.publicKey)
        assertNotEquals(first.token, second.token)
        assertEquals(config().sign(first.token, first.expire), first.signature)
    }

    @Test
    fun configurationRejectsMissingOrUnsafeValues() {
        assertFailsWith<IllegalStateException> { ImageKitConfig.fromProperties(emptyMap<String, String>()::get) }
        assertFailsWith<IllegalArgumentException> {
            ImageKitConfig.fromProperties(
                mapOf(
                    "IMAGEKIT_PUBLIC_KEY" to "public_test",
                    "IMAGEKIT_PRIVATE_KEY" to TEST_IMAGEKIT_PRIVATE_KEY,
                    "IMAGEKIT_URL_ENDPOINT" to "http://example.com",
                )::get,
            )
        }
    }

    @Test
    fun endpointRequiresOwnerAndDoesNotReturnPrivateKey() = testApplication {
        val cfg = AppConfig.fromEnv(
            System.getenv() + mapOf(
                "APP_ENV" to "test",
                "DB_URL" to testDatabaseUrl(),
                "LOGIN_RATE_LIMIT_PER_MINUTE" to "1000",
            ),
        )
        application { module(cfg, testImageKit()) }
        val http = createClient { install(ContentNegotiation) { json() } }
        val ownerToken = http.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("owner", "owner12345"))
        }.body<AuthResponse>().accessToken
        val customerToken = http.post("/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("customer", "customer12345"))
        }.body<AuthResponse>().accessToken
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/imagekit/upload-auth").status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/imagekit/upload-auth") { bearerAuth(customerToken) }.status)
        val response = client.get("/api/imagekit/upload-auth") { bearerAuth(ownerToken) }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.headers[HttpHeaders.CacheControl].orEmpty().contains("no-store"))
        val body = response.bodyAsText()
        assertTrue(body.contains("\"publicKey\":\"public_test\""))
        assertFalse(body.contains("private_key_test"))
        assertFalse(body.contains("privateKey"))
    }
}
