package dev.livin.nammaoorufood.owner.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.livin.nammaoorufood.auth.SessionManager
import dev.livin.nammaoorufood.customer.data.Load
import dev.livin.nammaoorufood.customer.ui.*
import dev.livin.nammaoorufood.network.CategoryDto
import dev.livin.nammaoorufood.network.FoodItemDto
import dev.livin.nammaoorufood.network.HotelDto
import dev.livin.nammaoorufood.ui.ThemeModePicker
import kotlinx.coroutines.launch

@Composable
fun OwnerMenuScreen(vm: OwnerMenuViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<FoodItemDto?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<FoodItemDto?>(null) }

    if (creating || editing != null) {
        ItemEditor(editing, state, vm, onClose = { creating = false; editing = null })
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            ScreenTitle("Menu", modifier = Modifier.weight(1f))
            Button(onClick = { vm.onIntent(OwnerMenuIntent.DismissMessage); creating = true }, modifier = Modifier.padding(end = 12.dp).height(48.dp)) { Text("+ Add item") }
        }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
        when (val m = state.menu) {
            Load.Loading -> CenteredLoading()
            is Load.Error -> ErrorState(m.message) { vm.onIntent(OwnerMenuIntent.Refresh) }
            is Load.Success ->
                if (m.data.items.isEmpty()) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("No items yet. Add your first dish.", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = { vm.onIntent(OwnerMenuIntent.DismissMessage); creating = true }) { Text("+ Add item") }
                    }
                } else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(m.data.items, key = { it.id }) { item ->
                        val busy = item.id in state.busy
                        val stock = item.quantityAvailable

                        AppCard {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                RemoteImage(item.imageUrl, item.name, Modifier.size(64.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("₹${item.price}", style = MaterialTheme.typography.bodyLarge)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        val (icon, label) = when {
                                            stock != null && stock <= 0 -> Icons.Default.Cancel to "Out of stock (0 left)"
                                            stock != null -> Icons.Default.Inventory2 to "Stock: $stock left"
                                            item.available -> Icons.Default.CheckCircle to "Available (Unlimited)"
                                            else -> Icons.Default.Cancel to "Sold out"
                                        }
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (item.available && (stock == null || stock > 0)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                        )
                                        Text(label, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                                Switch(checked = item.available, enabled = !busy, onCheckedChange = { vm.onIntent(OwnerMenuIntent.ToggleAvailability(item)) })
                            }
                            Spacer(Modifier.height(8.dp))
                            StockControlRow(
                                item = item,
                                busy = busy,
                                onUpdateStock = { vm.onIntent(OwnerMenuIntent.UpdateStockQuantity(item, it)) },
                                onEdit = { vm.onIntent(OwnerMenuIntent.DismissMessage); editing = item },
                                onDelete = { deleting = item },
                            )
                        }
                    }
                }
        }
    }
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${item.name}?") },
            text = { Text("Past orders keep their original item names and prices.") },
            confirmButton = { TextButton(onClick = { vm.onIntent(OwnerMenuIntent.Delete(item.id)); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ItemEditor(item: FoodItemDto?, state: OwnerMenuState, vm: OwnerMenuViewModel, onClose: () -> Unit) {
    LaunchedEffect(item?.id) { vm.image.initialize(item?.imageUrl) }
    var name by remember { mutableStateOf(item?.name.orEmpty()) }
    var description by remember { mutableStateOf(item?.description.orEmpty()) }
    var price by remember { mutableStateOf(item?.price.orEmpty()) }
    var quantityAvailableStr by remember { mutableStateOf(item?.quantityAvailable?.toString().orEmpty()) }
    var trackInventory by remember(item?.id) { mutableStateOf(item?.quantityAvailable != null) }
    var available by remember { mutableStateOf(item?.available ?: true) }
    var categoryId by remember { mutableStateOf(item?.categoryId) }
    var newCategory by remember { mutableStateOf("") }
    val categories = (state.menu as? Load.Success)?.data?.categories.orEmpty()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle(if (item == null) "Add item" else "Edit item", onBack = if (state.saving) null else onClose)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                name, { name = it }, label = { Text("Item name") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                description, { description = it }, label = { Text("Description (optional)") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OwnerImageControls(vm.image, enabled = !state.saving)
            OutlinedTextField(
                price, { price = it }, label = { Text("Price (₹)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(trackInventory, {
                    trackInventory = it
                    if (!it) quantityAvailableStr = ""
                    else if (quantityAvailableStr.isEmpty()) quantityAvailableStr = "20"
                })
                Spacer(Modifier.width(12.dp))
                Text("Track inventory quantity")
            }
            if (trackInventory) {
                OutlinedTextField(
                    quantityAvailableStr, { quantityAvailableStr = it.filter { c -> c.isDigit() } },
                    label = { Text("Stock quantity (e.g. 50)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Owner can adjust quantity anytime using +, -, or direct input") },
                )
            }
            CategoryPicker(categories, categoryId) { categoryId = it }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    newCategory, { newCategory = it }, label = { Text("New category") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    enabled = !state.saving,
                    onClick = { vm.onIntent(OwnerMenuIntent.AddCategory(newCategory) { id -> categoryId = id; newCategory = "" }) },
                ) { Text("Add") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(available, { available = it })
                Spacer(Modifier.width(12.dp))
                Text("Available for ordering")
            }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                enabled = !state.saving,
                onClick = {
                    val targetQty = if (trackInventory) quantityAvailableStr.trim().toIntOrNull() else null
                    vm.onIntent(OwnerMenuIntent.Save(item?.id, name, description, price, categoryId, available, targetQty, onClose))
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (state.saving) "Saving…" else "Save") }
        }
    }
}

@Composable
private fun StockControlRow(
    item: FoodItemDto,
    busy: Boolean,
    onUpdateStock: (Int?) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val stock = item.quantityAvailable
    var editingDirectly by remember(stock) { mutableStateOf(false) }
    var inputText by remember(stock) { mutableStateOf(stock?.toString().orEmpty()) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Stock:", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            OutlinedButton(
                onClick = { onUpdateStock(((stock ?: 1) - 1).coerceAtLeast(0)) },
                enabled = !busy && stock != null && stock > 0,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) { Text("-", style = MaterialTheme.typography.titleMedium) }

            if (editingDirectly) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it.filter { c -> c.isDigit() } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.width(72.dp),
                )
                IconButton(
                    onClick = {
                        onUpdateStock(inputText.toIntOrNull())
                        editingDirectly = false
                    },
                    enabled = !busy,
                    modifier = Modifier.size(48.dp),
                ) { Icon(Icons.Default.Check, contentDescription = "Apply stock quantity") }
            } else {
                OutlinedButton(
                    onClick = {
                        if (!busy) {
                            inputText = stock?.toString().orEmpty()
                            editingDirectly = true
                        }
                    },
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                    modifier = Modifier.widthIn(min = 60.dp),
                ) {
                    Text(
                        text = stock?.toString() ?: "∞",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            OutlinedButton(
                onClick = { onUpdateStock((stock ?: 0) + 1) },
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) { Text("+", style = MaterialTheme.typography.titleMedium) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (stock != null) {
                TextButton(
                    onClick = { onUpdateStock(0) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) {
                    Text("Set 0", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(
                    onClick = { onUpdateStock(null) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) {
                    Text("Unlimited", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            } else {
                TextButton(
                    onClick = { onUpdateStock(20) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) {
                    Text("+20", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(
                    onClick = { onUpdateStock(50) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                ) {
                    Text("+50", style = MaterialTheme.typography.labelSmall)
                }
            }
            OutlinedButton(
                onClick = onEdit,
                modifier = Modifier.weight(1f).height(40.dp),
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
            ) { Text("Edit", style = MaterialTheme.typography.labelMedium) }
            OutlinedButton(
                onClick = onDelete,
                enabled = !busy,
                modifier = Modifier.weight(1f).height(40.dp),
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
            ) { Text("Delete", style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
fun HotelFormScreen(
    hotel: HotelDto?,
    saving: Boolean,
    message: String?,
    vm: OwnerHotelViewModel,
    session: SessionManager,
    modifier: Modifier,
) {
    LaunchedEffect(hotel?.id) { vm.image.initialize(hotel?.imageUrl) }
    var name by remember(hotel?.id) { mutableStateOf(hotel?.name.orEmpty()) }
    var description by remember(hotel?.id) { mutableStateOf(hotel?.description.orEmpty()) }
    var address by remember(hotel?.id) { mutableStateOf(hotel?.address.orEmpty()) }
    var phone by remember(hotel?.id) { mutableStateOf(hotel?.phone.orEmpty()) }
    var rows by remember(hotel?.id, hotel?.operatingHours) { mutableStateOf(hoursRowsOf(hotel?.operatingHours.orEmpty())) }
    var screen by remember(hotel?.id) { mutableStateOf(HotelManagementScreen.HOME) }
    val scope = rememberCoroutineScope()
    var loggingOut by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }

    val requestLogout = { confirmLogout = true }
    val logout: () -> Unit = {
        confirmLogout = false
        loggingOut = true
        scope.launch { session.logout() }
    }
    val navigateTo: (HotelManagementScreen) -> Unit = { destination ->
        vm.onIntent(OwnerHotelIntent.DismissMessage)
        screen = destination
    }

    when {
        hotel == null -> HotelDetailsEditor(
            hotel = null,
            saving = saving,
            message = message,
            vm = vm,
            name = name,
            onNameChange = { name = it },
            description = description,
            onDescriptionChange = { description = it },
            address = address,
            onAddressChange = { address = it },
            phone = phone,
            onPhoneChange = { phone = it },
            onSave = { vm.onIntent(OwnerHotelIntent.CreateHotel(name, description, address, phone)) },
            onLogout = requestLogout,
            loggingOut = loggingOut,
            modifier = modifier,
        )
        else -> when (screen) {
            HotelManagementScreen.HOME -> HotelManagementHome(
                hotel = hotel,
                saving = saving,
                message = message,
                loggingOut = loggingOut,
                onAcceptingChange = { vm.onIntent(OwnerHotelIntent.SetAccepting(hotel.id, it)) },
                onDetails = { navigateTo(HotelManagementScreen.DETAILS) },
                onHours = { navigateTo(HotelManagementScreen.HOURS) },
                onLogout = requestLogout,
                modifier = modifier,
            )
            HotelManagementScreen.DETAILS -> HotelDetailsEditor(
                hotel = hotel,
                saving = saving,
                message = message,
                vm = vm,
                name = name,
                onNameChange = { name = it },
                description = description,
                onDescriptionChange = { description = it },
                address = address,
                onAddressChange = { address = it },
                phone = phone,
                onPhoneChange = { phone = it },
                onSave = { vm.onIntent(OwnerHotelIntent.UpdateHotel(hotel.id, name, description, address, phone)) },
                onBack = { navigateTo(HotelManagementScreen.HOME) },
                modifier = modifier,
            )
            HotelManagementScreen.HOURS -> HotelHoursEditor(
                rows = rows,
                onRowsChange = { rows = it },
                saving = saving,
                message = message,
                onSave = { vm.onIntent(OwnerHotelIntent.SetHours(hotel.id, rows)) },
                onBack = { navigateTo(HotelManagementScreen.HOME) },
                modifier = modifier,
            )
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Log out?") },
            text = { Text("You will need to sign in again to manage your hotel.") },
            confirmButton = {
                TextButton(onClick = logout, enabled = !loggingOut) { Text("Log out") }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("Cancel") }
            },
        )
    }
}

private enum class HotelManagementScreen {
    HOME,
    DETAILS,
    HOURS,
}

@Composable
private fun HotelManagementHome(
    hotel: HotelDto,
    saving: Boolean,
    message: String?,
    loggingOut: Boolean,
    onAcceptingChange: (Boolean) -> Unit,
    onDetails: () -> Unit,
    onHours: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxSize()) {
        ScreenTitle("Hotel")
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Manage your hotel settings")
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Accepting orders", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (hotel.isOpen) "Open now" else "Not open to customers right now",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Switch(hotel.acceptingOrders, onAcceptingChange, enabled = !saving)
                }
                message?.let { HotelFormMessage(it) }
            }
            HotelSectionCard(
                title = "Hotel details",
                description = hotel.name,
                onClick = onDetails,
            )
            HotelSectionCard(
                title = "Operating hours",
                description = "Set opening and closing times for each day.",
                onClick = onHours,
            )
            AppCard { ThemeModePicker() }
            OutlinedButton(
                enabled = !loggingOut,
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (loggingOut) "Logging out…" else "Log out") }
        }
    }
}

@Composable
private fun HotelSectionCard(title: String, description: String, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(description, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun HotelDetailsEditor(
    hotel: HotelDto?,
    saving: Boolean,
    message: String?,
    vm: OwnerHotelViewModel,
    name: String,
    onNameChange: (String) -> Unit,
    description: String,
    onDescriptionChange: (String) -> Unit,
    address: String,
    onAddressChange: (String) -> Unit,
    phone: String,
    onPhoneChange: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier,
    onBack: (() -> Unit)? = null,
    onLogout: (() -> Unit)? = null,
    loggingOut: Boolean = false,
) {
    Column(modifier.fillMaxSize()) {
        ScreenTitle(if (hotel == null) "Set up your hotel" else "Hotel details", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (hotel == null) Text("Add your hotel details. An admin must approve it before customers can order.")
            OutlinedTextField(
                name, onNameChange, label = { Text("Hotel name") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                description, onDescriptionChange, label = { Text("Description (optional)") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OwnerImageControls(vm.image, enabled = !saving)
            OutlinedTextField(
                address, onAddressChange, label = { Text("Address") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                phone,
                onPhoneChange,
                label = { Text("Phone (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = onSave, enabled = !saving, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (saving) "Saving…" else if (hotel == null) "Create hotel" else "Save details")
            }
            message?.let { HotelFormMessage(it) }
            onLogout?.let {
                OutlinedButton(
                    enabled = !loggingOut,
                    onClick = it,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(if (loggingOut) "Logging out…" else "Log out") }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun HotelHoursEditor(
    rows: List<HoursRow>,
    onRowsChange: (List<HoursRow>) -> Unit,
    saving: Boolean,
    message: String?,
    onSave: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    var pickerTarget by remember { mutableStateOf<HotelTimePickerTarget?>(null) }

    Column(modifier.fillMaxSize()) {
        ScreenTitle("Operating hours", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Choose 24-hour times. Leave both blank for a closed day.", style = MaterialTheme.typography.bodyMedium)
            rows.forEachIndexed { i, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(DAY_NAMES[i].take(3), Modifier.width(40.dp))
                    OutlinedButton(
                        onClick = { pickerTarget = HotelTimePickerTarget(i, HotelTimeField.OPEN) },
                        enabled = !saving,
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text("Opens", style = MaterialTheme.typography.labelSmall)
                            Text(row.opens.ifBlank { "Select time" }, maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = { pickerTarget = HotelTimePickerTarget(i, HotelTimeField.CLOSE) },
                        enabled = !saving,
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text("Closes", style = MaterialTheme.typography.labelSmall)
                            Text(row.closes.ifBlank { "Select time" }, maxLines = 1)
                        }
                    }
                }
            }
            Button(onClick = onSave, enabled = !saving, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (saving) "Saving…" else "Save hours")
            }
            message?.let { HotelFormMessage(it) }
        }
    }

    pickerTarget?.let { target ->
        val row = rows[target.index]
        val currentTime = if (target.field == HotelTimeField.OPEN) row.opens else row.closes
        val (initialHour, initialMinute) = parseHotelTime(currentTime)
        key(target) {
            val pickerState = rememberTimePickerState(
                initialHour = initialHour,
                initialMinute = initialMinute,
                is24Hour = true,
            )
            HotelTimePickerDialog(
                title = if (target.field == HotelTimeField.OPEN) "Opening time" else "Closing time",
                currentTime = currentTime,
                pickerState = pickerState,
                onSet = {
                    val time = "${pickerState.hour.toString().padStart(2, '0')}:${pickerState.minute.toString().padStart(2, '0')}"
                    updateHotelTime(rows, target, time, onRowsChange)
                    pickerTarget = null
                },
                onClear = {
                    updateHotelTime(rows, target, "", onRowsChange)
                    pickerTarget = null
                },
                onDismiss = { pickerTarget = null },
            )
        }
    }
}

private enum class HotelTimeField { OPEN, CLOSE }

private data class HotelTimePickerTarget(val index: Int, val field: HotelTimeField)

private fun updateHotelTime(
    rows: List<HoursRow>,
    target: HotelTimePickerTarget,
    value: String,
    onRowsChange: (List<HoursRow>) -> Unit,
) {
    val updated = rows.toMutableList()
    val row = updated[target.index]
    updated[target.index] = when (target.field) {
        HotelTimeField.OPEN -> row.copy(opens = value)
        HotelTimeField.CLOSE -> row.copy(closes = value)
    }
    onRowsChange(updated)
}

private fun parseHotelTime(value: String): Pair<Int, Int> {
    val parts = value.split(':')
    val hour = parts.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0..23 } ?: 0
    val minute = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..59 } ?: 0
    return hour to minute
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HotelTimePickerDialog(
    title: String,
    currentTime: String,
    pickerState: TimePickerState,
    onSet: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                TimePicker(state = pickerState)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (currentTime.isNotBlank()) {
                        TextButton(onClick = onClear) { Text("Clear") }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = onSet) { Text("Set") }
                }
            }
        }
    }
}

@Composable
private fun HotelFormMessage(message: String) {
    Text(message, color = if (message == "Saved") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryPicker(categories: List<CategoryDto>, selected: Long?, onSelect: (Long?) -> Unit) {
    Text("Category", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected == null, { onSelect(null) }, label = { Text("None") })
        categories.forEach { c -> FilterChip(selected == c.id, { onSelect(c.id) }, label = { Text(c.name) }) }
    }
}
