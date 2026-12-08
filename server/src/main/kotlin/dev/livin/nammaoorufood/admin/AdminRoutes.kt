package dev.livin.nammaoorufood.admin

import dev.livin.nammaoorufood.auth.UserPrincipal
import dev.livin.nammaoorufood.order.OrderPage
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

@RestController
@RequestMapping("/admin")
class AdminController(private val service: AdminService) {
    @GetMapping("/customers")
    fun customers(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) active: String?,
        @RequestParam(required = false, defaultValue = "1") page: String,
        @RequestParam(required = false, defaultValue = "20") pageSize: String,
    ): CustomerPage =
        service.customers(
            principal,
            q,
            active?.toBooleanStrictOrNull(),
            page.toIntOrNull() ?: 1,
            pageSize.toIntOrNull() ?: 20,
        )

    @PatchMapping("/customers/{id}/active")
    fun setCustomerActive(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable id: String,
        @RequestBody request: ActiveRequest,
    ): CustomerDto = service.setCustomerActive(principal, id.toLongOrNull() ?: invalidId(), request.active)

    @PostMapping("/users/reset-password")
    fun resetPassword(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody request: ResetPasswordRequest,
    ): ResponseEntity<Unit> {
        service.resetUserPassword(principal, request.username, request.newPassword)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/orders")
    fun orders(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) hotelId: String?,
        @RequestParam(required = false) customerId: String?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
        @RequestParam(required = false, defaultValue = "1") page: String,
        @RequestParam(required = false, defaultValue = "20") pageSize: String,
    ): OrderPage = service.orders(
        principal,
        service.resolveFilter(status, hotelId, customerId, from, to),
        page.toIntOrNull() ?: 1,
        pageSize.toIntOrNull() ?: 20,
    )

    @GetMapping("/reports/overview")
    fun overview(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
    ): PlatformOverview = service.overview(principal, service.parseDate(from), service.parseDate(to))

    @GetMapping("/reports/hotels")
    fun hotelSales(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
    ): HotelSalesReport = service.hotelSales(principal, service.parseDate(from), service.parseDate(to))
}

private fun invalidId(): Nothing =
    throw dev.livin.nammaoorufood.plugins.ValidationException("Invalid id")
