package dev.livin.nammaoorufood.miniapp.pages

import androidx.compose.runtime.*
import com.varabyte.kobweb.core.Page
import dev.livin.nammaoorufood.miniapp.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.disabled
import org.jetbrains.compose.web.dom.*

@Composable
private fun FoodItemThumbnail(imageUrl: String?, name: String) {
    var imageLoaded by remember(imageUrl) { mutableStateOf(false) }
    var imageError by remember(imageUrl) { mutableStateOf(false) }
    val validUrl = imageUrl?.trim()?.takeIf { it.isNotEmpty() }

    Div(attrs = { classes("food-thumbnail-container") }) {
        if (validUrl == null || imageError || !imageLoaded) {
            Div(attrs = { classes("food-thumbnail-placeholder") }) {
                Text("🍽️")
            }
        }
        if (validUrl != null && !imageError) {
            Img(
                src = validUrl,
                alt = "$name food image",
                attrs = {
                    classes("food-thumbnail", if (imageLoaded) "loaded" else "loading")
                    attr("loading", "lazy")
                    addEventListener("load") { imageLoaded = true }
                    addEventListener("error") { imageError = true }
                }
            )
        }
    }
}

@Page
@Composable
fun HomePage() {
    @Composable
    fun HighlightMatches(text: String, query: String) {
        val term = query.trim()
        if (term.isEmpty()) {
            Text(text)
            return
        }

        var start = 0
        while (start < text.length) {
            val match = text.indexOf(term, startIndex = start, ignoreCase = true)
            if (match < 0) {
                Text(text.substring(start))
                return
            }
            if (match > start) Text(text.substring(start, match))
            Span(attrs = { classes("search-highlight") }) {
                Text(text.substring(match, match + term.length))
            }
            start = match + term.length
        }
    }

    val scope = rememberCoroutineScope()
    val mockMode = remember { isLocalMockMode() }
    var api by remember { mutableStateOf<CustomerClient?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var hotels by remember { mutableStateOf<List<Hotel>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var searchEdited by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(1) }
    var total by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Hotel?>(null) }
    var menu by remember { mutableStateOf<List<FoodItem>>(emptyList()) }
    var quantities by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var note by remember { mutableStateOf("") }
    var pendingKey by remember { mutableStateOf<String?>(null) }

    var activeTab by remember { mutableStateOf("hotels") }
    var userOrders by remember { mutableStateOf<List<Order>>(emptyList()) }

    suspend fun loadHotels(client: CustomerClient, newPage: Int, query: String? = null) {
        val result = client.hotels(newPage, query)
        hotels = result.items
        page = result.page
        total = result.total
    }

    suspend fun loadOrders(client: CustomerClient) {
        userOrders = client.orders().items
    }

    suspend fun showError(block: suspend () -> Unit) {
        try {
            error = null
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = if (e is ApiException) e.message else "Could not reach the server. Please try again. $e"
        }
    }

    LaunchedEffect(Unit) {
        prepareTelegram()
        showError {
            val client = if (mockMode) MockCustomerClient() else CustomerApi.connect(telegramInitData())
            api = client
            if (!mockMode) readPendingOrder(client.customerId)?.let { pending ->
                selected = pending.hotel
                menu = pending.menu
                quantities = pending.request.items.associate { it.foodItemId to it.quantity }
                note = pending.request.note.orEmpty()
                pendingKey = pending.key
                notice = "An order is awaiting confirmation. Retry the same order to confirm its status."
            }
            loadHotels(client, 1)
            try { loadOrders(client) } catch (_: Exception) {}
        }
        loading = false
    }

    LaunchedEffect(searchQuery, searchEdited, loading, api) {
        val client = api ?: return@LaunchedEffect
        if (!searchEdited || loading) return@LaunchedEffect
        delay(500)
        busy = true
        try {
            showError { loadHotels(client, 1, searchQuery) }
        } finally {
            busy = false
        }
    }

    Main {
        Div(attrs = { classes("header") }) {
            Div {
                Div(attrs = { classes("brand") }) { Text("Namma Ooru Food") }
                H1 { Text(selected?.name ?: "Find your food") }
                P(attrs = { classes("muted") }) { Text("Local favourites, ready for pickup.") }
            }
        }
        if (mockMode) Div(attrs = { classes("notice"); attr("role", "status") }) {
            Text("Mock mode: sample data only. Orders are not sent and are cleared on reload.")
        }
        if (error != null) Div(attrs = { classes("error"); attr("role", "alert") }) { Text(error!!) }
        if (notice != null) Div(attrs = { classes("notice"); attr("role", "status") }) { Text(notice!!) }
        if (loading) {
            P(attrs = { classes("muted") }) { Text("Connecting to Telegram…") }
        } else if (api == null) {
            P(attrs = { classes("muted") }) { Text("Please reopen the Mini App from your bot and try again.") }
        } else {
            val client = api!!
            if (selected == null) {
                Div(attrs = { classes("tabs") }) {
                    Button(attrs = {
                        classes("button", if (activeTab == "hotels") "primary" else "secondary")
                        onClick { activeTab = "hotels" }
                    }) { Text("Hotels") }
                    Button(attrs = {
                        classes("button", if (activeTab == "orders") "primary" else "secondary")
                        onClick {
                            activeTab = "orders"
                            busy = true
                            scope.launch {
                                showError { loadOrders(client) }
                                busy = false
                            }
                        }
                    }) { Text("My Orders${if (userOrders.isNotEmpty()) " (${userOrders.size})" else ""}") }
                }

                if (activeTab == "hotels") {
                    Div(attrs = { classes("section-title") }) {
                        H2 { Text("Open hotels") }
                        Button(attrs = {
                            classes("button", "secondary")
                            if (busy) disabled()
                            onClick {
                                busy = true
                                scope.launch {
                                    showError { loadHotels(client, page, searchQuery) }
                                    busy = false
                                }
                            }
                        }) { Text("Refresh") }
                    }
                    TextInput(attrs = {
                        classes("hotel-search")
                        attr("placeholder", "Search hotels by name or address")
                        attr("aria-label", "Search hotels by name or address")
                        value(searchQuery)
                        onInput {
                            searchQuery = it.value
                            searchEdited = true
                            page = 1
                        }
                    })
                    if (hotels.isEmpty()) P(attrs = { classes("card", "muted") }) {
                        Text(if (searchQuery.isBlank()) "No hotels are open right now." else "No hotels match your search.")
                    }
                    hotels.forEach { hotel ->
                        Div(attrs = { classes("card", "stack") }) {
                            hotel.imageUrl?.takeIf { it.isNotBlank() }?.let { imageUrl ->
                                Img(src = imageUrl, alt = "${hotel.name} hotel image", attrs = {
                                    classes("hotel-image")
                                })
                            }
                            Div(attrs = { classes("row") }) {
                                H3 { HighlightMatches(hotel.name, searchQuery) }
                                Span(attrs = { classes("badge") }) { Text("Open") }
                            }
                            P(attrs = { classes("muted") }) { HighlightMatches(hotel.address, searchQuery) }
                            hotel.description?.takeIf { it.isNotBlank() }?.let { P(attrs = { classes("muted") }) { Text(it) } }
                            Button(attrs = {
                                classes("button", "secondary")
                                if (busy) disabled()
                                onClick {
                                    busy = true
                                    scope.launch {
                                        showError { menu = client.menu(hotel.id).items; selected = hotel; quantities = emptyMap(); note = "" }
                                        busy = false
                                    }
                                }
                            }) { Text("View menu") }
                        }
                    }

                    Div(attrs = { classes("row") }) {
                        Button(attrs = {
                            classes("button", "secondary")
                            if (page <= 1 || busy) disabled()
                            onClick { busy = true; scope.launch { showError { loadHotels(client, page - 1, searchQuery) }; busy = false } }
                        }) { Text("Previous") }
                        Span(attrs = { classes("muted") }) { Text("Page $page") }
                        Button(attrs = {
                            classes("button", "secondary")
                            if (page * 20 >= total || busy) disabled()
                            onClick { busy = true; scope.launch { showError { loadHotels(client, page + 1, searchQuery) }; busy = false } }
                        }) { Text("Next") }
                    }
                } else {
                    Div(attrs = { classes("section-title") }) {
                        H2 { Text("My Orders") }
                        Button(attrs = {
                            classes("button", "secondary")
                            if (busy) disabled()
                            onClick {
                                busy = true
                                scope.launch {
                                    showError { loadOrders(client) }
                                    busy = false
                                }
                            }
                        }) { Text("Refresh") }
                    }
                    if (userOrders.isEmpty()) {
                        P(attrs = { classes("card", "muted") }) { Text("You have no orders yet.") }
                    } else {
                        userOrders.forEach { order ->
                            Div(attrs = { classes("card", "stack") }) {
                                Div(attrs = { classes("row") }) {
                                    H3 { Text("Order #${order.id} · ${order.hotelName}") }
                                    Span(attrs = { classes("badge") }) { Text(order.status) }
                                }
                                P(attrs = { classes("price") }) { Text("Total: ₹${order.total}") }
                                order.pickupToken?.let { token ->
                                    P(attrs = { classes("notice") }) { Text("Pickup Token: $token") }
                                }
                                if (order.status == "PLACED") {
                                    Button(attrs = {
                                        classes("button", "danger")
                                        if (busy) disabled()
                                        onClick {
                                            busy = true
                                            scope.launch {
                                                showError {
                                                    val cancelled = client.cancel(order.id)
                                                    userOrders = userOrders.map { if (it.id == cancelled.id) cancelled else it }
                                                    notice = "Order #${order.id} cancelled."
                                                }
                                                busy = false
                                            }
                                        }
                                    }) { Text("Cancel order") }
                                }
                            }
                        }
                    }
                }
            } else {
                val hotel = selected!!
                Button(attrs = {
                    classes("button", "secondary")
                    if (busy || pendingKey != null) disabled()
                    onClick { selected = null; quantities = emptyMap(); notice = null }
                }) { Text("← All hotels") }
                Div(attrs = { classes("section-title") }) { H2 { Text("Menu") } }
                if (menu.isEmpty()) P(attrs = { classes("card", "muted") }) { Text("No items are available right now.") }
                menu.forEach { item ->
                    val quantity = quantities[item.id] ?: 0
                    Div(attrs = { classes("card", "menu-item-row") }) {
                        FoodItemThumbnail(imageUrl = item.imageUrl, name = item.name)
                        Div(attrs = { classes("menu-item-info") }) {
                            H3 { Text(item.name) }
                            item.description?.takeIf { it.isNotBlank() }?.let { P(attrs = { classes("muted") }) { Text(it) } }
                            Span(attrs = { classes("price") }) { Text("₹${item.price}") }
                        }
                        if (!item.available) {
                            Span(attrs = { classes("unavailable") }) { Text("Unavailable") }
                        } else {
                            Div(attrs = { classes("counter") }) {
                                Button(attrs = {
                                    classes("button", "secondary")
                                    if (quantity == 0 || busy || pendingKey != null) disabled()
                                    onClick { quantities = quantities + (item.id to quantity - 1) }
                                }) { Text("−") }
                                Span { Text("$quantity") }
                                Button(attrs = {
                                    classes("button", "secondary")
                                    if (busy || pendingKey != null || quantity >= minOf(item.quantityAvailable ?: 20, 20) ||
                                        (quantity == 0 && quantities.count { it.value > 0 } >= 30)) disabled()
                                    onClick { quantities = quantities + (item.id to quantity + 1) }
                                }) { Text("+") }
                            }
                        }
                    }
                }

                val lines = quantities.filterValues { it > 0 }.map { OrderLine(it.key, it.value) }
                if (lines.isNotEmpty()) {
                    Div(attrs = { classes("card", "stack") }) {
                        H3 { Text("Your order") }
                        P(attrs = { classes("muted") }) { Text("${lines.sumOf { it.quantity }} items · Pay at pickup") }
                        P(attrs = { classes("price") }) { Text("Estimated total: ₹${estimatedTotal(menu, quantities)}") }
                        TextInput(attrs = {
                            attr("placeholder", "Note for the hotel (optional)")
                            attr("aria-label", "Note for the hotel")
                            value(note)
                            attr("maxlength", "255")
                            if (busy || pendingKey != null) disabled()
                            onInput { note = it.value }
                        })
                        Small { Text("The hotel confirms availability and the final total when you place the order.") }
                        if (pendingKey != null) Small { Text("The result is uncertain. Retry this same order; do not create a new order.") }
                        Button(attrs = {
                            classes("button", "wide")
                            if (busy) disabled()
                            onClick {
                                busy = true
                                scope.launch {
                                    try {
                                        error = null
                                        val key = pendingKey ?: newOrderKey()
                                        val request = PlaceOrder(hotel.id, lines, note.trim().ifEmpty { null })
                                        if (!mockMode) savePendingOrder(PendingOrder(client.customerId, hotel, menu, request, key))
                                        pendingKey = key
                                        val order = client.place(request, key)
                                        if (!mockMode) clearPendingOrder()
                                        pendingKey = null
                                        quantities = emptyMap()
                                        selected = null
                                        try { loadOrders(client) } catch (_: Exception) {}
                                        notice = "Order #${order.id} placed. Total: ₹${order.total}. Pay at pickup."
                                        if (!mockMode) closeTelegramMiniApp()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        if (e is ApiException && e.status in 400..499 && e.status != 408) {
                                            if (!mockMode) clearPendingOrder()
                                            pendingKey = null
                                        }
                                        error = if (e is ApiException) e.message else "Could not confirm your order. Retry the same order."
                                    } finally {
                                        busy = false
                                    }
                                }

                            }
                        }) { Text(if (pendingKey == null) "Place order" else "Retry order") }
                    }
                }
            }

        }
    }
}
