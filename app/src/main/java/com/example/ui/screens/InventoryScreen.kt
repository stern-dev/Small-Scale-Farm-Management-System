package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RoleCapabilities
import com.example.domain.logic.StoreStockSummary
import com.example.domain.model.ApprovalType
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.StockLocation
import com.example.domain.model.StockMovement
import com.example.domain.model.StockTransfer
import com.example.domain.model.TransferReason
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
    InventoryManagementContent(
        inventory = snapshot.inventory,
        lowStockItems = snapshot.lowStockItems,
        stockTransfers = snapshot.stockTransfers,
        stockMovements = snapshot.stockMovements,
        totalValuationKes = snapshot.wallets.inventoryValuationKes,
        capabilities = capabilities,
        isSubmitting = isSubmitting,
        onCreateSku = { sku, name, cat, unit, loc, qty, cost, price, reorder, sourceDept, originLabel ->
            viewModel.createInventoryItem(
                farm, member, sku, name, cat, unit, loc, qty, cost, price, reorder,
                sourceDepartment = sourceDept,
                originLabel = originLabel
            )
        },
        onTransferStock = { itemId, src, dst, qty, reason, notes ->
            viewModel.transferStock(farm, member, itemId, src, dst, qty, notes, transferReason = reason)
        },
        onRequestAdjustment = { item, loc, delta, reason ->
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
        }
    )
}

@Composable
fun InventoryManagementContent(
    inventory: List<InventoryItem>,
    lowStockItems: List<InventoryItem>,
    stockTransfers: List<StockTransfer>,
    stockMovements: List<StockMovement>,
    totalValuationKes: Double,
    capabilities: RoleCapabilities,
    isSubmitting: Boolean,
    onCreateSku: (String, String, InventoryCategory, String, StockLocation, Double, Double, Double, Double, Department, String?) -> Unit,
    onTransferStock: (String, StockLocation, StockLocation, Double, TransferReason, String) -> Unit,
    onRequestAdjustment: (InventoryItem, StockLocation, Double, String) -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Stock Levels", "Transfers", "Movements")

    var showNewItem by remember { mutableStateOf(false) }
    var transferTarget by remember { mutableStateOf<Pair<InventoryItem?, StockLocation?>?>(null) }
    var adjustItem by remember { mutableStateOf<InventoryItem?>(null) }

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
            0 -> StockLevelsTab(
                inventory = inventory,
                lowStockItems = lowStockItems,
                totalValuationKes = totalValuationKes,
                capabilities = capabilities,
                onNewSku = { showNewItem = true },
                onTopTransfer = { selectedStore -> transferTarget = null to selectedStore },
                onTransferItem = { item, selectedStore -> transferTarget = item to selectedStore },
                onRequestAdjustment = { adjustItem = it }
            )

            1 -> TransfersHistoryTab(
                stockTransfers = stockTransfers,
                canTransferStock = capabilities.canTransferStock && inventory.any { it.totalQty > 0.0 },
                onNewTransfer = { transferTarget = null to null }
            )

            2 -> MovementsLedgerTab(stockMovements = stockMovements)
        }
    }

    if (showNewItem) {
        NewInventoryItemDialog(
            isSubmitting = isSubmitting,
            onDismiss = { showNewItem = false },
            onSubmit = { sku, name, cat, unit, loc, qty, cost, price, reorder, sourceDept, originLabel ->
                onCreateSku(sku, name, cat, unit, loc, qty, cost, price, reorder, sourceDept, originLabel)
                showNewItem = false
            }
        )
    }

    transferTarget?.let { (initialItem, initialStore) ->
        StockTransferDialog(
            inventory = inventory,
            initialItem = initialItem,
            initialSourceLocation = initialStore,
            isSubmitting = isSubmitting,
            onDismiss = { transferTarget = null },
            onSubmit = { item, src, dst, qty, reason, notes ->
                onTransferStock(item.id, src, dst, qty, reason, notes)
                transferTarget = null
            }
        )
    }

    adjustItem?.let { item ->
        StockAdjustmentApprovalDialog(
            item = item,
            isSubmitting = isSubmitting,
            onDismiss = { adjustItem = null },
            onSubmit = { loc, delta, reason ->
                onRequestAdjustment(item, loc, delta, reason)
                adjustItem = null
            }
        )
    }
}

@Composable
private fun StockLevelsTab(
    inventory: List<InventoryItem>,
    lowStockItems: List<InventoryItem>,
    totalValuationKes: Double,
    capabilities: RoleCapabilities,
    onNewSku: () -> Unit,
    onTopTransfer: (StockLocation?) -> Unit,
    onTransferItem: (InventoryItem, StockLocation?) -> Unit,
    onRequestAdjustment: (InventoryItem) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selectedStore by remember { mutableStateOf<StockLocation?>(null) }
    var selectedCategory by remember { mutableStateOf<InventoryCategory?>(null) }
    var lowStockOnly by remember { mutableStateOf(false) }

    val storeSummaries = remember(inventory) {
        BusinessCalculations.calculateStoreStockSummaries(inventory)
    }

    val filtered = remember(inventory, search, selectedStore, selectedCategory, lowStockOnly) {
        inventory.filter { item ->
            val storeOk = selectedStore == null || item.qtyIn(selectedStore!!) > 0.0
            val catOk = selectedCategory == null || item.category == selectedCategory?.wire
            val lowOk = !lowStockOnly || item.totalQty <= item.reorderThreshold
            val searchOk = search.isBlank() ||
                item.name.contains(search, ignoreCase = true) ||
                item.sku.contains(search, ignoreCase = true) ||
                (item.originLabel?.contains(search, ignoreCase = true) == true)
            storeOk && catOk && lowOk && searchOk
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("inventory_stock_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Shared Inventory", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Total valuation ${FormatUtils.formatKes(totalValuationKes)} • ${inventory.size} SKU(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (capabilities.canTransferStock && inventory.any { it.totalQty > 0.0 }) {
                        OutlinedButton(
                            onClick = { onTopTransfer(selectedStore) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("inventory_top_transfer_button")
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Transfer")
                        }
                    }
                    if (capabilities.canManageInventory) {
                        Button(
                            onClick = onNewSku,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("inventory_add_sku_button")
                        ) { Text("+ SKU") }
                    }
                }
            }
        }

        if (lowStockItems.isNotEmpty()) {
            item {
                val previewNames = lowStockItems.take(3).joinToString(", ") { it.name }
                val suffix = if (lowStockItems.size > 3) " +${lowStockItems.size - 3} more" else ""
                Surface(
                    color = CrimsonError.copy(alpha = 0.09f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.4f)),
                    modifier = Modifier.testTag("inventory_low_stock_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = CrimsonError)
                            Column {
                                Text(
                                    "${lowStockItems.size} Low-Stock Reorder Alert(s)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CrimsonError,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    previewNames + suffix,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        TextButton(
                            onClick = { lowStockOnly = !lowStockOnly },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("inventory_low_stock_banner_toggle")
                        ) {
                            Text(if (lowStockOnly) "Show All" else "Filter Low")
                        }
                    }
                }
            }
        }

        item {
            DepartmentStoreSummaryStrip(
                summaries = storeSummaries,
                selectedStore = selectedStore,
                onSelectStore = { tapped ->
                    selectedStore = if (selectedStore == tapped) null else tapped
                }
            )
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search SKU, product name, or origin") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inventory_search_input")
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChipRow(
                    items = listOf<StockLocation?>(null) + StockLocation.entries,
                    selected = selectedStore,
                    label = { it?.label ?: "All Stores" },
                    onSelect = { selectedStore = it }
                )
                FilterChipRow(
                    items = listOf<InventoryCategory?>(null) + InventoryCategory.entries,
                    selected = selectedCategory,
                    label = { it?.label ?: "All Categories" },
                    onSelect = { selectedCategory = it }
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeLabel = selectedStore?.let { " in ${it.label}" } ?: ""
                Text(
                    "${filtered.size} SKU(s)$activeLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(
                    selected = lowStockOnly,
                    onClick = { lowStockOnly = !lowStockOnly },
                    label = { Text("Low Stock (${lowStockItems.size})") },
                    modifier = Modifier.testTag("inventory_low_stock_chip")
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Inventory2,
                    title = if (inventory.isEmpty()) "No Inventory Items Found" else "No Matching SKUs",
                    description = if (inventory.isEmpty()) {
                        "Add shared SKUs for feeds, eggs, crop produce, farm inputs, or retail goods."
                    } else {
                        "Clear search or store/category filters to inspect full farm stock levels."
                    },
                    actionLabel = if (inventory.isEmpty() && capabilities.canManageInventory) "Add First SKU" else null,
                    onAction = if (inventory.isEmpty() && capabilities.canManageInventory) onNewSku else null
                )
            }
        } else {
            items(filtered, key = { it.id }) { item ->
                InventorySkuCard(
                    item = item,
                    highlightedStore = selectedStore,
                    canTransferStock = capabilities.canTransferStock,
                    onTransfer = { onTransferItem(item, selectedStore) },
                    onRequestAdjustment = { onRequestAdjustment(item) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun DepartmentStoreSummaryStrip(
    summaries: List<StoreStockSummary>,
    selectedStore: StockLocation?,
    onSelectStore: (StockLocation) -> Unit
) {
    LazyRow(
        modifier = Modifier.testTag("inventory_dept_summary_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 8.dp)
    ) {
        items(summaries, key = { it.location.wire }) { summary ->
            val isSelected = selectedStore == summary.location
            val accent = storeLocationAccent(summary.location)
            Card(
                onClick = { onSelectStore(summary.location) },
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) accent else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.testTag("inventory_store_card_${summary.location.wire}")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        summary.location.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    Text(
                        FormatUtils.formatKes(summary.valuationKes),
                        style = MonoTextStyle.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "${summary.stockedSkuCount} stocked SKU(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun InventorySkuCard(
    item: InventoryItem,
    highlightedStore: StockLocation?,
    canTransferStock: Boolean,
    onTransfer: () -> Unit,
    onRequestAdjustment: () -> Unit
) {
    val isLow = item.totalQty <= item.reorderThreshold
    val pillText = if (highlightedStore != null) {
        "${highlightedStore.label}: ${FormatUtils.formatQty(item.qtyIn(highlightedStore), item.unit)}"
    } else if (isLow) {
        "LOW STOCK"
    } else {
        FormatUtils.formatQty(item.totalQty, item.unit)
    }
    val pillColor = if (isLow) CrimsonError else EmeraldPrimary

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (isLow) CrimsonError.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("inventory_sku_card_${item.id}")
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
                    Text(originDetails, style = MaterialTheme.typography.labelSmall, color = CobaltAccent)
                }
                StatusPill(pillText, pillColor)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StoreQtyStat("Central", item.centralStoreQty, highlightedStore == StockLocation.CENTRAL_STORE)
                StoreQtyStat("Poultry", item.poultryQty, highlightedStore == StockLocation.POULTRY)
                StoreQtyStat("Crops", item.cropQty, highlightedStore == StockLocation.CROPS)
                StoreQtyStat("Retail", item.retailQty, highlightedStore == StockLocation.RETAIL_SHOP, defaultAccent = EmeraldPrimary)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Avg Cost: ${FormatUtils.formatKes(item.avgUnitCostKes)}", style = MaterialTheme.typography.bodySmall)
                Text("Retail: ${FormatUtils.formatKes(item.retailPriceKes)}", style = MaterialTheme.typography.bodySmall, color = CobaltAccent)
                Text(
                    "Val: ${FormatUtils.formatKes(item.totalQty * item.avgUnitCostKes)}",
                    style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize, fontWeight = FontWeight.Bold)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canTransferStock) {
                    OutlinedButton(
                        onClick = onTransfer,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("inventory_sku_transfer_${item.id}")
                    ) { Text("Transfer") }
                }
                OutlinedButton(
                    onClick = onRequestAdjustment,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("inventory_sku_adj_${item.id}")
                ) { Text("Req. Adj.") }
            }
        }
    }
}

@Composable
private fun StoreQtyStat(
    label: String,
    qty: Double,
    highlighted: Boolean,
    defaultAccent: Color = MaterialTheme.colorScheme.onSurface
) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) CobaltAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            FormatUtils.formatEditableQty(qty).ifBlank { "0" },
            style = MonoTextStyle.copy(fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium),
            color = if (highlighted) CobaltAccent else defaultAccent
        )
    }
}

@Composable
private fun TransfersHistoryTab(
    stockTransfers: List<StockTransfer>,
    canTransferStock: Boolean,
    onNewTransfer: () -> Unit
) {
    var reasonFilter by remember { mutableStateOf<TransferReason?>(null) }
    val filtered = remember(stockTransfers, reasonFilter) {
        stockTransfers.filter { t -> reasonFilter == null || t.transferReason == reasonFilter?.wire }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("inventory_transfers_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Inter-Department Transfers",
                subtitle = "${filtered.size} shown • ${stockTransfers.size} total",
                actionLabel = if (canTransferStock) "+ Transfer Stock" else null,
                onAction = if (canTransferStock) onNewTransfer else null
            )
        }

        item {
            FilterChipRow(
                items = listOf<TransferReason?>(null) + TransferReason.entries,
                selected = reasonFilter,
                label = { it?.label ?: "All Reasons" },
                onSelect = { reasonFilter = it }
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.SwapHoriz,
                    title = if (stockTransfers.isEmpty()) "No Interdepartmental Transfers" else "No Matching Transfers",
                    description = "Transfer stock cleanly between Central Store, Poultry Unit, Crop Store, and Retail Shop without inflating revenue or expenses.",
                    actionLabel = if (canTransferStock) "Create Transfer" else null,
                    onAction = if (canTransferStock) onNewTransfer else null
                )
            }
        } else {
            items(filtered, key = { it.id }) { t ->
                val reason = TransferReason.fromWire(t.transferReason)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.testTag("inventory_transfer_card_${t.id}")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(t.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StatusPill("Qty ${FormatUtils.formatEditableQty(t.quantity).ifBlank { "0" }}", CobaltAccent)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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
                        t.createdAt?.toDate()?.time?.let { millis ->
                            Text(
                                FormatUtils.formatDateTime(millis),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MovementsLedgerTab(stockMovements: List<StockMovement>) {
    var storeFilter by remember { mutableStateOf<StockLocation?>(null) }
    val filtered = remember(stockMovements, storeFilter) {
        stockMovements.filter { mv -> storeFilter == null || mv.department == storeFilter?.wire }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("inventory_movements_list"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Immutable Stock Movements",
                subtitle = "${filtered.size} record(s)"
            )
        }

        item {
            FilterChipRow(
                items = listOf<StockLocation?>(null) + StockLocation.entries,
                selected = storeFilter,
                label = { it?.label ?: "All Stores" },
                onSelect = { storeFilter = it }
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Inventory2,
                    title = "No Stock Movements",
                    description = "Every purchase, egg harvest, feed issue, crop harvest, transfer, and POS sale leaves an immutable stock movement."
                )
            }
        } else {
            items(filtered.take(60), key = { it.id }) { mv ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.testTag("inventory_movement_card_${mv.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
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
                        val sign = when {
                            mv.quantityDelta > 0.0 -> "+"
                            mv.quantityDelta < 0.0 -> "-"
                            else -> ""
                        }
                        val absFormatted = FormatUtils.formatEditableQty(kotlin.math.abs(mv.quantityDelta)).ifBlank { "0" }
                        Text(
                            "$sign$absFormatted",
                            style = MonoTextStyle.copy(fontWeight = FontWeight.Bold),
                            color = if (mv.quantityDelta >= 0) EmeraldPrimary else CrimsonError
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun storeLocationAccent(location: StockLocation): Color = when (location) {
    StockLocation.CENTRAL_STORE -> CobaltAccent
    StockLocation.POULTRY -> AmberWarning
    StockLocation.CROPS -> EmeraldPrimary
    StockLocation.RETAIL_SHOP -> CobaltAccent
}
