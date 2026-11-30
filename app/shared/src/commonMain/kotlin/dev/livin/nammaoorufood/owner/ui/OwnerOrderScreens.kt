package dev.livin.nammaoorufood.owner.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.livin.nammaoorufood.customer.data.Load
import dev.livin.nammaoorufood.customer.ui.*
import dev.livin.nammaoorufood.network.OwnerBestSellingItemDto
import dev.livin.nammaoorufood.network.OwnerDailySalesDto
import dev.livin.nammaoorufood.network.OrderDto
import dev.livin.nammaoorufood.network.OrderStatus
import dev.livin.nammaoorufood.network.OwnerDashboardDto
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.coroutines.delay
import kotlin.time.Instant

internal const val OWNER_POLL_MS = 5_000L

@Composable
fun DashboardScreen(vm: OwnerDashboardViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(OWNER_POLL_MS)
                vm.onIntent(OwnerDashboardIntent.RefreshDashboard)
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle("Dashboard", modifier = Modifier.weight(1f))
            IconButton(
                onClick = { vm.onIntent(OwnerDashboardIntent.Refresh) },
                modifier = Modifier.padding(end = 8.dp),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh dashboard")
            }
        }
        when (val d = state.dashboard) {
            Load.Loading -> CenteredLoading()
            is Load.Error -> ErrorState(d.message) { vm.onIntent(OwnerDashboardIntent.Refresh) }
            is Load.Success -> DashboardContent(d.data, state, vm)
        }
    }
}

@Composable
private fun DashboardContent(d: OwnerDashboardDto, state: OwnerDashboardState, vm: OwnerDashboardViewModel) {
    val report = (state.salesReport as? Load.Success)?.data
    val maxDailySales = report?.dailySales
        ?.mapNotNull { it.sales.toDoubleOrNull() }
        ?.maxOrNull()
        ?.takeIf { it > 0.0 } ?: 1.0
    Column(Modifier.fillMaxSize()) {
        OrderStatusSummary(d)
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SalesReportFilters(state, vm) }
            when (val sales = state.salesReport) {
                Load.Loading -> item {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is Load.Error -> item {
                    AppCard {
                        Text(sales.message, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { vm.onIntent(OwnerDashboardIntent.Refresh) }) { Text("Retry") }
                    }
                }
                is Load.Success -> {
                    item {
                        AppCard {
                            Text("Total sales (${sales.data.from} to ${sales.data.to})", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "₹${sales.data.totalSales}",
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MetricCard("Completed orders", sales.data.completedOrderCount.toString(), Modifier.weight(1f))
                            MetricCard("Average order value", "₹${sales.data.averageOrderValue}", Modifier.weight(1f))
                        }
                    }
                    item { SalesReportPdfShareButton(sales.data) }
                    item { Text("Daily sales trend", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                    items(sales.data.dailySales, key = { "sales-${it.date}" }) { day ->
                        DailySalesRow(day, maxDailySales)
                    }
                    item { Text("Best-selling items (by quantity)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                    if (sales.data.bestSellingItems.isEmpty()) {
                        item { EmptyState("No completed sales in this period") }
                    } else {
                        items(sales.data.bestSellingItems, key = { "item-${it.name}" }) { item ->
                            BestSellingItemCard(item)
                        }
                    }
                }
            }
            if (state.salesPeriod != OwnerSalesPeriod.TODAY || state.salesReport is Load.Error) {
                item {
                    AppCard {
                        Text("Today's sales", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "₹${d.todaySales}",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderStatusSummary(d: OwnerDashboardDto) {
    AppCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("Order status", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrderStatusMetric("Incoming", d.placed, Modifier.weight(1f))
            OrderStatusMetric("Preparing", d.accepted + d.preparing, Modifier.weight(1f))
            OrderStatusMetric("Ready", d.readyForPickup, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrderStatusMetric("Completed today", d.completedToday, Modifier.weight(1f))
            OrderStatusMetric("Rejected today", d.rejectedToday, Modifier.weight(1f))
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun OrderStatusMetric(label: String, value: Int, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SalesReportFilters(state: OwnerDashboardState, vm: OwnerDashboardViewModel) {
    var pickerField by remember { mutableStateOf<CustomDateField?>(null) }
    val todayEpochMillis = state.todayEpochMillis

    AppCard {
        Text("Sales analytics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        PrimaryScrollableTabRow(selectedTabIndex = state.salesPeriod.ordinal, edgePadding = 0.dp) {
            OwnerSalesPeriod.entries.forEach { period ->
                Tab(
                    selected = state.salesPeriod == period,
                    onClick = { vm.onIntent(OwnerDashboardIntent.SelectSalesPeriod(period)) },
                    text = { Text(period.title) },
                )
            }
        }
        if (state.salesPeriod == OwnerSalesPeriod.CUSTOM) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { pickerField = CustomDateField.FROM },
                    enabled = todayEpochMillis != null,
                    modifier = Modifier.weight(1f),
                ) { Text("From\n${state.customFrom.ifBlank { "Choose date" }}", textAlign = TextAlign.Center) }
                OutlinedButton(
                    onClick = { pickerField = CustomDateField.TO },
                    enabled = todayEpochMillis != null,
                    modifier = Modifier.weight(1f),
                ) { Text("To\n${state.customTo.ifBlank { "Choose date" }}", textAlign = TextAlign.Center) }
            }
            Button(
                onClick = { vm.onIntent(OwnerDashboardIntent.ApplyCustomSalesRange) },
                enabled = state.customFrom.isNotBlank() && state.customTo.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Apply date range") }
            state.customRangeError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (state.isSalesReportRefreshing) {
            LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp))
        } else {
            Spacer(Modifier.height(4.dp))
        }
        state.salesReportRefreshError?.let {
            Text("Report update failed: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }

    val field = pickerField
    if (field != null && todayEpochMillis != null) {
        val selectedDate = if (field == CustomDateField.FROM) state.customFrom else state.customTo
        val initialDateMillis = if (selectedDate.isBlank()) {
            todayEpochMillis
        } else {
            LocalDate.parse(selectedDate).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
        }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialDateMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= todayEpochMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickerField = null },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { selectedMillis ->
                        val date = Instant.fromEpochMilliseconds(selectedMillis).toLocalDateTime(TimeZone.UTC).date.toString()
                        vm.onIntent(
                            if (field == CustomDateField.FROM) {
                                OwnerDashboardIntent.SetCustomSalesRange(from = date)
                            } else {
                                OwnerDashboardIntent.SetCustomSalesRange(to = date)
                            },
                        )
                    }
                    pickerField = null
                }) { Text("Select") }
            },
            dismissButton = { TextButton(onClick = { pickerField = null }) { Text("Cancel") } },
        ) {
            DatePicker(state = pickerState, showModeToggle = false)
        }
    }
}

private enum class CustomDateField { FROM, TO }

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier) {
    AppCard(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DailySalesRow(day: OwnerDailySalesDto, maxSales: Double) {
    val fraction = ((day.sales.toDoubleOrNull() ?: 0.0) / maxSales).coerceIn(0.0, 1.0).toFloat()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(day.date, modifier = Modifier.width(88.dp), style = MaterialTheme.typography.bodySmall)
        Box(
            Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(MaterialTheme.colorScheme.primary))
        }
        Text("₹${day.sales}", modifier = Modifier.widthIn(min = 72.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun BestSellingItemCard(item: OwnerBestSellingItemDto) {
    AppCard {
        Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text("${item.quantitySold} sold · ₹${item.sales}", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun OrdersBoardScreen(vm: OwnerOrdersViewModel, tabCounts: Map<OrderTab, Int>, dashboardVm: OwnerDashboardViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, dashboardVm, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(OWNER_POLL_MS)
                vm.onIntent(OwnerOrdersIntent.Refresh)
                dashboardVm.onIntent(OwnerDashboardIntent.RefreshDashboard)
            }
        }
    }
    var confirmReject by remember { mutableStateOf<OrderDto?>(null) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Orders")
        PrimaryScrollableTabRow(selectedTabIndex = state.tab.ordinal, edgePadding = 8.dp) {
            OrderTab.entries.forEach { t ->
                val count = tabCounts[t] ?: 0
                Tab(
                    selected = state.tab == t,
                    onClick = { vm.onIntent(OwnerOrdersIntent.SelectTab(t)) },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(t.title)
                            if (count > 0) {
                                Badge {
                                    Text(if (count > 9) "9+" else count.toString(), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    },
                )
            }
        }
        state.message?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
        }
        when (val o = state.orders) {
            Load.Loading -> CenteredLoading()
            is Load.Error -> ErrorState(o.message) { vm.onIntent(OwnerOrdersIntent.Refresh) }
            is Load.Success ->
                if (o.data.isEmpty()) EmptyState("No ${state.tab.title.lowercase()} orders")
                else {
                    val listState = rememberLazyListState()
                    LaunchedEffect(state.tab, state.page) { listState.scrollToItem(0) }
                    Column(Modifier.fillMaxSize()) {
                        LazyColumn(
                            Modifier.weight(1f),
                            state = listState,
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(o.data, key = { it.id }) { order ->
                                OwnerOrderCard(order, order.id in state.busy,
                                    onAccept = { vm.onIntent(OwnerOrdersIntent.Accept(order.id)) },
                                    onReject = { confirmReject = order },
                                    onAdvance = { vm.onIntent(OwnerOrdersIntent.Advance(order)) })
                            }
                        }
                        if (state.tab == OrderTab.DONE && state.pageCount > 1) {
                            if (state.isPageLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = { vm.onIntent(OwnerOrdersIntent.SelectPage(state.page - 1)) },
                                    enabled = state.page > 1 && !state.isPageLoading,
                                ) { Text("Previous") }
                                Text(
                                    "Page ${state.page} of ${state.pageCount} · ${state.total} orders",
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                TextButton(
                                    onClick = { vm.onIntent(OwnerOrdersIntent.SelectPage(state.page + 1)) },
                                    enabled = state.page < state.pageCount && !state.isPageLoading,
                                ) { Text("Next") }
                            }
                        }
                    }
                }
        }
    }

    confirmReject?.let { order ->
        AlertDialog(
            onDismissRequest = { confirmReject = null },
            title = { Text("Reject order #${order.id}?") },
            text = { Text("The customer will be told the order was rejected. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { vm.onIntent(OwnerOrdersIntent.Reject(order.id)); confirmReject = null }) { Text("Reject") }
            },
            dismissButton = { TextButton(onClick = { confirmReject = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun OwnerOrderCard(order: OrderDto, busy: Boolean, onAccept: () -> Unit, onReject: () -> Unit, onAdvance: () -> Unit) {
    AppCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                "Order #${order.id}",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            )
            StatusChip(order.status)
        }
        Text(order.customerName, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        order.items.forEach { Text("${it.quantity} × ${it.name}", style = MaterialTheme.typography.bodyLarge) }
        order.note?.let { Text("Note: $it", style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(8.dp))
        Text("Total ₹${order.total}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        if (order.status == OrderStatus.PLACED) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onReject, enabled = !busy, modifier = Modifier.weight(1f).height(52.dp)) { Text("Reject") }
                Button(onClick = onAccept, enabled = !busy, modifier = Modifier.weight(1f).height(52.dp)) { Text("Accept") }
            }
        } else order.status.nextStep()?.let { (_, label) ->
            Button(onClick = onAdvance, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(label) }
        }
    }
}
