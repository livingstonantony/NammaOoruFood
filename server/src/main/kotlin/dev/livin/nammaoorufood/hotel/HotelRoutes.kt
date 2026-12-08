package dev.livin.nammaoorufood.hotel

import dev.livin.nammaoorufood.auth.UserPrincipal
import dev.livin.nammaoorufood.plugins.ValidationException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
class HotelController(private val service: HotelService) {
    @GetMapping("/hotels")
    fun listHotels(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false, defaultValue = "false") openOnly: String,
        @RequestParam(required = false, defaultValue = "1") page: String,
        @RequestParam(required = false, defaultValue = "20") pageSize: String,
    ): HotelPage = service.listHotels(principal, q, openOnly.toBoolean(), page.toIntOrNull() ?: 1, pageSize.toIntOrNull() ?: 20)

    @GetMapping("/hotels/{hotelId}")
    fun getHotel(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
    ): HotelDto = service.getHotel(principal, hotelId.toLong("hotelId"))

    @GetMapping("/hotels/{hotelId}/menu")
    fun menu(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
    ): MenuResponse = service.menu(principal, hotelId.toLong("hotelId"))

    @PostMapping("/hotels/{hotelId}/menu/categories")
    fun createCategory(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
        @RequestBody request: CategoryRequest,
    ): ResponseEntity<CategoryDto> =
        ResponseEntity.status(HttpStatus.CREATED).body(service.createCategory(principal, hotelId.toLong("hotelId"), request))

    @PostMapping("/hotels/{hotelId}/menu/items")
    fun createFoodItem(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
        @RequestBody request: FoodItemRequest,
    ): ResponseEntity<FoodItemDto> =
        ResponseEntity.status(HttpStatus.CREATED).body(service.createFoodItem(principal, hotelId.toLong("hotelId"), request))

    @PutMapping("/hotels/{hotelId}/menu/items/{itemId}")
    fun updateFoodItem(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
        @PathVariable itemId: String,
        @RequestBody request: FoodItemRequest,
    ): FoodItemDto =
        service.updateFoodItem(principal, hotelId.toLong("hotelId"), itemId.toLong("itemId"), request)

    @PatchMapping(
        "/hotels/{hotelId}/menu/items/{itemId}/availability",
        "/hotels/{hotelId}/menu/items/{itemId}/stock",
    )
    fun updateAvailability(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
        @PathVariable itemId: String,
        @RequestBody request: AvailabilityRequest,
    ): FoodItemDto =
        service.setItemAvailability(principal, hotelId.toLong("hotelId"), itemId.toLong("itemId"), request)

    @DeleteMapping("/hotels/{hotelId}/menu/items/{itemId}")
    fun deleteFoodItem(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
        @PathVariable itemId: String,
    ): ResponseEntity<Unit> {
        service.deleteFoodItem(principal, hotelId.toLong("hotelId"), itemId.toLong("itemId"))
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/owner/hotels")
    fun ownedHotels(@AuthenticationPrincipal principal: UserPrincipal): List<HotelDto> =
        service.ownedHotels(principal)

    @PostMapping("/owner/hotels")
    fun createHotel(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody request: HotelRequest,
    ): ResponseEntity<HotelDto> =
        ResponseEntity.status(HttpStatus.CREATED).body(service.createHotel(principal, request))

    @PutMapping("/owner/hotels/{hotelId}")
    fun updateHotel(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
        @RequestBody request: HotelRequest,
    ): HotelDto = service.updateHotel(principal, hotelId.toLong("hotelId"), request)

    @PutMapping("/owner/hotels/{hotelId}/hours")
    fun setHours(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
        @RequestBody request: OperatingHoursRequest,
    ): HotelDto = service.setOperatingHours(principal, hotelId.toLong("hotelId"), request)

    @PatchMapping("/owner/hotels/{hotelId}/accepting-orders")
    fun setAcceptingOrders(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
        @RequestBody request: AcceptingOrdersRequest,
    ): HotelDto = service.setAcceptingOrders(principal, hotelId.toLong("hotelId"), request.acceptingOrders)

    @GetMapping("/admin/hotels")
    fun adminHotels(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestParam(required = false) q: String?,
    ): List<HotelDto> = service.adminListHotels(principal, q)

    @PatchMapping("/admin/hotels/{hotelId}/approval")
    fun setApproval(
        @AuthenticationPrincipal principal: UserPrincipal,
        @PathVariable hotelId: String,
        @RequestBody request: ApprovalRequest,
    ): HotelDto = service.setApproval(principal, hotelId.toLong("hotelId"), request.status)

    @PostMapping("/admin/owners")
    fun createOwner(
        @AuthenticationPrincipal principal: UserPrincipal,
        @RequestBody request: CreateOwnerRequest,
    ): ResponseEntity<dev.livin.nammaoorufood.user.UserDto> =
        ResponseEntity.status(HttpStatus.CREATED).body(service.createOwner(principal, request))
}

private fun String.toLong(name: String): Long =
    toLongOrNull() ?: throw ValidationException("Invalid $name")
