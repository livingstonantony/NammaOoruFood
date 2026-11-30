package dev.livin.nammaoorufood.owner.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.livin.nammaoorufood.auth.ApiResult
import dev.livin.nammaoorufood.customer.data.Load
import dev.livin.nammaoorufood.customer.data.errorMessage
import dev.livin.nammaoorufood.customer.data.toLoad
import dev.livin.nammaoorufood.network.*
import dev.livin.nammaoorufood.owner.data.OwnerRepository
import dev.livin.nammaoorufood.owner.data.ImageKitUploadRepository
import dev.livin.nammaoorufood.owner.data.ImageUploadFolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// ---- Hotel (profile, onboarding, hours, accepting switch) ----

data class OwnerHotelState(
    val hotels: Load<List<HotelDto>> = Load.Loading,
    val saving: Boolean = false,
    val message: String? = null,
) {
    val hotel: HotelDto? get() = (hotels as? Load.Success)?.data?.firstOrNull()
}

sealed interface OwnerHotelIntent {
    data object Refresh : OwnerHotelIntent
    data object DismissMessage : OwnerHotelIntent
    data class CreateHotel(val name: String, val description: String, val address: String, val phone: String) : OwnerHotelIntent
    data class UpdateHotel(val id: Long, val name: String, val description: String, val address: String, val phone: String) : OwnerHotelIntent
    data class SetHours(val id: Long, val rows: List<HoursRow>) : OwnerHotelIntent
    data class SetAccepting(val id: Long, val accepting: Boolean) : OwnerHotelIntent
}

class OwnerHotelViewModel(
    private val repo: OwnerRepository,
    private val eventBus: LiveEventBus,
    uploader: ImageKitUploadRepository,
) : ViewModel() {
    val image = OwnerImageEditor(uploader, viewModelScope, ImageUploadFolder.HOTEL)
    private val _state = MutableStateFlow(OwnerHotelState())
    val state: StateFlow<OwnerHotelState> = _state.asStateFlow()

    init {
        refresh()
        eventBus.events
            .onEach { event ->
                if (event.type == "HOTEL_UPDATED") {
                    refresh()
                }
            }
            .launchIn(viewModelScope)
    }

    fun onIntent(intent: OwnerHotelIntent) {
        when (intent) {
            OwnerHotelIntent.Refresh -> refresh()
            OwnerHotelIntent.DismissMessage -> dismissMessage()
            is OwnerHotelIntent.CreateHotel -> createHotel(intent.name, intent.description, intent.address, intent.phone)
            is OwnerHotelIntent.UpdateHotel -> updateHotel(intent.id, intent.name, intent.description, intent.address, intent.phone)
            is OwnerHotelIntent.SetHours -> setHours(intent.id, intent.rows)
            is OwnerHotelIntent.SetAccepting -> setAccepting(intent.id, intent.accepting)
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            val result = repo.hotels()
            _state.update { if (result is ApiResult.Success || it.hotels !is Load.Success) it.copy(hotels = result.toLoad()) else it }
        }
    }

    private fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun mutate(action: suspend () -> ApiResult<HotelDto>, onDone: (() -> Unit)? = null) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, message = null) }
        viewModelScope.launch {
            when (val r = action()) {
                is ApiResult.Success -> {
                    _state.update { s ->
                        val list = (s.hotels as? Load.Success)?.data.orEmpty()
                        val updated = if (list.any { it.id == r.value.id }) list.map { if (it.id == r.value.id) r.value else it } else list + r.value
                        s.copy(hotels = Load.Success(updated), saving = false, message = "Saved")
                    }
                    onDone?.invoke()
                }
                else -> _state.update { it.copy(saving = false, message = r.errorMessage()) }
            }
        }
    }

    private fun createHotel(name: String, description: String, address: String, phone: String) {
        validateHotelForm(name, address)?.let { return _state.update { s -> s.copy(message = it) } }
        mutate({
            when (val imageUrl = image.resolveUrl()) {
                is ApiResult.Success -> repo.createHotel(request(name, description, address, phone).copy(imageUrl = imageUrl.value))
                is ApiResult.Rejected -> imageUrl
                is ApiResult.NetworkError -> imageUrl
            }
        })
    }

    private fun updateHotel(id: Long, name: String, description: String, address: String, phone: String) {
        validateHotelForm(name, address)?.let { return _state.update { s -> s.copy(message = it) } }
        mutate({
            when (val imageUrl = image.resolveUrl()) {
                is ApiResult.Success -> repo.updateHotel(id, request(name, description, address, phone).copy(imageUrl = imageUrl.value))
                is ApiResult.Rejected -> imageUrl
                is ApiResult.NetworkError -> imageUrl
            }
        })
    }

    private fun setHours(id: Long, rows: List<HoursRow>) {
        when (val r = buildHours(rows)) {
            is HoursResult.Invalid -> _state.update { it.copy(message = r.message) }
            is HoursResult.Valid -> mutate({ repo.setHours(id, r.hours) })
        }
    }

    private fun setAccepting(id: Long, accepting: Boolean) = mutate({ repo.setAcceptingOrders(id, accepting) })

    private fun request(name: String, description: String, address: String, phone: String) =
        HotelRequest(name.trim(), description.trim().ifEmpty { null }, address.trim(), phone.trim().ifEmpty { null })
}

// ---- Dashboard ----

enum class OwnerSalesPeriod(val title: String, val queryValue: String) {
    TODAY("Today", "today"),
    THIS_WEEK("This Week", "week"),
    THIS_MONTH("This Month", "month"),
    CUSTOM("Custom Date", "custom"),
}

data class OwnerDashboardState(
    val dashboard: Load<OwnerDashboardDto> = Load.Loading,
    val salesReport: Load<OwnerSalesReportDto> = Load.Loading,
    val isSalesReportRefreshing: Boolean = false,
    val salesReportRefreshError: String? = null,
    val salesPeriod: OwnerSalesPeriod = OwnerSalesPeriod.TODAY,
    val today: String? = null,
    val todayEpochMillis: Long? = null,
    val customFrom: String = "",
    val customTo: String = "",
    val customRangeError: String? = null,
)

sealed interface OwnerDashboardIntent {
    data object Refresh : OwnerDashboardIntent
    data object RefreshDashboard : OwnerDashboardIntent
    data class SelectSalesPeriod(val period: OwnerSalesPeriod) : OwnerDashboardIntent
    data class SetCustomSalesRange(val from: String? = null, val to: String? = null) : OwnerDashboardIntent
    data object ApplyCustomSalesRange : OwnerDashboardIntent
}

class OwnerDashboardViewModel(
    private val repo: OwnerRepository,
    private val eventBus: LiveEventBus,
) : ViewModel() {
    private val _state = MutableStateFlow(OwnerDashboardState())
    val state: StateFlow<OwnerDashboardState> = _state.asStateFlow()
    private var salesReportRequest = 0

    init {
        refresh()
        eventBus.events
            .onEach { event ->
                if (event.type == "ORDER_UPDATED") {
                    refreshDashboard()
                }
            }
            .launchIn(viewModelScope)
    }

    fun onIntent(intent: OwnerDashboardIntent) {
        when (intent) {
            OwnerDashboardIntent.Refresh -> refresh()
            OwnerDashboardIntent.RefreshDashboard -> refreshDashboard()
            is OwnerDashboardIntent.SelectSalesPeriod -> selectSalesPeriod(intent.period)
            is OwnerDashboardIntent.SetCustomSalesRange -> setCustomSalesRange(intent.from, intent.to)
            OwnerDashboardIntent.ApplyCustomSalesRange -> applyCustomSalesRange()
        }
    }

    private fun refresh() {
        refreshDashboard()
        val state = _state.value
        if (state.salesPeriod == OwnerSalesPeriod.CUSTOM && state.today != null) {
            loadSalesReport(
                OwnerSalesPeriod.CUSTOM,
                state.customFrom.ifBlank { state.today },
                state.customTo.ifBlank { state.today },
                keepCurrent = true,
            )
        } else {
            loadSalesReport(
                if (state.salesPeriod == OwnerSalesPeriod.CUSTOM) OwnerSalesPeriod.TODAY else state.salesPeriod,
                keepCurrent = true,
            )
        }
    }

    private fun refreshDashboard() {
        viewModelScope.launch {
            val r = repo.dashboard()
            _state.update { if (r is ApiResult.Success || it.dashboard !is Load.Success) it.copy(dashboard = r.toLoad()) else it }
        }
    }

    private fun selectSalesPeriod(period: OwnerSalesPeriod) {
        val state = _state.value
        if (period == OwnerSalesPeriod.CUSTOM) {
            val today = state.today.orEmpty()
            _state.update {
                it.copy(
                    salesPeriod = period,
                    customFrom = it.customFrom.ifBlank { today },
                    customTo = it.customTo.ifBlank { today },
                    customRangeError = null,
                )
            }
            if (today.isBlank()) loadSalesReport(OwnerSalesPeriod.TODAY)
        } else {
            _state.update { it.copy(salesPeriod = period, customRangeError = null) }
            loadSalesReport(period)
        }
    }

    private fun setCustomSalesRange(from: String?, to: String?) {
        _state.update {
            it.copy(
                customFrom = from ?: it.customFrom,
                customTo = to ?: it.customTo,
                customRangeError = null,
            )
        }
    }

    private fun applyCustomSalesRange() {
        val state = _state.value
        val today = state.today
        when {
            today == null -> _state.update { it.copy(customRangeError = "Unable to determine today's date. Refresh and try again.") }
            state.customFrom.isBlank() || state.customTo.isBlank() ->
                _state.update { it.copy(customRangeError = "Choose both start and end dates.") }
            state.customFrom > state.customTo ->
                _state.update { it.copy(customRangeError = "End date must be on or after start date.") }
            state.customFrom > today || state.customTo > today ->
                _state.update { it.copy(customRangeError = "Future dates are not allowed.") }
            else -> {
                _state.update { it.copy(customRangeError = null) }
                loadSalesReport(OwnerSalesPeriod.CUSTOM, state.customFrom, state.customTo)
            }
        }
    }

    private fun loadSalesReport(
        period: OwnerSalesPeriod,
        from: String? = null,
        to: String? = null,
        keepCurrent: Boolean = false,
    ) {
        val requestId = ++salesReportRequest
        _state.update { state ->
            if (keepCurrent && state.salesReport is Load.Success) {
                state.copy(isSalesReportRefreshing = true, salesReportRefreshError = null)
            } else {
                state.copy(
                    salesReport = Load.Loading,
                    isSalesReportRefreshing = false,
                    salesReportRefreshError = null,
                )
            }
        }
        viewModelScope.launch {
            val result = repo.salesReport(period.queryValue, from, to)
            _state.update { state ->
                if (requestId != salesReportRequest) {
                    state
                } else if (result is ApiResult.Success) {
                    state.copy(
                        salesReport = Load.Success(result.value),
                        isSalesReportRefreshing = false,
                        salesReportRefreshError = null,
                        today = result.value.today,
                        todayEpochMillis = result.value.todayEpochMillis,
                        customFrom = state.customFrom.ifBlank { result.value.today },
                        customTo = state.customTo.ifBlank { result.value.today },
                    )
                } else {
                    if (keepCurrent && state.salesReport is Load.Success) {
                        state.copy(
                            isSalesReportRefreshing = false,
                            salesReportRefreshError = result.errorMessage(),
                        )
                    } else {
                        state.copy(
                            salesReport = result.toLoad(),
                            isSalesReportRefreshing = false,
                        )
                    }
                }
            }
        }
    }
}

// ---- Orders board ----

enum class OrderTab(val title: String, val statuses: Set<OrderStatus>) {
    INCOMING("Incoming", setOf(OrderStatus.PLACED)),
    PREPARING("Preparing", setOf(OrderStatus.ACCEPTED, OrderStatus.PREPARING)),
    READY("Ready", setOf(OrderStatus.READY_FOR_PICKUP)),
    DONE("Done", setOf(OrderStatus.COMPLETED, OrderStatus.REJECTED, OrderStatus.CANCELLED)),
}

fun OwnerDashboardDto.orderCount(tab: OrderTab): Int = when (tab) {
    OrderTab.INCOMING -> placed
    OrderTab.PREPARING -> accepted + preparing
    OrderTab.READY -> readyForPickup
    OrderTab.DONE -> 0
}

val OwnerDashboardDto.actionableOrderCount: Int
    get() = placed + accepted + preparing + readyForPickup

/** The single forward action available to the owner after acceptance. */
fun OrderStatus.nextStep(): Pair<OrderStatus, String>? = when (this) {
    OrderStatus.ACCEPTED -> OrderStatus.PREPARING to "Start preparing"
    OrderStatus.PREPARING -> OrderStatus.READY_FOR_PICKUP to "Mark ready"
    OrderStatus.READY_FOR_PICKUP -> OrderStatus.COMPLETED to "Handed over"
    else -> null
}

data class OwnerOrdersState(
    val tab: OrderTab = OrderTab.INCOMING,
    val orders: Load<List<OrderDto>> = Load.Loading,
    val page: Int = 1,
    val pageSize: Int = 50,
    val total: Int = 0,
    val isPageLoading: Boolean = false,
    val busy: Set<Long> = emptySet(),
    val message: String? = null,
) {
    val pageCount: Int
        get() = if (total <= 0) 1 else (total - 1) / pageSize.coerceAtLeast(1) + 1
}

sealed interface OwnerOrdersIntent {
    data class SelectTab(val tab: OrderTab) : OwnerOrdersIntent
    data class SelectPage(val page: Int) : OwnerOrdersIntent
    data object Refresh : OwnerOrdersIntent
    data class Accept(val orderId: Long) : OwnerOrdersIntent
    data class Reject(val orderId: Long) : OwnerOrdersIntent
    data class Advance(val order: OrderDto) : OwnerOrdersIntent
    data object DismissMessage : OwnerOrdersIntent
}

class OwnerOrdersViewModel(
    private val hotelId: Long,
    private val repo: OwnerRepository,
    private val eventBus: LiveEventBus,
) : ViewModel() {
    private val _state = MutableStateFlow(OwnerOrdersState())
    val state: StateFlow<OwnerOrdersState> = _state.asStateFlow()
    private var ordersRequestId = 0
    private var ordersRequestJob: Job? = null
    private var requestedTab: OrderTab? = null
    private var requestedPage: Int? = null

    init {
        refresh()
        eventBus.events
            .onEach { event ->
                if (event.type == "ORDER_UPDATED") {
                    refresh()
                }
            }
            .launchIn(viewModelScope)
    }

    fun onIntent(intent: OwnerOrdersIntent) {
        when (intent) {
            is OwnerOrdersIntent.SelectTab -> {
                if (_state.value.tab == intent.tab) {
                    refresh()
                } else {
                    _state.update {
                        it.copy(
                            tab = intent.tab,
                            orders = Load.Loading,
                            page = 1,
                            total = 0,
                            isPageLoading = false,
                            message = null,
                        )
                    }
                    loadPage(1)
                }
            }
            is OwnerOrdersIntent.SelectPage -> {
                if (_state.value.tab == OrderTab.DONE) loadPage(intent.page)
            }
            OwnerOrdersIntent.Refresh -> refresh()
            is OwnerOrdersIntent.Accept -> act(intent.orderId) { repo.accept(intent.orderId) }
            is OwnerOrdersIntent.Reject -> act(intent.orderId) { repo.reject(intent.orderId) }
            is OwnerOrdersIntent.Advance -> {
                val next = intent.order.status.nextStep()?.first ?: return
                act(intent.order.id) { repo.updateStatus(intent.order.id, next) }
            }
            OwnerOrdersIntent.DismissMessage -> _state.update { it.copy(message = null) }
        }
    }

    private fun refresh() {
        val current = _state.value
        if (!current.isPageLoading) loadPage(current.page)
    }

    private fun loadPage(page: Int) {
        val current = _state.value
        if (page !in 1..current.pageCount) return
        val tab = current.tab
        if (current.isPageLoading && requestedTab == tab && requestedPage == page) return

        val requestId = ++ordersRequestId
        ordersRequestJob?.cancel()
        requestedTab = tab
        requestedPage = page
        _state.update {
            it.copy(
                isPageLoading = true,
                message = null,
                orders = if (it.orders is Load.Success) it.orders else Load.Loading,
            )
        }
        ordersRequestJob = viewModelScope.launch {
            val result = repo.orders(hotelId, tab.statuses, page)
            _state.update { state ->
                if (requestId != ordersRequestId || state.tab != tab) {
                    state
                } else if (result is ApiResult.Success) {
                    state.copy(
                        orders = Load.Success(result.value.items),
                        page = result.value.page,
                        pageSize = result.value.pageSize,
                        total = result.value.total,
                        isPageLoading = false,
                    )
                } else if (state.orders is Load.Success) {
                    state.copy(isPageLoading = false, message = result.errorMessage())
                } else {
                    state.copy(
                        orders = Load.Error(result.errorMessage()),
                        isPageLoading = false,
                    )
                }
            }
            if (requestId == ordersRequestId) {
                requestedTab = null
                requestedPage = null
            }
        }
    }

    private fun act(orderId: Long, call: suspend () -> ApiResult<OrderDto>) {
        if (orderId in _state.value.busy) return
        _state.update { it.copy(busy = it.busy + orderId, message = null) }
        viewModelScope.launch {
            val r = call()
            _state.update {
                it.copy(busy = it.busy - orderId, message = if (r is ApiResult.Success) null else r.errorMessage())
            }
            refresh() // also resyncs after a conflict (e.g. the order already moved on)
        }
    }
}

// ---- Menu ----

data class OwnerMenuState(
    val menu: Load<MenuResponse> = Load.Loading,
    val busy: Set<Long> = emptySet(),
    val saving: Boolean = false,
    val message: String? = null,
)

sealed interface OwnerMenuIntent {
    data object Refresh : OwnerMenuIntent
    data object DismissMessage : OwnerMenuIntent
    data class AddCategory(val name: String, val onAdded: (Long) -> Unit = {}) : OwnerMenuIntent
    data class ToggleAvailability(val item: FoodItemDto) : OwnerMenuIntent
    data class UpdateStockQuantity(val item: FoodItemDto, val newQuantity: Int?) : OwnerMenuIntent
    data class Save(
        val itemId: Long?,
        val name: String,
        val description: String,
        val price: String,
        val categoryId: Long?,
        val available: Boolean,
        val quantityAvailable: Int?,
        val onSaved: () -> Unit,
    ) : OwnerMenuIntent
    data class Delete(val itemId: Long) : OwnerMenuIntent
}

class OwnerMenuViewModel(
    private val hotelId: Long,
    private val repo: OwnerRepository,
    private val eventBus: LiveEventBus,
    uploader: ImageKitUploadRepository,
) : ViewModel() {
    val image = OwnerImageEditor(uploader, viewModelScope, ImageUploadFolder.MENU_ITEM)
    private val _state = MutableStateFlow(OwnerMenuState())
    val state: StateFlow<OwnerMenuState> = _state.asStateFlow()

    init {
        refresh()
        eventBus.events
            .onEach { event ->
                if ((event.type == "MENU_UPDATED" || event.type == "ORDER_UPDATED") && (event.id == null || event.id == hotelId)) {
                    refresh()
                }
            }
            .launchIn(viewModelScope)
    }

    fun onIntent(intent: OwnerMenuIntent) {
        when (intent) {
            OwnerMenuIntent.Refresh -> refresh()
            OwnerMenuIntent.DismissMessage -> dismissMessage()
            is OwnerMenuIntent.AddCategory -> addCategory(intent.name, intent.onAdded)
            is OwnerMenuIntent.ToggleAvailability -> toggleAvailability(intent.item)
            is OwnerMenuIntent.UpdateStockQuantity -> updateStockQuantity(intent.item, intent.newQuantity)
            is OwnerMenuIntent.Save -> save(intent.itemId, intent.name, intent.description, intent.price, intent.categoryId, intent.available, intent.quantityAvailable, intent.onSaved)
            is OwnerMenuIntent.Delete -> delete(intent.itemId)
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            val r = repo.menu(hotelId)
            _state.update { if (r is ApiResult.Success || it.menu !is Load.Success) it.copy(menu = r.toLoad()) else it }
        }
    }

    private fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun addCategory(name: String, onAdded: (Long) -> Unit = {}) {
        validateCategoryName(name)?.let { return _state.update { s -> s.copy(message = it) } }
        if (_state.value.saving) return
        _state.update { it.copy(saving = true, message = null) }
        viewModelScope.launch {
            val r = repo.createCategory(hotelId, name.trim())
            _state.update { it.copy(saving = false, message = if (r is ApiResult.Success) null else r.errorMessage()) }
            if (r is ApiResult.Success) {
                refresh()
                onAdded(r.value.id)
            }
        }
    }

    private fun toggleAvailability(item: FoodItemDto) {
        if (item.id in _state.value.busy) return
        _state.update { it.copy(busy = it.busy + item.id, message = null) }
        viewModelScope.launch {
            val r = repo.setItemAvailability(hotelId, item.id, available = !item.available)
            _state.update { s ->
                val menu = (s.menu as? Load.Success)?.data
                s.copy(
                    busy = s.busy - item.id,
                    menu = if (r is ApiResult.Success && menu != null) Load.Success(menu.copy(items = menu.items.map { if (it.id == item.id) r.value else it })) else s.menu,
                    message = if (r is ApiResult.Success) null else r.errorMessage(),
                )
            }
        }
    }

    private fun updateStockQuantity(item: FoodItemDto, newQuantity: Int?) {
        if (item.id in _state.value.busy) return
        val target = newQuantity?.coerceAtLeast(0)
        val clearQuantity = target == null
        val available = if (target != null) target > 0 else true
        _state.update { it.copy(busy = it.busy + item.id, message = null) }
        viewModelScope.launch {
            val r = repo.setItemAvailability(
                hotelId,
                item.id,
                available = available,
                quantityAvailable = target,
                clearQuantity = clearQuantity,
            )
            _state.update { s ->
                val menu = (s.menu as? Load.Success)?.data
                s.copy(
                    busy = s.busy - item.id,
                    menu = if (r is ApiResult.Success && menu != null) Load.Success(menu.copy(items = menu.items.map { if (it.id == item.id) r.value else it })) else s.menu,
                    message = if (r is ApiResult.Success) null else r.errorMessage(),
                )
            }
        }
    }

    /** [itemId] null creates a new item. [onSaved] runs only on success so the editor can close. */
    private fun save(itemId: Long?, name: String, description: String, price: String, categoryId: Long?, available: Boolean, quantityAvailable: Int?, onSaved: () -> Unit) {
        if (_state.value.saving) return
        (validateItemName(name) ?: validatePrice(price))?.let { return _state.update { s -> s.copy(message = it) } }
        _state.update { it.copy(saving = true, message = null) }
        viewModelScope.launch {
            val r = when (val imageUrl = image.resolveUrl()) {
                is ApiResult.Success -> {
                    val request = FoodItemRequest(name.trim(), description.trim().ifEmpty { null }, price.trim(), categoryId, available, quantityAvailable, imageUrl = imageUrl.value)
                    if (itemId == null) repo.createItem(hotelId, request) else repo.updateItem(hotelId, itemId, request)
                }
                is ApiResult.Rejected -> imageUrl
                is ApiResult.NetworkError -> imageUrl
            }
            _state.update { it.copy(saving = false, message = if (r is ApiResult.Success) null else r.errorMessage()) }
            if (r is ApiResult.Success) {
                refresh()
                onSaved()
            }
        }
    }

    private fun delete(itemId: Long) {
        if (itemId in _state.value.busy) return
        _state.update { it.copy(busy = it.busy + itemId, message = null) }
        viewModelScope.launch {
            val r = repo.deleteItem(hotelId, itemId)
            _state.update { it.copy(busy = it.busy - itemId, message = if (r is ApiResult.Success) null else r.errorMessage()) }
            if (r is ApiResult.Success) refresh()
        }
    }
}
