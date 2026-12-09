package dev.livin.nammaoorufood

import dev.livin.nammaoorufood.config.AppConfig
import dev.livin.nammaoorufood.imagekit.ImageKitConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.statement.bodyAsText
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.headers
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.call
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receiveText
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.patch
import io.ktor.server.routing.delete
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.web.context.WebServerApplicationContext
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.ApplicationContextInitializer
import org.springframework.core.env.MapPropertySource

internal fun Application.module(
    config: AppConfig,
    imageKitConfig: ImageKitConfig,
    onSpringContextStarted: (ConfigurableApplicationContext) -> Unit = {},
) {
    val context = SpringApplicationBuilder(NammaOoruFoodApplication::class.java)
        .properties(
            mapOf(
                "server.port" to "0",
                "spring.main.web-application-type" to "servlet",
                "spring.main.banner-mode" to "off",
                "logging.level.root" to "WARN",
            ),
        )
        .initializers(ApplicationContextInitializer<ConfigurableApplicationContext> { applicationContext ->
            applicationContext.environment.propertySources.addFirst(
                MapPropertySource(
                    "serverTestOverrides",
                    testProperties(config, imageKitConfig),
                ),
            )
        })
        .run()
    onSpringContextStarted(context)
    val port = (context as WebServerApplicationContext).webServer.port
    val proxy = HttpClient(CIO)

    environment.monitor.subscribe(ApplicationStopped) {
        proxy.close()
        context.close()
    }

    routing {
        route("/{...}") {
            get { forwardToSpring(call, proxy, port) }
            post { forwardToSpring(call, proxy, port) }
            put { forwardToSpring(call, proxy, port) }
            patch { forwardToSpring(call, proxy, port) }
            delete { forwardToSpring(call, proxy, port) }
        }
    }
}

private suspend fun forwardToSpring(call: ApplicationCall, proxy: HttpClient, port: Int) {
    val body = if (call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()?.let { it > 0 } == true) {
        call.receiveText()
    } else {
        ""
    }
    val upstream = proxy.request("http://127.0.0.1:$port${call.request.uri}") {
        method = call.request.httpMethod
        headers {
            call.request.headers.forEach { name, values ->
                if (name !in FORWARDED_REQUEST_HEADERS) {
                    values.forEach { append(name, it) }
                }
            }
        }
        if (body.isNotEmpty()) setBody(body)
    }
    upstream.headers[HttpHeaders.CacheControl]?.let {
        call.response.header(HttpHeaders.CacheControl, it)
    }
    val responseBody = upstream.bodyAsText()
    val status = HttpStatusCode.fromValue(upstream.status.value)
    if (responseBody.isEmpty()) {
        call.respond(status)
    } else {
        val contentType = upstream.headers[HttpHeaders.ContentType]?.let(ContentType::parse)
        call.respondText(responseBody, contentType, status)
    }
}

private fun testProperties(config: AppConfig, imageKit: ImageKitConfig): Map<String, Any> =
    buildMap {
        put("server.port", "0")
        put("APP_ENV", config.environment)
        put("DB_URL", config.database.url)
        put("DB_USER", config.database.user)
        put("DB_PASSWORD", config.database.password)
        put("DB_POOL_SIZE", config.database.maxPoolSize.toString())
        put("JWT_SECRET", config.auth.jwtSecret)
        put("ACCESS_TOKEN_MINUTES", config.auth.accessTokenMinutes.toString())
        put("REFRESH_TOKEN_DAYS", config.auth.refreshTokenDays.toString())
        put("LOGIN_RATE_LIMIT_PER_MINUTE", config.auth.loginRateLimitPerMinute.toString())
        put("SEED_DEV_ACCOUNTS", config.auth.seedDevAccounts.toString())
        put("BOOTSTRAP_ADMIN_USERNAME", config.auth.bootstrapAdminUsername.orEmpty())
        put("BOOTSTRAP_ADMIN_PASSWORD", config.auth.bootstrapAdminPassword.orEmpty())
        put("CORS_ALLOWED_ORIGINS", config.corsAllowedOrigins.joinToString(","))
        put("TELEGRAM_BOT_TOKEN", config.telegramBotToken.orEmpty())
        put("TELEGRAM_BOT_POLLING_ENABLED", config.telegramBotPollingEnabled.toString())
        put("TELEGRAM_MINI_APP_URL", config.telegramMiniAppUrl.orEmpty())
        put("FIREBASE_PROJECT_ID", config.firebaseProjectId.orEmpty())
        put("FIREBASE_SERVICE_ACCOUNT_PATH", config.firebaseServiceAccountPath.orEmpty())
        put("IMAGEKIT_PUBLIC_KEY", imageKit.publicKey)
        put("IMAGEKIT_PRIVATE_KEY", TEST_IMAGEKIT_PRIVATE_KEY)
        put("IMAGEKIT_URL_ENDPOINT", imageKit.urlEndpoint)
    }

private val FORWARDED_REQUEST_HEADERS = setOf(
    HttpHeaders.Host,
    HttpHeaders.ContentLength,
    HttpHeaders.Connection,
)

