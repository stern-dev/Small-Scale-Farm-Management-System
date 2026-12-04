package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.ApprovalType
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.StockLocation
import com.example.domain.model.TransferReason
import com.example.ui.components.DropdownSelector
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FilterChipRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoTextStyle
import com.example.ui.viewmodel.FarmDataViewModel
import com.example.ui.viewmodel.FarmOperationalSnapshot

@Composable
fun InventoryScreen(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Stock Levels", "Transfers", "Movements")

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(title) },
                    modifier = Modifier.testTag("inventory_tab_$idx")
                )
            }
        }

        when (activeTab) {
            0 -> StockLevelsTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
            1 -> TransfersHistoryTab(snapshot)
            2 -> MovementsLedgerTab(snapshot)
        }
    }
}

@Composable
private fun StockLevelsTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var search by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<InventoryCategory?>(null) }
    var lowStockOnly by remember { mutableStateOf(false) }

    var showNewItem by remember { mutableStateOf(false) }
    var transferItem by remember { mutableStateOf<InventoryItem?>(null) }
    var adjustItem by remember { mutableStateOf<InventoryItem?>(null) }

    val filtered = remember(snapshot.inventory, search, selectedCategory, lowStockOnly) {
        snapshot.inventory.filter { item ->
            val catOk = selectedCategory == null || item.category == selectedCategory?.wire
            val lowOk = !lowStockOnly || item.totalQty <= item.reorderThreshold
            val searchOk = search.isBlank() ||
                item.name.contains(search, ignoreCase = true) ||
                item.sku.contains(search, ignoreCase = true)
            catOk && lowOk && searchOk
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Shared Inventory",
                subtitle = "Total valuation ${FormatUtils.formatKes(snapshot.wallets.inventoryValuationKes)}",
                actionLabel = if (capabilities.canManageInventory) "+ New SKU" else null,
                onAction = if (capabilities.canManageInventory) ({ showNewItem = true }) else null
            )
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search SKU or item name") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("inventory_search_input")
            )
        }
        item {
            FilterChipRow(
                items = listOf<InventoryCategory?>(null) + InventoryCategory.entries,
                selected = selectedCategory,
                label = { it?.label ?: "All" },
                onSelect = { selectedCategory = it }
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${filtered.size} SKU(s)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FilterChip(
                    selected = lowStockOnly,
                    onClick = { lowStockOnly = !lowStockOnly },
                    label = { Text("Low Stock (${snapshot.lowStockItems.size})") }
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Inventory2,
                    title = "No Inventory Items Found",
                    description = "Add shared SKUs for feeds, eggs, crop produce, farm inputs, or retail goods.",
                    actionLabel = if (capabilities.canManageInventory) "Add First SKU" else null,
                    onAction = if (capabilities.canManageInventory) ({ showNewItem = true }) else null
                )
            }
        } else {
            items(filtered, key = { it.id }) { item ->
                val isLow = item.totalQty <= item.reorderThreshold
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (isLow) CrimsonError.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "SKU ${item.sku} • ${InventoryCategory.fromWire(item.category).label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val originDetails = buildString {
                                    append("Origin: ")
                                    append(item.originDepartment().label)
                                    item.originLabel?.takeIf { it.isNotBlank() }?.let {
                                        append(" (")
                                        append(it)
                                        append(")")
                                    }
                                }
                                Text(
                                    originDetails,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CobaltAccent
                                )
                            }
                            if (isLow) {
                                StatusPill("LOW STOCK", CrimsonError)
                            } else {
                                StatusPill(FormatUtils.formatQty(item.totalQty, item.unit), EmeraldPrimary)
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Central: ${item.centralStoreQty}", style = MaterialTheme.typography.labelMedium)
                            Text("Poultry: ${item.poultryQty}", style = MaterialTheme.typography.labelMedium)
                            Text("Crops: ${item.cropQty}", style = MaterialTheme.typography.labelMedium)
                            Text("Retail: ${item.retailQty}", style = MaterialTheme.typography.labelMedium, color = EmeraldPrimary)
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "Avg Cost: ${FormatUtils.formatKes(item.avgUnitCostKes)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Retail: ${FormatUtils.formatKes(item.retailPriceKes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = CobaltAccent
                            )
                            Text(
                                "Val: ${FormatUtils.formatKes(item.totalQty * item.avgUnitCostKes)}",
                                style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize, fontWeight = FontWeight.Bold)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (capabilities.canTransferStock) {
                                OutlinedButton(
                                    onClick = { transferItem = item },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                ) {
                                    Text("Transfer")
                                }
                            }
                            OutlinedButton(
                                onClick = { adjustItem = item },
                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                            ) {
                                Text("Req. Adj.")
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showNewItem) {
        NewInventoryItemDialog(
            isSubmitting = isSubmitting,
            onDismiss = { showNewItem = false },
            onSubmit = { sku, name, cat, unit, loc, qty, cost, price, reorder, sourceDept, originLabel ->
                viewModel.createInventoryItem(
                    farm, member, sku, name, cat, unit, loc, qty, cost, price, reorder,
                    sourceDepartment = sourceDept,
                    originLabel = originLabel
                )
                showNewItem = false
            }
        )
    }

    transferItem?.let { item ->
        StockTransferDialog(
            item = item,
            isSubmitting = isSubmitting,
            onDismiss = { transferItem = null },
            onSubmit = { src, dst, qty, notes ->
                viewModel.transferStock(farm, member, item.id, src, dst, qty, notes)
                transferItem = null
            }
        )
    }

    adjustItem?.let { item ->
        StockAdjustmentApprovalDialog(
            item = item,
            isSubmitting = isSubmitting,
            onDismiss = { adjustItem = null },
            onSubmit = { loc, delta, reason ->
                val dept = when (loc) {
                    StockLocation.POULTRY -> Department.POULTRY
                    StockLocation.CROPS -> Department.CROPS
                    StockLocation.RETAIL_SHOP -> Department.RETAIL_SHOP
                    StockLocation.CENTRAL_STORE -> Department.GENERAL_FARM
                }
                viewModel.submitApprovalRequest(
                    farm = farm,
                    actor = member,
                    type = ApprovalType.STOCK_ADJUSTMENT,
                    dept = dept,
                    title = "Stock Adj: ${item.name} ($delta ${item.unit})",
                    details = "Location: ${loc.label}. Reason: $reason",
                    amountKes = 0.0,
                    targetItemId = item.id,
                    targetDept = loc,
                    qtyDelta = delta
                )
                adjustItem = null
            }
        )
    }
}

@Composable
private fun TransfersHistoryTab(snapshot: FarmOperationalSnapshot) {
    if (snapshot.stockTransfers.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.Default.SwapHoriz,
                title = "No Interdepartmental Transfers",
                description = "Transfer stock cleanly between Central Store, Poultry Unit, Crop Store, and Retail Shop without inflating revenue or expenses."
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Spacer(Modifier.height(6.dp)) }
            items(snapshot.stockTransfers, key = { it.id }) { t ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val reason = TransferReason.fromWire(t.transferReason)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(t.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StatusPill("Qty ${t.quantity}", CobaltAccent)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${StockLocation.fromWire(t.sourceDepartment).label} -> ${StockLocation.fromWire(t.destinationDepartment).label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(
                                reason.label,
                                if (reason == TransferReason.CROP_TO_POULTRY_FEED) AmberWarning else EmeraldPrimary
                            )
                        }
                        if (t.notes.isNotBlank()) {
                            Text(t.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun MovementsLedgerTab(snapshot: FarmOperationalSnapshot) {
    if (snapshot.stockMovements.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.Default.Inventory2,
                title = "No Stock Movements",
                description = "Every purchase, egg harvest, feed issue, crop harvest, transfer, and POS sale leaves an immutable stock movement."
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { Spacer(Modifier.height(6.dp)) }
            items(snapshot.stockMovements.take(60), key = { it.id }) { mv ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${mv.itemName} • ${mv.movementType.replace('_', ' ').uppercase()}", style = MaterialTheme.typography.labelMedium)
                            Text(
                                "${StockLocation.fromWire(mv.department).label} • ${mv.notes}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val sign = if (mv.quantityDelta >= 0) "+" else ""
                        Text(
                            "$sign${mv.quantityDelta}",
                            style = MonoTextStyle.copy(fontWeight = FontWeight.Bold),
                            color = if (mv.quantityDelta >= 0) EmeraldPrimary else CrimsonError
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun NewInventoryItemDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, InventoryCategory, String, StockLocation, Double, Double, Double, Double, Department, String?) -> Unit
) {
    var sku by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(InventoryCategory.EGGS) }
    var sourceDept by remember { mutableStateOf(InventoryCategory.EGGS.defaultSourceDepartment()) }
    var originLabel by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("trays") }
    var location by remember { mutableStateOf(StockLocation.CENTRAL_STORE) }
    var initialQty by remember { mutableStateOf("0") }
    var unitCost by remember { mutableStateOf("0") }
    var retailPrice by remember { mutableStateOf("0") }
    var reorder by remember { mutableStateOf("5") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Inventory SKU") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = sku, onValueChange = { sku = it }, label = { Text("SKU Code (e.g. EGG-TR-01)") }, singleLine = true)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Product / Supply Name") }, singleLine = true)
                DropdownSelector(
                    label = "Category",
                    options = InventoryCategory.entries,
                    selected = category,
                    itemLabel = { it.label },
                    onSelected = {
                        category = it
                        sourceDept = it.defaultSourceDepartment()
                    }
                )
                DropdownSelector("Source Department", Department.entries, sourceDept, { it.label }, { sourceDept = it })
                OutlinedTextField(value = originLabel, onValueChange = { originLabel = it }, label = { Text("Origin Label / Batch (optional)") }, singleLine = true)
                OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit (trays, kg, pcs, bags)") }, singleLine = true)
                DropdownSelector("Initial Stock Location", StockLocation.entries, location, { it.label }, { location = it })
                OutlinedTextField(
                    value = initialQty, onValueChange = { initialQty = it },
                    label = { Text("Opening Quantity") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = unitCost, onValueChange = { unitCost = it },
                    label = { Text("Unit Cost (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = retailPrice, onValueChange = { retailPrice = it },
                    label = { Text("Retail Selling Price (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = reorder, onValueChange = { reorder = it },
                    label = { Text("Low-Stock Alert Threshold") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        sku, name, category, unit, location,
                        initialQty.toDoubleOrNull() ?: 0.0,
                        unitCost.toDoubleOrNull() ?: 0.0,
                        retailPrice.toDoubleOrNull() ?: 0.0,
                        reorder.toDoubleOrNull() ?: 5.0,
                        sourceDept,
                        originLabel.trim().takeIf { it.isNotEmpty() }
                    )
                },
                enabled = !isSubmitting && sku.isNotBlank() && name.isNotBlank() && unit.isNotBlank()
            ) { Text("Create SKU") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun StockTransferDialog(
    item: InventoryItem,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (StockLocation, StockLocation, Double, String) -> Unit
) {
    var source by remember { mutableStateOf(StockLocation.CENTRAL_STORE) }
    var dest by remember { mutableStateOf(StockLocation.RETAIL_SHOP) }
    var qty by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transfer — ${item.name}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownSelector("From Department", StockLocation.entries, source, { "${it.label} (${item.qtyIn(it)} ${item.unit})" }, { source = it })
                DropdownSelector("To Department", StockLocation.entries, dest, { "${it.label} (${item.qtyIn(it)} ${item.unit})" }, { dest = it })
                if (source == dest) {
                    Text("Source and destination must differ.", color = CrimsonError, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = qty, onValueChange = { qty = it },
                    label = { Text("Transfer Qty (Avail: ${item.qtyIn(source)} ${item.unit})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Transfer Notes") })
            }
        },
        confirmButton = {
            val q = qty.toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onSubmit(source, dest, q, notes) },
                enabled = !isSubmitting && source != dest && q > 0.0 && q <= item.qtyIn(source)
            ) { Text("Transfer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun StockAdjustmentApprovalDialog(
    item: InventoryItem,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (StockLocation, Double, String) -> Unit
) {
    var loc by remember { mutableStateOf(StockLocation.CENTRAL_STORE) }
    var delta by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Request Stock Adjustment — ${item.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Stock write-offs or audit adjustments require Owner/Manager approval before modifying balances.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberWarning
                )
                DropdownSelector("Location", StockLocation.entries, loc, { "${it.label} (${item.qtyIn(it)} ${item.unit})" }, { loc = it })
                OutlinedTextField(
                    value = delta, onValueChange = { delta = it },
                    label = { Text("Quantity Delta (e.g. -2 for write-off, +5 for found)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason / Physical Count Ref") })
            }
        },
        confirmButton = {
            val d = delta.toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onSubmit(loc, d, reason) },
                enabled = !isSubmitting && d != 0.0 && reason.isNotBlank()
            ) { Text("Submit Request") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
