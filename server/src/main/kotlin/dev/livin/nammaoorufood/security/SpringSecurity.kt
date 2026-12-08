package dev.livin.nammaoorufood.security

import com.auth0.jwt.exceptions.JWTVerificationException
import dev.livin.nammaoorufood.auth.AuthService
import dev.livin.nammaoorufood.auth.TokenService
import dev.livin.nammaoorufood.auth.UserPrincipal
import dev.livin.nammaoorufood.config.AppConfig
import dev.livin.nammaoorufood.plugins.ErrorResponse
import dev.livin.nammaoorufood.user.Role
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.stereotype.Component
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import org.springframework.web.filter.OncePerRequestFilter
import java.util.concurrent.ConcurrentHashMap

@Component
class JwtSessionFilter(
    private val tokens: TokenService,
    private val auth: AuthService,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val header = request.getHeader(HttpHeaders.AUTHORIZATION)
        if (header != null && header.startsWith("Bearer ", ignoreCase = true)) {
            val token = header.substringAfter(' ').trim()
            val principal = validate(token)
            if (principal != null) {
                SecurityContextHolder.getContext().authentication =
                    UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        listOf(SimpleGrantedAuthority("ROLE_${principal.role.name}")),
                    )
            }
        }
        filterChain.doFilter(request, response)
    }

    private fun validate(token: String): UserPrincipal? {
        if (token.isEmpty()) return null
        val jwt = try {
            tokens.verifier.verify(token)
        } catch (_: JWTVerificationException) {
            return null
        }
        val userId = jwt.subject?.toLongOrNull() ?: return null
        val sessionId = jwt.getClaim(TokenService.CLAIM_SESSION).asLong() ?: return null
        val role = jwt.getClaim(TokenService.CLAIM_ROLE).asString()
            ?.let { runCatching { Role.valueOf(it) }.getOrNull() }
            ?: return null
        if (!auth.isSessionActive(sessionId)) return null
        return UserPrincipal(userId, role, sessionId)
    }
}

@Component
class LoginRateLimitFilter(config: AppConfig) : OncePerRequestFilter() {
    private val limit = config.auth.loginRateLimitPerMinute
    private val windows = ConcurrentHashMap<String, Window>()

    override fun shouldNotFilter(request: HttpServletRequest): Boolean =
        request.method != "POST" || request.requestURI !in RATE_LIMITED_PATHS

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val now = System.currentTimeMillis()
        val key = request.remoteAddr ?: "unknown"
        val window = windows.compute(key) { _, old ->
            if (old == null || now - old.startedAt >= WINDOW_MILLIS) Window(now, 1)
            else synchronized(old) {
                if (now - old.startedAt >= WINDOW_MILLIS) Window(now, 1)
                else old.apply { count++ }
            }
        }!!
        if (window.count > limit) {
            response.status = 429
            response.contentType = MediaType.APPLICATION_JSON_VALUE
            response.characterEncoding = Charsets.UTF_8.name()
            response.writer.write("""{"code":"RATE_LIMITED","message":"Too many requests"}""")
            return
        }
        if (now % CLEANUP_INTERVAL_MILLIS < 1000) {
            windows.entries.removeIf { now - it.value.startedAt >= WINDOW_MILLIS }
        }
        filterChain.doFilter(request, response)
    }

    private data class Window(val startedAt: Long, var count: Int)

    private companion object {
        val RATE_LIMITED_PATHS = setOf(
            "/auth/register",
            "/auth/register-owner",
            "/auth/login",
            "/auth/telegram",
            "/auth/refresh",
        )
        const val WINDOW_MILLIS = 60_000L
        const val CLEANUP_INTERVAL_MILLIS = 60_000L
    }
}

@Configuration
@EnableWebSecurity
class SpringSecurityConfiguration(
    private val jwtFilter: JwtSessionFilter,
    private val rateLimitFilter: LoginRateLimitFilter,
    private val mapper: ObjectMapper,
    private val config: AppConfig,
) {
    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        val entryPoint = AuthenticationEntryPoint { _, response, _ ->
            writeSecurityError(response, mapper, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", "Authentication required")
        }
        val deniedHandler = AccessDeniedHandler { _, response, _ ->
            writeSecurityError(response, mapper, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN", "Access denied")
        }

        http
            .csrf { it.disable() }
            .cors { }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .exceptionHandling {
                it.authenticationEntryPoint(entryPoint)
                it.accessDeniedHandler(deniedHandler)
            }
            .authorizeHttpRequests {
                it.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                it.requestMatchers(
                    "/health",
                    "/auth/**",
                    "/swagger",
                    "/swagger/**",
                    "/webjars/**",
                    "/ws/events",
                ).permitAll()
                it.anyRequest().authenticated()
            }
            .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter::class.java)
            .addFilterAfter(jwtFilter, LoginRateLimitFilter::class.java)
        return http.build()
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val cors = CorsConfiguration()
        cors.allowedOrigins = if (config.isProduction) config.corsAllowedOrigins else listOf("*")
        cors.allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE")
        cors.allowedHeaders = listOf("Authorization", "Content-Type", "Idempotency-Key")
        val source = UrlBasedCorsConfigurationSource()
        source.registerCorsConfiguration("/**", cors)
        return source
    }
}

private fun writeSecurityError(
    response: HttpServletResponse,
    mapper: ObjectMapper,
    status: Int,
    code: String,
    message: String,
) {
    response.status = status
    response.contentType = MediaType.APPLICATION_JSON_VALUE
    response.characterEncoding = Charsets.UTF_8.name()
    mapper.writeValue(response.outputStream, ErrorResponse(code, message))
}
