package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.export.ReportExportService
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.CartLine
import com.example.domain.logic.CartSummary
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.ApprovalType
import com.example.domain.model.Customer
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Sale
import com.example.domain.model.SaleLineItem
import com.example.ui.components.ConfirmationDialog
import com.example.ui.components.DropdownSelector
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FilterChipRow
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoTextStyle
import com.example.ui.viewmodel.FarmDataViewModel
import com.example.ui.viewmodel.FarmOperationalSnapshot

@Composable
fun PosShopScreen(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    cartQuantities: Map<String, Double>,
    selectedReceipt: Pair<Sale, List<SaleLineItem>>?,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel,
    onNavigateToInventory: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("POS Register", "Sales & Receipts")

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(title) },
                    modifier = Modifier.testTag("pos_tab_$idx")
                )
            }
        }

        when (activeTab) {
            0 -> PosRegisterTab(
                farm = farm,
                member = member,
                capabilities = capabilities,
                snapshot = snapshot,
                cartQuantities = cartQuantities,
                isSubmitting = isSubmitting,
                viewModel = viewModel,
                onNavigateToInventory = onNavigateToInventory
            )
            1 -> SalesHistoryTab(
                farm = farm,
                member = member,
                capabilities = capabilities,
                sales = snapshot.sales,
                isSubmitting = isSubmitting,
                onViewReceipt = { viewModel.loadReceipt(it) },
                onVoidSale = { viewModel.voidSale(farm, member, it) }
            )
        }
    }

    selectedReceipt?.let { (sale, items) ->
        ReceiptModalDialog(
            farmName = farm.name,
            sale = sale,
            items = items,
            onDismiss = { viewModel.dismissReceipt() }
        )
    }
}

@Composable
private fun PosRegisterTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    cartQuantities: Map<String, Double>,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel,
    onNavigateToInventory: () -> Unit
) {
    if (!capabilities.canOperatePos) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.Default.PointOfSale,
                title = "POS Access Restricted",
                description = "Your role (${member.staffRole().label}) cannot operate the retail checkout register. Switch to Sales & Receipts or contact your Owner/Manager."
            )
        }
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<InventoryCategory?>(null) }
    var showOutOfStock by remember { mutableStateOf(false) }
    var discountInput by remember { mutableStateOf("") }
    var selectedPayment by remember { mutableStateOf(PaymentMethod.CASH) }
    var mpesaCode by remember { mutableStateOf("") }
    var selectedCustomer by remember { mutableStateOf<Customer?>(null) }
    var showCheckoutDialog by remember { mutableStateOf(false) }

    val retailCatalog = remember(snapshot.inventory, searchQuery, selectedCategory, showOutOfStock) {
        snapshot.inventory.filter { item ->
            val matchesStock = showOutOfStock || item.retailQty > 0.0
            val matchesCat = selectedCategory == null || item.category == selectedCategory?.wire
            val matchesSearch = searchQuery.isBlank() ||
                item.name.contains(searchQuery, ignoreCase = true) ||
                item.sku.contains(searchQuery, ignoreCase = true)
            matchesStock && matchesCat && matchesSearch
        }
    }

    val cartLines = remember(cartQuantities, snapshot.inventory) {
        viewModel.buildCartLines(snapshot.inventory)
    }
    val discountKes = discountInput.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val cartSummary = remember(cartLines, discountKes) {
        BusinessCalculations.calculateCartSummary(cartLines, discountKes)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 760.dp
        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(modifier = Modifier.weight(1.3f)) {
                    PosCatalogSection(
                        searchQuery = searchQuery,
                        onSearchChange = { searchQuery = it },
                        selectedCategory = selectedCategory,
                        onCategorySelect = { selectedCategory = it },
                        showOutOfStock = showOutOfStock,
                        onToggleOutOfStock = { showOutOfStock = !showOutOfStock },
                        items = retailCatalog,
                        cartQuantities = cartQuantities,
                        onDelta = { item, delta -> viewModel.updateCartItem(item, delta) },
                        onNavigateToInventory = onNavigateToInventory
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    PosCartCheckoutPane(
                        capabilities = capabilities,
                        cartLines = cartLines,
                        summary = cartSummary,
                        discountInput = discountInput,
                        onDiscountChange = { discountInput = it },
                        selectedPayment = selectedPayment,
                        onPaymentSelect = { selectedPayment = it },
                        mpesaCode = mpesaCode,
                        onMpesaChange = { mpesaCode = it },
                        customers = snapshot.customers,
                        selectedCustomer = selectedCustomer,
                        onCustomerSelect = { selectedCustomer = it },
                        isSubmitting = isSubmitting,
                        onUpdateQty = { item, delta -> viewModel.updateCartItem(item, delta) },
                        onClearCart = {
                            viewModel.clearCart()
                            discountInput = ""
                            mpesaCode = ""
                        },
                        onRequestDiscountApproval = {
                            viewModel.submitApprovalRequest(
                                farm = farm,
                                actor = member,
                                type = ApprovalType.RETAIL_DISCOUNT,
                                dept = Department.RETAIL_SHOP,
                                title = "Retail Discount ${FormatUtils.formatPercent(cartSummary.discountPercent)}",
                                details = "Customer: ${selectedCustomer?.name ?: "Walk-in"}, Subtotal: ${FormatUtils.formatKes(cartSummary.subtotalKes)}",
                                amountKes = cartSummary.discountKes
                            )
                        },
                        onCompleteSale = {
                            viewModel.completePosSale(
                                farm = farm,
                                actor = member,
                                inventory = snapshot.inventory,
                                discountKes = discountKes,
                                paymentMethod = selectedPayment,
                                mpesaCode = mpesaCode.takeIf { selectedPayment == PaymentMethod.MPESA },
                                customer = selectedCustomer
                            )
                            discountInput = ""
                            mpesaCode = ""
                        }
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                ) {
                    PosCatalogSection(
                        searchQuery = searchQuery,
                        onSearchChange = { searchQuery = it },
                        selectedCategory = selectedCategory,
                        onCategorySelect = { selectedCategory = it },
                        showOutOfStock = showOutOfStock,
                        onToggleOutOfStock = { showOutOfStock = !showOutOfStock },
                        items = retailCatalog,
                        cartQuantities = cartQuantities,
                        onDelta = { item, delta -> viewModel.updateCartItem(item, delta) },
                        onNavigateToInventory = onNavigateToInventory
                    )
                }

                if (cartLines.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondary,
                        tonalElevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    "${cartLines.size} SKU(s) in Cart",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.8f)
                                )
                                Text(
                                    FormatUtils.formatKes(cartSummary.netTotalKes),
                                    style = MonoTextStyle.copy(
                                        fontSize = MaterialTheme.typography.titleMedium.fontSize,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSecondary
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { viewModel.clearCart() },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text("Clear")
                                }
                                Button(
                                    onClick = { showCheckoutDialog = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("pos_open_checkout_button")
                                ) {
                                    Text("Checkout")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCheckoutDialog) {
        AlertDialog(
            onDismissRequest = { showCheckoutDialog = false },
            title = { Text("Complete Retail Sale") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    PosCartCheckoutPane(
                        capabilities = capabilities,
                        cartLines = cartLines,
                        summary = cartSummary,
                        discountInput = discountInput,
                        onDiscountChange = { discountInput = it },
                        selectedPayment = selectedPayment,
                        onPaymentSelect = { selectedPayment = it },
                        mpesaCode = mpesaCode,
                        onMpesaChange = { mpesaCode = it },
                        customers = snapshot.customers,
                        selectedCustomer = selectedCustomer,
                        onCustomerSelect = { selectedCustomer = it },
                        isSubmitting = isSubmitting,
                        onUpdateQty = { item, delta -> viewModel.updateCartItem(item, delta) },
                        onClearCart = {
                            viewModel.clearCart()
                            discountInput = ""
                            mpesaCode = ""
                            showCheckoutDialog = false
                        },
                        onRequestDiscountApproval = {
                            viewModel.submitApprovalRequest(
                                farm = farm,
                                actor = member,
                                type = ApprovalType.RETAIL_DISCOUNT,
                                dept = Department.RETAIL_SHOP,
                                title = "Retail Discount ${FormatUtils.formatPercent(cartSummary.discountPercent)}",
                                details = "Customer: ${selectedCustomer?.name ?: "Walk-in"}, Subtotal: ${FormatUtils.formatKes(cartSummary.subtotalKes)}",
                                amountKes = cartSummary.discountKes
                            )
                            showCheckoutDialog = false
                        },
                        onCompleteSale = {
                            viewModel.completePosSale(
                                farm = farm,
                                actor = member,
                                inventory = snapshot.inventory,
                                discountKes = discountKes,
                                paymentMethod = selectedPayment,
                                mpesaCode = mpesaCode.takeIf { selectedPayment == PaymentMethod.MPESA },
                                customer = selectedCustomer
                            )
                            discountInput = ""
                            mpesaCode = ""
                            showCheckoutDialog = false
                        }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showCheckoutDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun PosCatalogSection(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    selectedCategory: InventoryCategory?,
    onCategorySelect: (InventoryCategory?) -> Unit,
    showOutOfStock: Boolean,
    onToggleOutOfStock: () -> Unit,
    items: List<InventoryItem>,
    cartQuantities: Map<String, Double>,
    onDelta: (InventoryItem, Double) -> Unit,
    onNavigateToInventory: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Spacer(Modifier.height(4.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            label = { Text("Search product or SKU") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pos_search_input")
        )
        val catOptions: List<InventoryCategory?> = listOf(null) + InventoryCategory.entries
        FilterChipRow(
            items = catOptions,
            selected = selectedCategory,
            label = { it?.label ?: "All" },
            onSelect = onCategorySelect
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${items.size} product(s) shown", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilterChip(
                selected = showOutOfStock,
                onClick = onToggleOutOfStock,
                label = { Text("Show 0 Retail Stock") }
            )
        }

        if (items.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.PointOfSale,
                title = "No Retail Stock Available",
                description = "Add inventory SKUs or transfer eggs/produce from Poultry or Crop Store into the Retail Shop to start selling.",
                actionLabel = "Go to Inventory",
                onAction = onNavigateToInventory
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    val inCart = cartQuantities[item.id] ?: 0.0
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            1.dp,
                            if (inCart > 0.0) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    StatusPill(item.sku, CobaltAccent)
                                }
                                Text(
                                    "Origin: ${item.originDepartment().label}${item.originLabel?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CobaltAccent
                                )
                                Text(
                                    "Retail: ${FormatUtils.formatQty(item.retailQty, item.unit)} • Store: ${item.centralStoreQty}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.retailQty > 0) MaterialTheme.colorScheme.onSurfaceVariant else CrimsonError
                                )
                                Text(
                                    FormatUtils.formatKes(item.retailPriceKes) + " / ${item.unit}",
                                    style = MonoTextStyle.copy(fontWeight = FontWeight.Bold),
                                    color = EmeraldPrimary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (inCart > 0.0) {
                                    IconButton(
                                        onClick = { onDelta(item, -1.0) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Default.Remove, contentDescription = "Remove one ${item.name}")
                                    }
                                    Text(
                                        FormatUtils.formatQty(inCart, ""),
                                        style = MonoTextStyle.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                                IconButton(
                                    onClick = { onDelta(item, 1.0) },
                                    enabled = item.retailQty > inCart,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("pos_add_${item.id}")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Add ${item.name} to cart")
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun PosCartCheckoutPane(
    capabilities: RoleCapabilities,
    cartLines: List<CartLine>,
    summary: CartSummary,
    discountInput: String,
    onDiscountChange: (String) -> Unit,
    selectedPayment: PaymentMethod,
    onPaymentSelect: (PaymentMethod) -> Unit,
    mpesaCode: String,
    onMpesaChange: (String) -> Unit,
    customers: List<Customer>,
    selectedCustomer: Customer?,
    onCustomerSelect: (Customer?) -> Unit,
    isSubmitting: Boolean,
    onUpdateQty: (InventoryItem, Double) -> Unit,
    onClearCart: () -> Unit,
    onRequestDiscountApproval: () -> Unit,
    onCompleteSale: () -> Unit
) {
    val discountAllowed = summary.discountPercent <= capabilities.maxPosDiscountPercent + 0.01

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Checkout Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (cartLines.isNotEmpty()) {
                    TextButton(onClick = onClearCart) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }

            if (cartLines.isEmpty()) {
                Text(
                    "Tap + on any retail product to build a customer order.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                cartLines.forEach { line ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(line.item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${FormatUtils.formatQty(line.quantity, line.item.unit)} x ${FormatUtils.formatKes(line.item.retailPriceKes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onUpdateQty(line.item, -1.0) }) {
                                Icon(Icons.Default.Remove, contentDescription = "Decrease")
                            }
                            Text(FormatUtils.formatKes(line.lineTotalKes), style = MonoTextStyle)
                            IconButton(onClick = { onUpdateQty(line.item, 1.0) }) {
                                Icon(Icons.Default.Add, contentDescription = "Increase")
                            }
                        }
                    }
                }

                HorizontalDivider()

                val customerOptions: List<Customer?> = listOf(null) + customers
                DropdownSelector(
                    label = "Customer",
                    options = customerOptions,
                    selected = selectedCustomer,
                    itemLabel = { it?.let { "${it.name} (Due ${FormatUtils.formatKes(it.balanceDueKes)})" } ?: "Walk-in Customer" },
                    onSelected = onCustomerSelect
                )

                OutlinedTextField(
                    value = discountInput,
                    onValueChange = onDiscountChange,
                    label = { Text("Discount (KES) • Limit ${capabilities.maxPosDiscountPercent}%") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_discount_input")
                )

                if (!discountAllowed) {
                    Surface(
                        color = AmberWarning.copy(alpha = 0.14f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Discount ${FormatUtils.formatPercent(summary.discountPercent)} exceeds your role limit (${capabilities.maxPosDiscountPercent}%).",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberWarning
                            )
                            OutlinedButton(
                                onClick = onRequestDiscountApproval,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Request Discount Approval")
                            }
                        }
                    }
                }

                Text("Payment Method", style = MaterialTheme.typography.labelMedium)
                FilterChipRow(
                    items = PaymentMethod.entries,
                    selected = selectedPayment,
                    label = { it.label },
                    onSelect = onPaymentSelect
                )

                if (selectedPayment == PaymentMethod.MPESA) {
                    OutlinedTextField(
                        value = mpesaCode,
                        onValueChange = onMpesaChange,
                        label = { Text("M-Pesa Transaction Code") },
                        placeholder = { Text("e.g., SGH4K92MP1") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pos_mpesa_code_input")
                    )
                }

                if (selectedPayment == PaymentMethod.CREDIT && selectedCustomer == null) {
                    Text(
                        "Select a registered customer above for Credit sales.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CrimsonError
                    )
                }

                HorizontalDivider()

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Subtotal", style = MaterialTheme.typography.bodySmall)
                    Text(FormatUtils.formatKes(summary.subtotalKes), style = MonoTextStyle)
                }
                if (summary.discountKes > 0.0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Discount", style = MaterialTheme.typography.bodySmall)
                        Text("-${FormatUtils.formatKes(summary.discountKes)}", style = MonoTextStyle, color = AmberWarning)
                    }
                }
                if (capabilities.canViewFinancials) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Est. COGS / Gross Margin", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "${FormatUtils.formatKes(summary.totalCogsKes)} / ${FormatUtils.formatKes(summary.grossMarginKes)}",
                            style = MonoTextStyle,
                            color = EmeraldPrimary
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("NET TOTAL", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        FormatUtils.formatKes(summary.netTotalKes),
                        style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize, fontWeight = FontWeight.Bold),
                        color = EmeraldPrimary
                    )
                }

                val canSubmit = !isSubmitting &&
                    discountAllowed &&
                    (selectedPayment != PaymentMethod.MPESA || mpesaCode.isNotBlank()) &&
                    (selectedPayment != PaymentMethod.CREDIT || selectedCustomer != null)

                Button(
                    onClick = onCompleteSale,
                    enabled = canSubmit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("pos_complete_sale_button")
                ) {
                    Text(if (isSubmitting) "Processing..." else "Complete Sale & Issue Receipt")
                }
            }
        }
    }
}

@Composable
private fun SalesHistoryTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    sales: List<Sale>,
    isSubmitting: Boolean,
    onViewReceipt: (Sale) -> Unit,
    onVoidSale: (Sale) -> Unit
) {
    var pendingVoid by remember { mutableStateOf<Sale?>(null) }

    if (!capabilities.canOperatePos && !capabilities.canViewFinancials) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                title = "Sales History Restricted",
                description = "Retail sales receipts and customer checkout history are restricted to Shop Cashiers, Accountants, Managers, and Owners."
            )
        }
        return
    }

    if (sales.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                title = "No Retail Sales Recorded",
                description = "Completed POS receipts, M-Pesa references, COGS, and credit invoices will appear here."
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Spacer(Modifier.height(6.dp)) }
            items(sales, key = { it.id }) { sale ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(sale.receiptNumber, style = MonoTextStyle.copy(fontWeight = FontWeight.Bold))
                            if (sale.voided) {
                                StatusPill("VOIDED", CrimsonError)
                            } else {
                                StatusPill(
                                    "${sale.paymentMethod.uppercase()}${sale.mpesaCode?.let { " • $it" } ?: ""}",
                                    EmeraldPrimary
                                )
                            }
                        }
                        Text(
                            "${sale.customerName} • Cashier: ${sale.cashierName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(sale.itemsSummary, style = MaterialTheme.typography.bodySmall)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    FormatUtils.formatKes(sale.totalKes),
                                    style = MonoTextStyle.copy(fontWeight = FontWeight.Bold),
                                    color = if (sale.voided) MaterialTheme.colorScheme.onSurfaceVariant else EmeraldPrimary
                                )
                                if (capabilities.canViewFinancials) {
                                    Text(
                                        "COGS ${FormatUtils.formatKes(sale.cogsKes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onViewReceipt(sale) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Receipt")
                                }
                                if (capabilities.canVoidSale && !sale.voided) {
                                    OutlinedButton(
                                        onClick = { pendingVoid = sale },
                                        enabled = !isSubmitting,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Void")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    pendingVoid?.let { sale ->
        ConfirmationDialog(
            title = "Void Receipt ${sale.receiptNumber}?",
            message = "This will restore retail stock quantities, reverse customer credit or cash/M-Pesa ledger balance for ${FormatUtils.formatKes(sale.totalKes)}, and log an audit entry.",
            confirmLabel = "Void Sale",
            onConfirm = {
                onVoidSale(sale)
                pendingVoid = null
            },
            onDismiss = { pendingVoid = null }
        )
    }
}

@Composable
private fun ReceiptModalDialog(
    farmName: String,
    sale: Sale,
    items: List<SaleLineItem>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lines = remember(farmName, sale, items) {
        ReportExportService.buildReceiptLines(farmName, sale, items)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Receipt ${sale.receiptNumber}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                lines.forEach { line ->
                    Text(line, style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val intent = ReportExportService.shareCacheFileIntent(
                        context = context,
                        fileName = "${sale.receiptNumber}.pdf",
                        mimeType = "application/pdf",
                        writer = { out ->
                            ReportExportService.writeLinesToPdf(out, "MamaFarm Receipt — ${sale.receiptNumber}", lines)
                        }
                    )
                    context.startActivity(Intent.createChooser(intent, "Share Receipt PDF"))
                },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                Text("Close")
            }
        }
    )
}
