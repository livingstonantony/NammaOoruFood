package dev.livin.nammaoorufood.miniapp.pages

import androidx.compose.runtime.*
import com.varabyte.kobweb.compose.ui.Modifier
import com.varabyte.kobweb.compose.ui.modifiers.attr
import com.varabyte.kobweb.compose.ui.modifiers.classNames
import com.varabyte.kobweb.compose.ui.toAttrs
import com.varabyte.kobweb.core.Page
import dev.livin.nammaoorufood.miniapp.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.disabled
import org.jetbrains.compose.web.dom.*
import kotlin.time.Duration.Companion.milliseconds

@Composable
private fun FoodItemThumbnail(imageUrl: String?, name: String) {
    var imageLoaded by remember(imageUrl) { mutableStateOf(false) }
    var imageError by remember(imageUrl) { mutableStateOf(false) }
    val validUrl = imageUrl?.trim()?.takeIf { it.isNotEmpty() }

    Div(attrs = Modifier.classNames("food-thumbnail-container").toAttrs()) {
        if (validUrl == null || imageError || !imageLoaded) {
            Div(attrs = Modifier.classNames("food-thumbnail-placeholder").toAttrs()) {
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
            Span(attrs = Modifier.classNames("search-highlight").toAttrs()) {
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
    var cartHotelId by remember { mutableStateOf<Long?>(null) }
    var menu by remember { mutableStateOf<List<FoodItem>>(emptyList()) }
    var quantities by remember { mutableStateOf<Map<Long, Int>>(emptyMap()) }
    var note by remember { mutableStateOf("") }
    var pendingKey by remember { mutableStateOf<String?>(null) }
    var showLeaveConfirmation by remember { mutableStateOf(false) }
    var countdownSeconds by remember { mutableStateOf<Int?>(null) }
    var submittingOrder by remember { mutableStateOf(false) }

    val requestLeave by rememberUpdatedState {
        if (!showLeaveConfirmation && countdownSeconds == null && !submittingOrder) {
            showLeaveConfirmation = true
        }
    }
    val selectedOrderLines = quantities.filterValues { it > 0 }.map { OrderLine(it.key, it.value) }

    DisposableEffect(selected != null) {
        if (selected != null) {
            val removeBrowserBackGuard = installOrderingBackGuard { requestLeave() }
            showTelegramBackButton { requestLeave() }
            onDispose {
                removeBrowserBackGuard()
                hideTelegramBackButton()
            }
        } else {
            hideTelegramBackButton()
            onDispose { }
        }
    }

    suspend fun loadHotels(client: CustomerClient, newPage: Int, query: String? = null) {
        val result = client.hotels(newPage, query)
        hotels = result.items
        page = result.page
        total = result.total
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
                cartHotelId = pending.hotel.id
                menu = pending.menu
                quantities = pending.request.items.associate { it.foodItemId to it.quantity }
                note = pending.request.note.orEmpty()
                pendingKey = pending.key
                notice = "An order is awaiting confirmation. Retry the same order to confirm its status."
            }
            loadHotels(client, 1)
        }
        loading = false
    }

    LaunchedEffect(searchQuery, searchEdited, loading, api) {
        val client = api ?: return@LaunchedEffect
        if (!searchEdited || loading) return@LaunchedEffect
        delay(500.milliseconds)
        busy = true
        try {
            showError { loadHotels(client, 1, searchQuery) }
        } finally {
            busy = false
        }
    }

    LaunchedEffect(countdownSeconds) {
        val seconds = countdownSeconds ?: return@LaunchedEffect
        if (seconds > 0) {
            delay(1_000.milliseconds)
            countdownSeconds = seconds - 1
        }
    }

    Main {
        Div(attrs = Modifier.classNames("header").toAttrs()) {
            Div {
                Div(attrs = Modifier.classNames("brand").toAttrs()) { Text("Namma Ooru Food") }
                H1 { Text(selected?.name ?: "Find your food") }
                P(attrs = Modifier.classNames("muted").toAttrs()) { Text("Local favourites, ready for pickup.") }
            }
        }
        if (mockMode) Div(attrs = Modifier.classNames("notice").attr("role", "status").toAttrs()) {
            Text("Mock mode: sample data only. Orders are not sent and are cleared on reload.")
        }
        if (error != null) Div(attrs = Modifier.classNames("error").attr("role", "alert").toAttrs()) { Text(error!!) }
        if (notice != null) Div(attrs = Modifier.classNames("notice").attr("role", "status").toAttrs()) { Text(notice!!) }
        if (loading) {
            P(attrs = Modifier.classNames("muted").toAttrs()) { Text("Connecting to Telegram…") }
        } else if (api == null) {
            P(attrs = Modifier.classNames("muted").toAttrs()) { Text("Please reopen the Mini App from your bot and try again.") }
        } else {
            val client = api!!
            if (selected == null) {
                Div(attrs = Modifier.classNames("section-title").toAttrs()) {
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
                if (hotels.isEmpty()) P(attrs = Modifier.classNames("card", "muted").toAttrs()) {
                    Text(if (searchQuery.isBlank()) "No hotels are open right now." else "No hotels match your search.")
                }
                hotels.forEach { hotel ->
                    Div(attrs = Modifier.classNames("card", "stack").toAttrs()) {
                        hotel.imageUrl?.takeIf { it.isNotBlank() }?.let { imageUrl ->
                            Img(src = imageUrl, alt = "${hotel.name} hotel image", attrs = Modifier.classNames("hotel-image").toAttrs())
                        }
                        Div(attrs = Modifier.classNames("row").toAttrs()) {
                            H3 { HighlightMatches(hotel.name, searchQuery) }
                            Span(attrs = Modifier.classNames("badge").toAttrs()) { Text("Open") }
                        }
                        P(attrs = Modifier.classNames("muted").toAttrs()) { HighlightMatches(hotel.address, searchQuery) }
                        hotel.description?.takeIf { it.isNotBlank() }?.let { P(attrs = Modifier.classNames("muted").toAttrs()) { Text(it) } }
                        Button(attrs = {
                            classes("button", "secondary")
                            if (busy || (pendingKey != null && cartHotelId != hotel.id)) disabled()
                            onClick {
                                busy = true
                                scope.launch {
                                    showError {
                                        menu = client.menu(hotel.id).items
                                        if (cartHotelId != hotel.id) {
                                            quantities = emptyMap()
                                            note = ""
                                        }
                                        cartHotelId = hotel.id
                                        selected = hotel
                                    }
                                    busy = false
                                }
                            }
                        }) { Text("View menu") }
                    }
                }

                Div(attrs = Modifier.classNames("row").toAttrs()) {
                    Button(attrs = {
                        classes("button", "secondary")
                        if (page <= 1 || busy) disabled()
                        onClick { busy = true; scope.launch { showError { loadHotels(client, page - 1, searchQuery) }; busy = false } }
                    }) { Text("Previous") }
                    Span(attrs = Modifier.classNames("muted").toAttrs()) { Text("Page $page") }
                    Button(attrs = {
                        classes("button", "secondary")
                        if (page * 20 >= total || busy) disabled()
                        onClick { busy = true; scope.launch { showError { loadHotels(client, page + 1, searchQuery) }; busy = false } }
                    }) { Text("Next") }
                }
            } else {
                Button(attrs = {
                    classes("button", "secondary")
                    if (busy || submittingOrder) disabled()
                    onClick { requestLeave() }
                }) { Text("← All hotels") }
                Div(attrs = Modifier.classNames("section-title").toAttrs()) { H2 { Text("Menu") } }
                if (menu.isEmpty()) P(attrs = Modifier.classNames("card", "muted").toAttrs()) { Text("No items are available right now.") }
                menu.forEach { item ->
                    val quantity = quantities[item.id] ?: 0
                    Div(attrs = Modifier.classNames("card", "menu-item-row").toAttrs()) {
                        FoodItemThumbnail(imageUrl = item.imageUrl, name = item.name)
                        Div(attrs = Modifier.classNames("menu-item-info").toAttrs()) {
                            H3 { Text(item.name) }
                            item.description?.takeIf { it.isNotBlank() }?.let { P(attrs = Modifier.classNames("muted").toAttrs()) { Text(it) } }
                            Span(attrs = Modifier.classNames("price").toAttrs()) { Text("₹${item.price}") }
                        }
                        if (!item.available) {
                            Span(attrs = Modifier.classNames("unavailable").toAttrs()) { Text("Unavailable") }
                        } else {
                            Div(attrs = Modifier.classNames("counter").toAttrs()) {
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

                if (selectedOrderLines.isNotEmpty()) {
                    Div(attrs = Modifier.classNames("card", "stack").toAttrs()) {
                        H3 { Text("Your order") }
                        P(attrs = Modifier.classNames("muted").toAttrs()) { Text("${selectedOrderLines.sumOf { it.quantity }} items · Pay at pickup") }
                        P(attrs = Modifier.classNames("price").toAttrs()) { Text("Estimated total: ₹${estimatedTotal(menu, quantities)}") }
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
                            if (busy || submittingOrder) disabled()
                            onClick {
                                if (!submittingOrder && countdownSeconds == null) {
                                    countdownSeconds = 2
                                }
                            }
                        }) { Text(if (pendingKey == null) "Place order" else "Retry order") }
                    }
                }
            }

        }

        if (showLeaveConfirmation) {
            Div(attrs = Modifier.classNames("dialog-backdrop").attr("role", "presentation").toAttrs()) {
                Div(attrs = {
                    classes("confirmation-dialog")
                    attr("role", "dialog")
                    attr("aria-modal", "true")
                    attr("aria-labelledby", "leave-dialog-title")
                }) {
                    H2(attrs = { attr("id", "leave-dialog-title") }) { Text("Leave This Page?") }
                    P { Text("Are you sure you want to leave this page? Your current cart and order progress may be affected.") }
                    Div(attrs = Modifier.classNames("dialog-actions").toAttrs()) {
                        Button(attrs = {
                            classes("button", "secondary")
                            onClick { showLeaveConfirmation = false }
                        }) { Text("Stay") }
                        Button(attrs = {
                            classes("button", "danger")
                            onClick {
                                showLeaveConfirmation = false
                                selected = null
                                if (pendingKey == null) notice = null
                                leaveOrderingHistoryEntry()
                            }
                        }) { Text("Leave") }
                    }
                }
            }
        }

        if (countdownSeconds != null) {
            Div(attrs = Modifier.classNames("dialog-backdrop").attr("role", "presentation").toAttrs()) {
                Div(attrs = {
                    classes("confirmation-dialog")
                    attr("role", "dialog")
                    attr("aria-modal", "true")
                    attr("aria-labelledby", "order-confirm-title")
                }) {
                    H2(attrs = { attr("id", "order-confirm-title") }) { Text("Confirm Your Order") }
                    P { Text("Review your order before placing it.") }
                    Div(attrs = Modifier.classNames("order-summary").toAttrs()) {
                        P { Text("Hotel: ${selected?.name.orEmpty()}") }
                        selectedOrderLines.forEach { line ->
                            val itemName = menu.firstOrNull { it.id == line.foodItemId }?.name ?: "Food item"
                            P { Text("$itemName × ${line.quantity}") }
                        }
                        P(attrs = Modifier.classNames("price").toAttrs()) {
                            Text("Total Amount: ₹${estimatedTotal(menu, quantities)}")
                        }
                    }
                    Div(attrs = Modifier.classNames("dialog-actions", "order-dialog-actions").toAttrs()) {
                        Button(attrs = {
                            classes("button", "secondary")
                            if (submittingOrder) disabled()
                            onClick {
                                if (!submittingOrder) countdownSeconds = null
                            }
                        }) { Text("Review Cart") }
                        Button(attrs = {
                            classes("button")
                            if (countdownSeconds != 0 || submittingOrder) disabled()
                            onClick {
                                val orderHotel = selected
                                val orderClient = api
                                if (countdownSeconds == 0 && !submittingOrder && orderHotel != null && orderClient != null) {
                                    submittingOrder = true
                                    busy = true
                                    scope.launch {
                                        try {
                                            error = null
                                            val key = pendingKey ?: newOrderKey()
                                            val request = PlaceOrder(orderHotel.id, selectedOrderLines, note.trim().ifEmpty { null })
                                            if (!mockMode) savePendingOrder(PendingOrder(orderClient.customerId, orderHotel, menu, request, key))
                                            pendingKey = key
                                            val order = orderClient.place(request, key)
                                            if (!mockMode) clearPendingOrder()
                                            pendingKey = null
                                            quantities = emptyMap()
                                            cartHotelId = null
                                            selected = null
                                            countdownSeconds = null
                                            notice = "Order #${order.id} placed. Total: ₹${order.total}. Pay at pickup."
                                            leaveOrderingHistoryEntry()
                                            if (!mockMode) closeTelegramMiniApp()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            if (e is ApiException && e.status in 400..499 && e.status != 408) {
                                                if (!mockMode) clearPendingOrder()
                                                pendingKey = null
                                            }
                                            countdownSeconds = null
                                            error = if (e is ApiException) e.message else "Could not confirm your order. Retry the same order."
                                        } finally {
                                            submittingOrder = false
                                            busy = false
                                        }
                                    }
                                }
                            }
                        }) {
                            if (submittingOrder) {
                                Span(attrs = { classes("loading-indicator"); attr("aria-hidden", "true") })
                                Text("Placing order…")
                            } else if (countdownSeconds != null && countdownSeconds!! > 0) {
                                Text("Place Order (${countdownSeconds}s)")
                            } else {
                                Text("Place Order")
                            }
                        }
                    }
                }
            }
        }
    }
}
