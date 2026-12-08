package dev.livin.nammaoorufood.push

import dev.livin.nammaoorufood.auth.UserPrincipal
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/customer/push-tokens")
class CustomerPushController(private val service: CustomerPushTokenService) {
    @PostMapping
    fun register(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody request: CustomerPushTokenRequest,
    ): ResponseEntity<Unit> {
        service.register(principal, request.token)
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping
    fun remove(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody request: CustomerPushTokenRequest,
    ): ResponseEntity<Unit> {
        service.remove(principal, request.token)
        return ResponseEntity.noContent().build()
    }
}
