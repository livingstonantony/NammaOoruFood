package dev.livin.nammaoorufood.order

import dev.livin.nammaoorufood.auth.UserPrincipal
import dev.livin.nammaoorufood.plugins.ValidationException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
class OrderController(private val service: OrderService) {
    @PostMapping("/orders")
    fun place(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody request: PlaceOrderRequest,
        @RequestHeader(name = "Idempotency-Key", required = false) idempotencyKey: String?,
    ): ResponseEntity<OrderDto> {
        val (order, created) = service.place(principal, request, idempotencyKey)
        return ResponseEntity.status(if (created) HttpStatus.CREATED else HttpStatus.OK).body(order)
    }

    @GetMapping("/orders")
    fun list(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false, defaultValue = "1") page: String,
        @RequestParam(required = false, defaultValue = "20") pageSize: String,
    ): OrderPage = service.list(principal, status?.let(::parseStatus), page.toIntOrNull() ?: 1, pageSize.toIntOrNull() ?: 20)

    @GetMapping("/orders/active")
    fun active(@AuthenticationPrincipal principal: UserPrincipal): List<OrderDto> = service.active(principal)

    @GetMapping("/orders/{orderId}")
    fun get(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable orderId: String,
    ): OrderDto = service.get(principal, orderId.toLong("orderId"))

    @PostMapping("/orders/{orderId}/accept")
    fun accept(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable orderId: String,
    ): OrderDto = service.accept(principal, orderId.toLong("orderId"))

    @PostMapping("/orders/{orderId}/cancel")
    fun cancel(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable orderId: String,
    ): OrderDto = service.cancel(principal, orderId.toLong("orderId"))

    @PostMapping("/orders/{orderId}/reject")
    fun reject(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable orderId: String,
    ): OrderDto = service.reject(principal, orderId.toLong("orderId"))

    @PatchMapping("/orders/{orderId}/status")
    fun updateStatus(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable orderId: String,
        @RequestBody request: StatusUpdateRequest,
    ): OrderDto = service.updateStatus(principal, orderId.toLong("orderId"), request.status)

    @GetMapping("/owner/orders")
    fun ownerOrders(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false) hotelId: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false, defaultValue = "1") page: String,
        @RequestParam(required = false, defaultValue = "50") pageSize: String,
    ): OrderPage {
        val statuses = status?.split(",")?.filter { it.isNotBlank() }?.map(::parseStatus)?.toSet().orEmpty()
        return service.ownerOrders(
            principal,
            hotelId?.toLong("hotelId"),
            statuses,
            page.toIntOrNull() ?: 1,
            pageSize.toIntOrNull() ?: 50,
        )
    }

    @GetMapping("/owner/dashboard")
    fun dashboard(@AuthenticationPrincipal principal: UserPrincipal): OwnerDashboard =
        service.dashboard(principal)

    @GetMapping("/owner/sales-report")
    fun salesReport(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false) period: String?,
        @RequestParam(required = false) from: String?,
        @RequestParam(required = false) to: String?,
    ): OwnerSalesReport = service.salesReport(principal, period, from, to)
}

private fun parseStatus(value: String): OrderStatus =
    OrderStatus.entries.firstOrNull { it.name == value.trim() }
        ?: throw ValidationException("Invalid status")

private fun String.toLong(name: String): Long =
    toLongOrNull() ?: throw ValidationException("Invalid $name")
