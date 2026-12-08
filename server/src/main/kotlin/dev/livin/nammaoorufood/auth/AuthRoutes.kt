package dev.livin.nammaoorufood.auth

import dev.livin.nammaoorufood.plugins.NotFoundException
import dev.livin.nammaoorufood.plugins.UnauthorizedException
import dev.livin.nammaoorufood.config.AppConfig
import dev.livin.nammaoorufood.telegram.TelegramInitDataVerifier
import dev.livin.nammaoorufood.user.UserDto
import dev.livin.nammaoorufood.user.toDto
import dev.livin.nammaoorufood.user.Role
import kotlinx.serialization.Serializable
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@Serializable
data class TelegramLoginRequest(val initData: String)

data class UserPrincipal(val userId: Long, val role: Role, val sessionId: Long)

@RestController
@RequestMapping("/auth")
class AuthController(
    private val auth: AuthService,
    config: AppConfig,
) {
    private val telegramVerifier = config.telegramBotToken?.let(::TelegramInitDataVerifier)
    @PostMapping("/register")
    fun register(@RequestBody request: RegisterRequest): ResponseEntity<AuthResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(auth.registerCustomer(request))

    @PostMapping("/register-owner")
    fun registerOwner(@RequestBody request: RegisterRequest): ResponseEntity<AuthResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(auth.registerOwner(request))

    @PostMapping("/login")
    fun login(@RequestBody request: LoginRequest): AuthResponse = auth.login(request)

    @PostMapping("/telegram")
    fun loginTelegram(@RequestBody request: TelegramLoginRequest): AuthResponse {
        val verifier = telegramVerifier ?: throw NotFoundException("Endpoint not found")
        return auth.loginTelegram(verifier.verify(request.initData))
    }

    @PostMapping("/refresh")
    fun refresh(@RequestBody request: RefreshRequest): AuthResponse = auth.refresh(request.refreshToken)

    @PostMapping("/logout")
    fun logout(@RequestBody request: RefreshRequest): ResponseEntity<Unit> {
        auth.logout(request.refreshToken)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/me")
    fun me(@AuthenticationPrincipal principal: UserPrincipal?): UserDto {
        val userId = principal?.userId ?: throw UnauthorizedException()
        return auth.currentUser(userId)?.toDto() ?: throw UnauthorizedException()
    }
}
