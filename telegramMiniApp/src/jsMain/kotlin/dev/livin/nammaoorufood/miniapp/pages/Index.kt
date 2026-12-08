package dev.livin.nammaoorufood.miniapp.pages

import androidx.compose.runtime.*
import com.varabyte.kobweb.compose.css.*
import com.varabyte.kobweb.compose.foundation.layout.Arrangement
import com.varabyte.kobweb.compose.foundation.layout.Box
import com.varabyte.kobweb.compose.foundation.layout.Column
import com.varabyte.kobweb.compose.foundation.layout.Row
import com.varabyte.kobweb.compose.ui.Alignment
import com.varabyte.kobweb.compose.ui.Modifier
import com.varabyte.kobweb.compose.ui.graphics.Color
import com.varabyte.kobweb.compose.ui.graphics.Colors
import com.varabyte.kobweb.compose.ui.modifiers.attr
import com.varabyte.kobweb.compose.ui.modifiers.*
import com.varabyte.kobweb.compose.ui.styleModifier
import com.varabyte.kobweb.core.Page
import com.varabyte.kobweb.silk.components.forms.Button
import com.varabyte.kobweb.silk.components.forms.TextInput
import com.varabyte.kobweb.silk.components.text.SpanText as Text
import com.varabyte.kobweb.silk.style.CssStyle
import com.varabyte.kobweb.silk.style.toModifier
import dev.livin.nammaoorufood.miniapp.*
import kotlinx.browser.document
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.css.*
import org.w3c.dom.HTMLImageElement
import org.w3c.dom.events.Event
import kotlin.time.Duration.Companion.milliseconds

private val BrandGreen = Color.rgb(35, 109, 75)
private val MutedTextColor = Color.rgb(102, 119, 110)
private val SurfaceBorderColor = Color.rgb(230, 235, 229)
private val SoftGreen = Color.rgb(237, 243, 238)

val MiniAppCardStyle = CssStyle {
    base {
        Modifier
            .backgroundColor(Colors.White)
            .border(1.px, LineStyle.Solid, SurfaceBorderColor)
            .borderRadius(16.px)
            .padding(16.px)
            .margin(0.px, 0.px, 10.px, 0.px)
    }
}

val MiniAppButtonBaseStyle = CssStyle {
    base {
        Modifier
            .borderRadius(10.px)
            .border(0.px, LineStyle.Solid, Colors.Transparent)
            .padding(10.px, 15.px)
            .fontWeight(FontWeight.SemiBold)
    }
}

val MiniAppPrimaryButtonStyle = CssStyle {
    base {
        Modifier
            .backgroundColor(BrandGreen)
            .color(Colors.White)
    }
}

val MiniAppSecondaryButtonStyle = CssStyle {
    base {
        Modifier
            .backgroundColor(SoftGreen)
            .color(Color.rgb(40, 93, 67))
    }
}

val MiniAppDangerButtonStyle = CssStyle {
    base {
        Modifier
            .backgroundColor(Color.rgb(255, 241, 237))
            .color(Color.rgb(165, 61, 43))
    }
}

val MiniAppInputStyle = CssStyle {
    base {
        Modifier
            .border(1.px, LineStyle.Solid, Color.rgb(213, 222, 214))
            .borderRadius(10.px)
            .padding(11.px)
            .fontFamily("inherit")
            .fontSize(1.cssRem)
    }
}

val MiniAppBlockTextStyle = CssStyle {
    base {
        Modifier
            .display(DisplayStyle.Block)
            .lineHeight(1.5)
    }
}

val MiniAppMutedTextStyle = CssStyle {
    base {
        Modifier
            .display(DisplayStyle.Block)
            .lineHeight(1.5)
            .color(MutedTextColor)
            .fontSize(0.9.cssRem)
    }
}

val MiniAppPriceTextStyle = CssStyle {
    base {
        Modifier
            .display(DisplayStyle.Block)
            .lineHeight(1.5)
            .fontWeight(FontWeight.Bold)
            .color(Color.rgb(40, 93, 67))
    }
}

val MiniAppMessageBaseStyle = CssStyle {
    base {
        Modifier
            .borderRadius(12.px)
            .padding(12.px)
            .margin(12.px, 0.px)
            .lineHeight(1.4)
    }
}

val MiniAppErrorMessageStyle = CssStyle {
    base {
        Modifier
            .backgroundColor(Color.rgb(255, 241, 237))
            .color(Color.rgb(146, 62, 46))
    }
}

val MiniAppNoticeMessageStyle = CssStyle {
    base {
        Modifier
            .backgroundColor(Color.rgb(238, 245, 235))
            .color(Color.rgb(49, 93, 59))
    }
}

val MiniAppBadgeStyle = CssStyle {
    base {
        Modifier
            .backgroundColor(Color.rgb(232, 245, 233))
            .color(Color.rgb(37, 116, 71))
            .borderRadius(20.px)
            .padding(5.px, 9.px)
            .fontSize(0.75.cssRem)
            .fontWeight(FontWeight.Bold)
            .whiteSpace(WhiteSpace.NoWrap)
    }
}

val MiniAppHeadingBaseStyle = CssStyle {
    base {
        Modifier
            .display(DisplayStyle.Block)
            .fontWeight(FontWeight.Bold)
    }
}

val MiniAppTitleStyle = CssStyle {
    base {
        Modifier
            .fontSize(1.65.cssRem)
            .letterSpacing(-0.03.cssRem)
    }
}

val MiniAppSectionHeadingStyle = CssStyle {
    base {
        Modifier.fontSize(1.25.cssRem)
    }
}

val MiniAppItemHeadingStyle = CssStyle {
    base {
        Modifier.fontSize(1.cssRem)
    }
}

val MiniAppSectionTitleStyle = CssStyle {
    base {
        Modifier
            .width(100.percent)
            .margin(22.px, 0.px, 12.px, 0.px)
    }
}

@Composable
private fun Modifier.cardSurface() = then(MiniAppCardStyle.toModifier())

@Composable
private fun Modifier.buttonSurface(
    secondary: Boolean = false,
    danger: Boolean = false,
    wide: Boolean = false
) = then(MiniAppButtonBaseStyle.toModifier())
    .then(
        when {
            danger -> MiniAppDangerButtonStyle
            secondary -> MiniAppSecondaryButtonStyle
            else -> MiniAppPrimaryButtonStyle
        }
            .toModifier()
    )
    .then(if (wide) Modifier.width(100.percent) else Modifier)

@Composable
private fun Modifier.inputSurface() = width(100.percent).then(MiniAppInputStyle.toModifier())

@Composable
private fun Modifier.blockText() = then(MiniAppBlockTextStyle.toModifier())

@Composable
private fun Modifier.mutedText() = then(MiniAppMutedTextStyle.toModifier())

@Composable
private fun Modifier.priceText() = then(MiniAppPriceTextStyle.toModifier())

@Composable
private fun Modifier.messageSurface(error: Boolean) = then(MiniAppMessageBaseStyle.toModifier())
    .then((if (error) MiniAppErrorMessageStyle else MiniAppNoticeMessageStyle).toModifier())

@Composable
private fun Modifier.badgeSurface() = then(MiniAppBadgeStyle.toModifier())

@Composable
private fun Heading(text: String, level: Int, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier.headingSurface(level))
}

@Composable
private fun Modifier.headingSurface(level: Int) = this
    .attr("role", "heading")
    .attr("aria-level", level.toString())
    .then(MiniAppHeadingBaseStyle.toModifier())
    .then(
        when (level) {
            1 -> MiniAppTitleStyle
            2 -> MiniAppSectionHeadingStyle
            else -> MiniAppItemHeadingStyle
        }.toModifier()
    )

@Composable
private fun Modifier.sectionTitle() = then(MiniAppSectionTitleStyle.toModifier())

private fun String.asCssUrl(): String {
    val escaped = replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\a ")
        .replace("\r", "\\d ")
        .replace("\u000C", "\\c ")
    return "url(\"$escaped\")"
}

private fun Modifier.menuImage(url: String) = this.styleModifier {
    backgroundImage(url.asCssUrl())
    backgroundSize("cover")
    backgroundPosition("center")
    backgroundRepeat("no-repeat")
}

@Composable
private fun FoodItemThumbnail(imageUrl: String?, name: String) {
    var imageLoaded by remember(imageUrl) { mutableStateOf(false) }
    var imageError by remember(imageUrl) { mutableStateOf(false) }
    val validUrl = imageUrl?.trim()?.takeIf { it.isNotEmpty() }

    DisposableEffect(validUrl) {
        imageLoaded = false
        imageError = false
        val probe = validUrl?.let { document.createElement("img") as HTMLImageElement }
        val onLoad: (Event) -> Unit = { imageLoaded = true }
        val onError: (Event) -> Unit = { imageError = true }
        probe?.addEventListener("load", onLoad)
        probe?.addEventListener("error", onError)
        probe?.src = validUrl.orEmpty()
        onDispose {
            probe?.removeEventListener("load", onLoad)
            probe?.removeEventListener("error", onError)
        }
    }

    val loadedImageModifier = if (validUrl != null && imageLoaded && !imageError) {
        Modifier.styleModifier {
            backgroundImage(validUrl.asCssUrl())
            backgroundSize("cover")
            backgroundPosition("center")
            backgroundRepeat("no-repeat")
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .width(64.px)
            .height(64.px)
            .borderRadius(12.px)
            .overflow(Overflow.Hidden)
            .backgroundColor(Color.rgb(230, 235, 229))
            .then(loadedImageModifier)
            .attr("role", "img")
            .attr("aria-label", "$name food image"),
        contentAlignment = Alignment.Center
    ) {
        if (validUrl == null || imageError || !imageLoaded) {
            Text(
                "🍽️",
                modifier = Modifier
                    .fontSize(1.5.cssRem)
                    .color(MutedTextColor)
                    .attr("aria-hidden", "true")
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
            Text(
                text.substring(match, match + term.length),
                modifier = Modifier
                    .backgroundColor(Color.rgb(255, 224, 138))
                    .borderRadius(3.px)
                    .padding(0.px, 2.px)
            )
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

    Column(
        modifier = Modifier
            .width(100.percent)
            .maxWidth(700.px)
            .styleModifier {
                property("margin-left", StylePropertyValue("auto"))
                property("margin-right", StylePropertyValue("auto"))
            }
            .padding(20.px, 16.px, 48.px)
            .attr("role", "main"),
        verticalArrangement = Arrangement.Top
    ) {
        Column(
            modifier = Modifier.styleModifier { marginBottom(24.px) },
            verticalArrangement = Arrangement.spacedBy(5.px)
        ) {
            Text(
                "Namma Ooru Food",
                modifier = Modifier
                    .color(BrandGreen)
                    .fontWeight(FontWeight.Bold)
                    .fontSize(0.78.cssRem)
                    .textTransform(TextTransform.Uppercase)
                    .letterSpacing(0.12.cssRem)
            )
            Heading(selected?.name ?: "Find your food", level = 1)
            Text("Local favourites, ready for pickup.", modifier = Modifier.mutedText())
        }
        if (mockMode) {
            Text(
                "Mock mode: sample data only. Orders are not sent and are cleared on reload.",
                modifier = Modifier.messageSurface(error = false).attr("role", "status")
            )
        }
        error?.let { message ->
            Text(message, modifier = Modifier.messageSurface(error = true).attr("role", "alert"))
        }
        notice?.let { message ->
            Text(message, modifier = Modifier.messageSurface(error = false).attr("role", "status"))
        }
        if (loading) {
            Text("Connecting to Telegram…", modifier = Modifier.mutedText())
        } else if (api == null) {
            Text(
                "Please reopen the Mini App from your bot and try again.",
                modifier = Modifier.mutedText()
            )
        } else {
            val client = api!!
            if (selected == null) {
                Row(
                    modifier = Modifier.sectionTitle(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Heading("Open hotels", level = 2)
                    Button(
                        onClick = {
                            busy = true
                            scope.launch {
                                showError { loadHotels(client, page, searchQuery) }
                                busy = false
                            }
                        },
                        modifier = Modifier.buttonSurface(secondary = true),
                        enabled = !busy
                    ) { Text("Refresh") }
                }
                TextInput(
                    text = searchQuery,
                    onTextChange = {
                        searchQuery = it
                        searchEdited = true
                        page = 1
                    },
                    modifier = Modifier.inputSurface()
                        .styleModifier { marginBottom(12.px) }
                        .attr("aria-label", "Search hotels by name or address"),
                    placeholder = "Search hotels by name or address"
                )
                if (hotels.isEmpty()) {
                    Text(
                        if (searchQuery.isBlank()) "No hotels are open right now." else "No hotels match your search.",
                        modifier = Modifier.cardSurface().mutedText()
                    )
                }
                hotels.forEach { hotel ->
                    Column(
                        modifier = Modifier.cardSurface().width(100.percent),
                        verticalArrangement = Arrangement.spacedBy(8.px)
                    ) {
                        hotel.imageUrl?.takeIf { it.isNotBlank() }?.let { imageUrl ->
                            Box(
                                modifier = Modifier
                                    .width(100.percent)
                                    .height(220.px)
                                    .borderRadius(10.px)
                                    .menuImage(imageUrl)
                                    .attr("role", "img")
                                    .attr("aria-label", "${hotel.name} hotel image")
                            ) {}
                        }
                        Row(
                            modifier = Modifier.width(100.percent),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.headingSurface(3)) {
                                HighlightMatches(hotel.name, searchQuery)
                            }
                            Text("Open", modifier = Modifier.badgeSurface())
                        }
                        Column(modifier = Modifier.mutedText()) {
                            HighlightMatches(hotel.address, searchQuery)
                        }
                        hotel.description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, modifier = Modifier.mutedText())
                        }
                        Button(
                            onClick = {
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
                            },
                            modifier = Modifier.buttonSurface(secondary = true),
                            enabled = !busy && (pendingKey == null || cartHotelId == hotel.id)
                        ) { Text("View menu") }
                    }
                }

                Row(
                    modifier = Modifier
                        .width(100.percent)
                        .styleModifier { marginTop(12.px) },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            busy = true
                            scope.launch {
                                showError { loadHotels(client, page - 1, searchQuery) }
                                busy = false
                            }
                        },
                        modifier = Modifier.buttonSurface(secondary = true),
                        enabled = page > 1 && !busy
                    ) { Text("Previous") }
                    Text("Page $page", modifier = Modifier.mutedText())
                    Button(
                        onClick = {
                            busy = true
                            scope.launch {
                                showError { loadHotels(client, page + 1, searchQuery) }
                                busy = false
                            }
                        },
                        modifier = Modifier.buttonSurface(secondary = true),
                        enabled = page * 20 < total && !busy
                    ) { Text("Next") }
                }
            } else {
                Button(
                    onClick = { requestLeave() },
                    modifier = Modifier.buttonSurface(secondary = true),
                    enabled = !busy && !submittingOrder
                ) { Text("← All hotels") }
                Row(
                    modifier = Modifier.sectionTitle(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) { Heading("Menu", level = 2) }
                if (menu.isEmpty()) {
                    Text("No items are available right now.", modifier = Modifier.cardSurface().mutedText())
                }
                menu.forEach { item ->
                    val quantity = quantities[item.id] ?: 0
                    Row(
                        modifier = Modifier.cardSurface().width(100.percent),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FoodItemThumbnail(imageUrl = item.imageUrl, name = item.name)
                        Column(
                            modifier = Modifier
                                .styleModifier {
                                    flexGrow(1)
                                    minWidth(0.px)
                                    padding(8.px)
                                },
                            verticalArrangement = Arrangement.spacedBy(4.px)
                        ) {
                            Heading(item.name, level = 3)
                            item.description?.takeIf { it.isNotBlank() }?.let {
                                Text(it, modifier = Modifier.mutedText())
                            }
                            Text("₹${item.price}", modifier = Modifier.priceText())
                        }
                        if (!item.available) {
                            Text(
                                "Unavailable",
                                modifier = Modifier
                                    .color(Color.rgb(146, 62, 46))
                                    .fontSize(0.8.cssRem)
                                    .fontWeight(FontWeight.SemiBold)
                            )
                        } else {
                            Row(
                                modifier = Modifier.whiteSpace(WhiteSpace.NoWrap),
                                horizontalArrangement = Arrangement.spacedBy(10.px),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { quantities = quantities + (item.id to quantity - 1) },
                                    modifier = Modifier
                                        .buttonSurface(secondary = true)
                                        .width(34.px)
                                        .height(34.px)
                                        .padding(0.px),
                                    enabled = quantity > 0 && !busy && pendingKey == null
                                ) { Text("−") }
                                Text("$quantity")
                                Button(
                                    onClick = { quantities = quantities + (item.id to quantity + 1) },
                                    modifier = Modifier
                                        .buttonSurface(secondary = true)
                                        .width(34.px)
                                        .height(34.px)
                                        .padding(0.px),
                                    enabled = !busy && pendingKey == null &&
                                        quantity < minOf(item.quantityAvailable ?: 20, 20) &&
                                        (quantity > 0 || quantities.count { it.value > 0 } < 30)
                                ) { Text("+") }
                            }
                        }
                    }
                }

                if (selectedOrderLines.isNotEmpty()) {
                    Column(
                        modifier = Modifier.cardSurface().width(100.percent),
                        verticalArrangement = Arrangement.spacedBy(8.px)
                    ) {
                        Heading("Your order", level = 3)
                        Text(
                            "${selectedOrderLines.sumOf { it.quantity }} items · Pay at pickup",
                            modifier = Modifier.mutedText()
                        )
                        Text(
                            "Estimated total: ₹${estimatedTotal(menu, quantities)}",
                            modifier = Modifier.priceText()
                        )
                        TextInput(
                            text = note,
                            onTextChange = { note = it },
                            modifier = Modifier.inputSurface()
                                .attr("aria-label", "Note for the hotel")
                                .attr("maxlength", "255"),
                            placeholder = "Note for the hotel (optional)",
                            enabled = !busy && pendingKey == null
                        )
                        Text(
                            "The hotel confirms availability and the final total when you place the order.",
                            modifier = Modifier.mutedText().fontSize(0.8.cssRem)
                        )
                        if (pendingKey != null) {
                            Text(
                                "The result is uncertain. Retry this same order; do not create a new order.",
                                modifier = Modifier.mutedText().fontSize(0.8.cssRem)
                            )
                        }
                        Button(
                            onClick = {
                                if (!submittingOrder && countdownSeconds == null) {
                                    countdownSeconds = 2
                                }
                            },
                            modifier = Modifier.buttonSurface(wide = true),
                            enabled = !busy && !submittingOrder
                        ) { Text(if (pendingKey == null) "Place order" else "Retry order") }
                    }
                }
            }

        }

        if (showLeaveConfirmation) {
            Column(
                modifier = Modifier
                    .width(100.vw)
                    .height(100.vh)
                    .styleModifier {
                        position(Position.Fixed)
                        top(0.px)
                        left(0.px)
                        property("z-index", StylePropertyValue("1000"))
                        backgroundColor(Color.rgba(20, 34, 29, 0.8f))
                        padding(18.px)
                        boxSizing("border-box")
                    }
                    .attr("role", "presentation"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .width(100.percent)
                        .maxWidth(440.px)
                        .maxHeight(90.vh)
                        .styleModifier { overflowY("auto") }
                        .backgroundColor(Colors.White)
                        .borderRadius(18.px)
                        .padding(22.px)
                        .attr("role", "dialog")
                        .attr("aria-modal", "true")
                        .attr("aria-labelledby", "leave-dialog-title"),
                    verticalArrangement = Arrangement.spacedBy(14.px)
                ) {
                    Heading("Leave This Page?", level = 2, modifier = Modifier.attr("id", "leave-dialog-title"))
                    Text(
                        "Are you sure you want to leave this page? Your current cart and order progress may be affected.",
                        modifier = Modifier.mutedText()
                    )
                    Row(
                        modifier = Modifier
                            .width(100.percent)
                            .styleModifier {
                                gap(10.px)
                                property("flex-wrap", StylePropertyValue("wrap"))
                            },
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = { showLeaveConfirmation = false },
                            modifier = Modifier.buttonSurface(secondary = true)
                        ) { Text("Stay") }
                        Button(
                            onClick = {
                                showLeaveConfirmation = false
                                selected = null
                                if (pendingKey == null) notice = null
                                leaveOrderingHistoryEntry()
                            },
                            modifier = Modifier.buttonSurface(danger = true)
                        ) { Text("Leave") }
                    }
                }
            }
        }

        if (countdownSeconds != null) {
            Column(
                modifier = Modifier
                    .width(100.vw)
                    .height(100.vh)
                    .styleModifier {
                        position(Position.Fixed)
                        top(0.px)
                        left(0.px)
                        property("z-index", StylePropertyValue("1000"))
                        backgroundColor(Color.rgba(20, 34, 29, 0.8f))
                        padding(18.px)
                        boxSizing("border-box")
                    }
                    .attr("role", "presentation"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .width(100.percent)
                        .maxWidth(440.px)
                        .maxHeight(90.vh)
                        .styleModifier { overflowY("auto") }
                        .backgroundColor(Colors.White)
                        .borderRadius(18.px)
                        .padding(22.px)
                        .attr("role", "dialog")
                        .attr("aria-modal", "true")
                        .attr("aria-labelledby", "order-confirm-title"),
                    verticalArrangement = Arrangement.spacedBy(14.px)
                ) {
                    Heading("Confirm Your Order", level = 2, modifier = Modifier.attr("id", "order-confirm-title"))
                    Text("Review your order before placing it.", modifier = Modifier.mutedText())
                    Column(
                        modifier = Modifier
                            .width(100.percent)
                            .backgroundColor(Color.rgb(247, 246, 242))
                            .borderRadius(12.px)
                            .padding(14.px),
                        verticalArrangement = Arrangement.spacedBy(8.px)
                    ) {
                        Text("Hotel: ${selected?.name.orEmpty()}", modifier = Modifier.blockText())
                        selectedOrderLines.forEach { line ->
                            val itemName = menu.firstOrNull { it.id == line.foodItemId }?.name ?: "Food item"
                            Text("$itemName × ${line.quantity}", modifier = Modifier.blockText())
                        }
                        Text(
                            "Total Amount: ₹${estimatedTotal(menu, quantities)}",
                            modifier = Modifier.priceText()
                        )
                    }
                    Row(
                        modifier = Modifier
                            .width(100.percent)
                            .styleModifier {
                                gap(10.px)
                                property("flex-wrap", StylePropertyValue("nowrap"))
                            },
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = {
                                if (!submittingOrder) countdownSeconds = null
                            },
                            modifier = Modifier.buttonSurface(secondary = true)
                                .styleModifier {
                                    flexGrow(1)
                                    minWidth(0.px)
                                    fontSize(0.9.cssRem)
                                    whiteSpace(WhiteSpace.NoWrap)
                                },
                            enabled = !submittingOrder
                        ) { Text("Review Cart") }
                        Button(
                            onClick = {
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
                            },
                            modifier = Modifier.buttonSurface()
                                .styleModifier {
                                    flexGrow(1)
                                    minWidth(0.px)
                                    fontSize(0.9.cssRem)
                                    whiteSpace(WhiteSpace.NoWrap)
                                },
                            enabled = countdownSeconds == 0 && !submittingOrder
                        ) {
                            if (submittingOrder) {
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
