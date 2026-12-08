package dev.livin.nammaoorufood

import dev.livin.nammaoorufood.config.AppConfig
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import dev.livin.nammaoorufood.telegram.telegramMessage
import dev.livin.nammaoorufood.telegram.telegramCommandsRequest

class TelegramConfigTest {
    @Test
    fun miniAppUrlMustBeHttpsAndMockIsRestrictedToLocalOrTest() {
        val env = mapOf("APP_ENV" to "local")
        val origin = "https://miniapp.example.com"
        assertEquals(origin, AppConfig.fromEnv(env + ("TELEGRAM_MINI_APP_URL" to origin)).telegramMiniAppUrl)
        assertEquals("$origin/?mock=true", AppConfig.fromEnv(env + ("TELEGRAM_MINI_APP_URL" to "$origin/?mock=true")).telegramMiniAppUrl)
        for (invalid in listOf("http://example.com", "https://user@example.com", "$origin/path", "$origin/?other=1", "$origin/#fragment")) {
            assertFailsWith<IllegalArgumentException> { AppConfig.fromEnv(env + ("TELEGRAM_MINI_APP_URL" to invalid)) }
        }
        val production = mapOf("APP_ENV" to "production", "JWT_SECRET" to "a".repeat(32),
            "DB_URL" to "jdbc:mysql://localhost/db", "DB_USER" to "user", "DB_PASSWORD" to "password")
        assertFailsWith<IllegalArgumentException> {
            AppConfig.fromEnv(production + ("TELEGRAM_MINI_APP_URL" to "$origin/?mock=true"))
        }
    }

    @Test
    fun telegramButtonUsesWebAppMarkup() {
        val json = Json { explicitNulls = false }
        val encoded = json.encodeToString(telegramMessage(12, "Welcome", "https://miniapp.example.com"))
        val markup = json.parseToJsonElement(encoded).jsonObject["reply_markup"]!!.jsonObject
        val button = markup["inline_keyboard"]!!.jsonArray[0].jsonArray[0].jsonObject
        assertEquals("Open Mini App", button["text"]!!.jsonPrimitive.content)
        assertEquals("https://miniapp.example.com", button["web_app"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        assertEquals(false, json.parseToJsonElement(json.encodeToString(telegramMessage(12, "Update", null))).jsonObject.containsKey("reply_markup"))
        val htmlMessage = json.parseToJsonElement(
            json.encodeToString(telegramMessage(12, "<b>Order placed</b>", null, "HTML")),
        ).jsonObject
        assertEquals("HTML", htmlMessage["parse_mode"]!!.jsonPrimitive.content)
    }

    @Test
    fun telegramCommandMenuPublishesSupportedCommandsAndUsage() {
        val encoded = Json.encodeToString(telegramCommandsRequest())
        val commands = Json.parseToJsonElement(encoded).jsonObject["commands"]!!.jsonArray

        assertEquals(
            listOf("start", "help", "orders", "cancel"),
            commands.map { it.jsonObject["command"]!!.jsonPrimitive.content },
        )
        assertEquals(
            "Cancel a placed order by order number",
            commands.last().jsonObject["description"]!!.jsonPrimitive.content,
        )
    }

    @Test
    fun tokenFileIsOptionalAndEnvironmentTakesPrecedence() {
        val file = Files.createTempFile("telegram-config-", ".env")
        try {
            Files.writeString(
                file,
                "TELEGRAM_BOT_TOKEN='123:file-token'\n" +
                    "FIREBASE_PROJECT_ID=firebase-project\n" +
                    "FIREBASE_SERVICE_ACCOUNT_PATH=secrets/firebase-service-account.json\n",
            )
            val env = mapOf("APP_ENV" to "test")
            assertEquals("123:file-token", AppConfig.fromSystemEnvironment(env, file).telegramBotToken)
            val overridden = AppConfig.fromSystemEnvironment(
                env + mapOf(
                    "TELEGRAM_BOT_TOKEN" to "456:env-token",
                    "FIREBASE_PROJECT_ID" to "overridden-project",
                ),
                file,
            )
            assertEquals("456:env-token", overridden.telegramBotToken)
            assertEquals("overridden-project", overridden.firebaseProjectId)
            assertEquals("secrets/firebase-service-account.json", overridden.firebaseServiceAccountPath)
            Files.writeString(file, "TELEGRAM_BOT_TOKEN=123:first\nTELEGRAM_BOT_TOKEN=123:second\n")
            assertFailsWith<IllegalArgumentException> { AppConfig.fromSystemEnvironment(env, file) }
            Files.writeString(file, "TELEGRAM_BOT_TOKEN=invalid\n")
            assertFailsWith<IllegalArgumentException> { AppConfig.fromSystemEnvironment(env, file) }
            Files.writeString(file, "FIREBASE_PROJECT_ID=one\nFIREBASE_PROJECT_ID=two\n")
            assertFailsWith<IllegalArgumentException> { AppConfig.fromSystemEnvironment(env, file) }
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun springEnvironmentAlsoLoadsSupportedValuesFromEnvFile() {
        val file = Files.createTempFile("spring-config-", ".env")
        try {
            Files.writeString(file, "TELEGRAM_BOT_TOKEN=123:file-token\n")
            val properties = mapOf("APP_ENV" to "test")
            val config = AppConfig.fromSpringEnvironment(properties::get, file)
            assertEquals("123:file-token", config.telegramBotToken)

            val overridden = AppConfig.fromSpringEnvironment(
                (properties + ("TELEGRAM_BOT_TOKEN" to "456:env-token"))::get,
                file,
            )
            assertEquals("456:env-token", overridden.telegramBotToken)
        } finally {
            Files.deleteIfExists(file)
        }
    }

    @Test
    fun firebaseProjectAndCredentialPathMustBeConfiguredTogether() {
        assertFailsWith<IllegalArgumentException> {
            AppConfig.fromEnv(mapOf("APP_ENV" to "local", "FIREBASE_PROJECT_ID" to "firebase-project"))
        }
    }
}
