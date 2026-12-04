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
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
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
import com.example.domain.model.Customer
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Purchase
import com.example.domain.model.Supplier
import com.example.ui.components.CashflowChannelBar
import com.example.ui.components.DepartmentPnlChart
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
fun FinanceContactsScreen(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    initialTab: Int = 0,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var activeTab by remember { mutableIntStateOf(initialTab) }
    LaunchedEffect(initialTab) { activeTab = initialTab }
    val tabs = listOf("Accounting", "Purchases", "Customers", "Suppliers")

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(title, maxLines = 1) },
                    modifier = Modifier.testTag("finance_tab_$idx")
                )
            }
        }
        when (activeTab) {
            0 -> AccountingTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
            1 -> PurchasesTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
            2 -> CustomersTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
            3 -> SuppliersTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
        }
    }
}

@Composable
private fun AccountingTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    if (!capabilities.canViewFinancials) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.Default.AccountBalanceWallet,
                title = "Financial Statements Restricted",
                description = "Your role (${member.staffRole().label}) cannot inspect company P&L or wallet balances. You can still submit expense approvals under Approvals or manage Customers."
            )
        }
        return
    }

    var filterType by remember { mutableStateOf("all") }
    var showExpenseDialog by remember { mutableStateOf(false) }

    val filteredLedger = remember(snapshot.ledgerEntries, filterType) {
        if (filterType == "all") snapshot.ledgerEntries
        else snapshot.ledgerEntries.filter { it.entryType == filterType }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Accounting & Cashbook",
                subtitle = "Double-entry ledger & departmental P&L",
                actionLabel = "+ Expense",
                onAction = { showExpenseDialog = true }
            )
        }
        item {
            CashflowChannelBar(wallets = snapshot.wallets)
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Receivables", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(FormatUtils.formatKes(snapshot.wallets.receivablesKes), style = MonoTextStyle, color = EmeraldPrimary)
                    }
                    Column {
                        Text("Payables", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(FormatUtils.formatKes(snapshot.wallets.payablesKes), style = MonoTextStyle, color = AmberWarning)
                    }
                    Column {
                        Text("Net Profit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            FormatUtils.formatKes(snapshot.consolidatedPnl.netProfitKes),
                            style = MonoTextStyle.copy(fontWeight = FontWeight.Bold),
                            color = if (snapshot.consolidatedPnl.netProfitKes >= 0) EmeraldPrimary else CrimsonError
                        )
                    }
                }
            }
        }
        item {
            DepartmentPnlChart(pnl = snapshot.consolidatedPnl)
        }
        item {
            SectionHeader(title = "Ledger Entries")
            Spacer(Modifier.height(6.dp))
            FilterChipRow(
                items = listOf("all", "income", "expense", "cogs", "receivable_payment", "payable_payment"),
                selected = filterType,
                label = {
                    when (it) {
                        "all" -> "All"
                        "income" -> "Income"
                        "expense" -> "Expenses"
                        "cogs" -> "COGS"
                        "receivable_payment" -> "Rec. Paid"
                        else -> "Payables Paid"
                    }
                },
                onSelect = { filterType = it }
            )
        }
        items(filteredLedger.take(60), key = { it.id }) { entry ->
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
                        Text("${entry.category} • ${Department.fromWire(entry.department).label}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text(entry.description, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "${entry.channel.uppercase()}${entry.mpesaCode?.let { " ($it)" } ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CobaltAccent
                        )
                    }
                    val color = when (entry.entryType) {
                        "income", "receivable_payment" -> EmeraldPrimary
                        "cogs" -> AmberWarning
                        else -> CrimsonError
                    }
                    Text(FormatUtils.formatKes(entry.amountKes), style = MonoTextStyle.copy(fontWeight = FontWeight.Bold), color = color)
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showExpenseDialog) {
        RecordExpenseDialog(
            capabilities = capabilities,
            isSubmitting = isSubmitting,
            onDismiss = { showExpenseDialog = false },
            onPostDirect = { dept, cat, amt, ch, code, desc ->
                viewModel.recordDirectExpense(farm, member, dept, cat, amt, ch, code, desc)
                showExpenseDialog = false
            },
            onSubmitApproval = { dept, cat, amt, ch, code, desc ->
                viewModel.submitApprovalRequest(
                    farm = farm,
                    actor = member,
                    type = ApprovalType.EXPENSE,
                    dept = dept,
                    title = cat,
                    details = desc,
                    amountKes = amt,
                    channel = ch,
                    mpesaCode = code
                )
                showExpenseDialog = false
            }
        )
    }
}

@Composable
private fun PurchasesTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var showNewPurchase by remember { mutableStateOf(false) }
    var payingPurchase by remember { mutableStateOf<Purchase?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Farm Supply Purchases",
                subtitle = "Credits Central Store w/ weighted average cost",
                actionLabel = if (capabilities.canManagePurchases) "+ Purchase" else null,
                onAction = if (capabilities.canManagePurchases) ({ showNewPurchase = true }) else null
            )
        }
        if (snapshot.purchases.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.ShoppingBag,
                    title = "No Supply Purchases Logged",
                    description = "Record feed, fertilizer, packaging, or retail restocks from registered suppliers.",
                    actionLabel = if (capabilities.canManagePurchases) "Record Purchase" else null,
                    onAction = if (capabilities.canManagePurchases) ({ showNewPurchase = true }) else null
                )
            }
        } else {
            items(snapshot.purchases, key = { it.id }) { p ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(p.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Supplier: ${p.supplierName} • Qty: ${p.quantity}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${FormatUtils.formatKes(p.totalCostKes)} (${p.paymentMethod.uppercase()}${p.mpesaCode?.let { " $it" } ?: ""})",
                                style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(
                                p.paymentStatus.uppercase(),
                                if (p.paymentStatus == "paid") EmeraldPrimary else AmberWarning
                            )
                            if (p.paymentStatus == "unpaid" && capabilities.canManagePurchases) {
                                OutlinedButton(
                                    onClick = { payingPurchase = p },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) { Text("Pay") }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showNewPurchase) {
        NewPurchaseDialog(
            suppliers = snapshot.suppliers,
            inventory = snapshot.inventory,
            isSubmitting = isSubmitting,
            onDismiss = { showNewPurchase = false },
            onSubmit = { sup, item, qty, cost, method, code ->
                viewModel.recordSupplyPurchase(farm, member, sup.id, item.id, qty, cost, method, code)
                showNewPurchase = false
            }
        )
    }

    payingPurchase?.let { purchase ->
        SettleBalanceDialog(
            title = "Pay Supplier — ${purchase.supplierName}",
            maxAmount = purchase.totalCostKes,
            defaultAmount = purchase.totalCostKes,
            isSubmitting = isSubmitting,
            onDismiss = { payingPurchase = null },
            onSubmit = { amt, method, code ->
                viewModel.settleSupplierPayable(farm, member, purchase.supplierId, purchase, amt, method, code)
                payingPurchase = null
            }
        )
    }
}

@Composable
private fun CustomersTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var showAddCustomer by remember { mutableStateOf(false) }
    var collectCustomer by remember { mutableStateOf<Customer?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Customers & Receivables",
                subtitle = "Total Receivable: ${FormatUtils.formatKes(snapshot.wallets.receivablesKes)}",
                actionLabel = if (capabilities.canManageCustomers) "+ Customer" else null,
                onAction = if (capabilities.canManageCustomers) ({ showAddCustomer = true }) else null
            )
        }
        if (snapshot.customers.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.People,
                    title = "No Customers Added",
                    description = "Add wholesale or retail customers with credit limits to support credit POS invoicing.",
                    actionLabel = if (capabilities.canManageCustomers) "Add Customer" else null,
                    onAction = if (capabilities.canManageCustomers) ({ showAddCustomer = true }) else null
                )
            }
        } else {
            items(snapshot.customers, key = { it.id }) { c ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("${c.phone} • ${c.customerType.uppercase()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Due: ${FormatUtils.formatKes(c.balanceDueKes)} / Limit ${FormatUtils.formatKes(c.creditLimitKes)}", style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize))
                        }
                        if (c.balanceDueKes > 0.0 && capabilities.canManageCustomers) {
                            OutlinedButton(onClick = { collectCustomer = c }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Text("Collect")
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showAddCustomer) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("retail") }
        var limit by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { showAddCustomer = false },
            title = { Text("Add Customer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, singleLine = true)
                    FilterChipRow(listOf("retail", "wholesale"), type, { it.uppercase() }, { type = it })
                    OutlinedTextField(
                        value = limit, onValueChange = { limit = it },
                        label = { Text("Credit Limit (KES)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createCustomer(farm, member, name, phone, type, limit.toDoubleOrNull() ?: 0.0)
                        showAddCustomer = false
                    },
                    enabled = !isSubmitting && name.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddCustomer = false }) { Text("Cancel") } }
        )
    }

    collectCustomer?.let { cust ->
        SettleBalanceDialog(
            title = "Collect Payment — ${cust.name}",
            maxAmount = cust.balanceDueKes,
            defaultAmount = cust.balanceDueKes,
            isSubmitting = isSubmitting,
            onDismiss = { collectCustomer = null },
            onSubmit = { amt, method, code ->
                viewModel.recordCustomerPayment(farm, member, cust.id, amt, method, code)
                collectCustomer = null
            }
        )
    }
}

@Composable
private fun SuppliersTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var showAddSupplier by remember { mutableStateOf(false) }
    var paySupplier by remember { mutableStateOf<Supplier?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Suppliers & Payables",
                subtitle = "Total Payable: ${FormatUtils.formatKes(snapshot.wallets.payablesKes)}",
                actionLabel = if (capabilities.canManageSuppliers) "+ Supplier" else null,
                onAction = if (capabilities.canManageSuppliers) ({ showAddSupplier = true }) else null
            )
        }
        if (snapshot.suppliers.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.LocalShipping,
                    title = "No Suppliers Added",
                    description = "Register agrovets, feed millers, hatcheries, and wholesale suppliers.",
                    actionLabel = if (capabilities.canManageSuppliers) "Add Supplier" else null,
                    onAction = if (capabilities.canManageSuppliers) ({ showAddSupplier = true }) else null
                )
            }
        } else {
            items(snapshot.suppliers, key = { it.id }) { s ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(s.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("${s.phone} • ${s.category.ifBlank { "General Supply" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Payable: ${FormatUtils.formatKes(s.balancePayableKes)}", style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize), color = AmberWarning)
                        }
                        if (s.balancePayableKes > 0.0 && capabilities.canManagePurchases) {
                            OutlinedButton(onClick = { paySupplier = s }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Text("Settle")
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showAddSupplier) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSupplier = false },
            title = { Text("Add Supplier") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Supplier Name") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, singleLine = true)
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Supply Category (Feeds, Agrovet...)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createSupplier(farm, member, name, phone, category)
                        showAddSupplier = false
                    },
                    enabled = !isSubmitting && name.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddSupplier = false }) { Text("Cancel") } }
        )
    }

    paySupplier?.let { sup ->
        SettleBalanceDialog(
            title = "Settle Payable — ${sup.name}",
            maxAmount = sup.balancePayableKes,
            defaultAmount = sup.balancePayableKes,
            isSubmitting = isSubmitting,
            onDismiss = { paySupplier = null },
            onSubmit = { amt, method, code ->
                viewModel.settleSupplierPayable(farm, member, sup.id, null, amt, method, code)
                paySupplier = null
            }
        )
    }
}

@Composable
private fun RecordExpenseDialog(
    capabilities: RoleCapabilities,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onPostDirect: (Department, String, Double, PaymentMethod, String?, String) -> Unit,
    onSubmitApproval: (Department, String, Double, PaymentMethod, String?, String) -> Unit
) {
    var dept by remember { mutableStateOf(Department.GENERAL_FARM) }
    var category by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf(PaymentMethod.CASH) }
    var mpesaCode by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    val amtVal = amount.toDoubleOrNull() ?: 0.0
    val withinDirectLimit = capabilities.canRecordDirectExpense && amtVal <= capabilities.directExpenseLimitKes

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Expense") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownSelector("Department", Department.entries, dept, { it.label }, { dept = it })
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category (Electricity, Fuel, Transport)") }, singleLine = true)
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it },
                    label = { Text("Amount (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                FilterChipRow(listOf(PaymentMethod.CASH, PaymentMethod.MPESA, PaymentMethod.BANK), channel, { it.label }, { channel = it })
                if (channel == PaymentMethod.MPESA) {
                    OutlinedTextField(value = mpesaCode, onValueChange = { mpesaCode = it }, label = { Text("M-Pesa Code") }, singleLine = true)
                }
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") })
                if (amtVal > 0.0 && !withinDirectLimit) {
                    Surface(color = AmberWarning.copy(alpha = 0.14f), shape = MaterialTheme.shapes.small) {
                        Text(
                            "Exceeds direct posting limit (${FormatUtils.formatKes(capabilities.directExpenseLimitKes)}). Submitting will create an Approval Request.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarning,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            val valid = !isSubmitting && amtVal > 0.0 && category.isNotBlank() && (channel != PaymentMethod.MPESA || mpesaCode.isNotBlank())
            Button(
                onClick = {
                    if (withinDirectLimit) onPostDirect(dept, category, amtVal, channel, mpesaCode, description)
                    else onSubmitApproval(dept, category, amtVal, channel, mpesaCode, description)
                },
                enabled = valid
            ) {
                Text(if (withinDirectLimit) "Post Expense" else "Submit for Approval")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun NewPurchaseDialog(
    suppliers: List<Supplier>,
    inventory: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Supplier, InventoryItem, Double, Double, PaymentMethod, String?) -> Unit
) {
    var sup by remember { mutableStateOf(suppliers.firstOrNull()) }
    var item by remember { mutableStateOf(inventory.firstOrNull()) }
    var qty by remember { mutableStateOf("") }
    var unitCost by remember { mutableStateOf(item?.avgUnitCostKes?.toString() ?: "") }
    var method by remember { mutableStateOf(PaymentMethod.MPESA) }
    var mpesaCode by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Supply Purchase") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownSelector("Supplier", suppliers, sup, { it.name }, { sup = it })
                DropdownSelector("Inventory Item", inventory, item, { "${it.name} (${it.unit})" }, { item = it })
                OutlinedTextField(
                    value = qty, onValueChange = { qty = it },
                    label = { Text("Quantity (${item?.unit ?: ""})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = unitCost, onValueChange = { unitCost = it },
                    label = { Text("Unit Cost (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                FilterChipRow(PaymentMethod.entries, method, { it.label }, { method = it })
                if (method == PaymentMethod.MPESA) {
                    OutlinedTextField(value = mpesaCode, onValueChange = { mpesaCode = it }, label = { Text("M-Pesa Code") }, singleLine = true)
                }
            }
        },
        confirmButton = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val uc = unitCost.toDoubleOrNull() ?: -1.0
            val selectedSup = sup
            val selectedItem = item
            Button(
                onClick = {
                    if (selectedSup != null && selectedItem != null) {
                        onSubmit(selectedSup, selectedItem, q, uc, method, mpesaCode)
                    }
                },
                enabled = !isSubmitting && selectedSup != null && selectedItem != null && q > 0.0 && uc >= 0.0 && (method != PaymentMethod.MPESA || mpesaCode.isNotBlank())
            ) { Text("Record Purchase") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SettleBalanceDialog(
    title: String,
    maxAmount: Double,
    defaultAmount: Double,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Double, PaymentMethod, String?) -> Unit
) {
    var amount by remember { mutableStateOf(defaultAmount.toString()) }
    var method by remember { mutableStateOf(PaymentMethod.MPESA) }
    var mpesaCode by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it },
                    label = { Text("Amount (KES • Max ${FormatUtils.formatKes(maxAmount)})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                FilterChipRow(listOf(PaymentMethod.CASH, PaymentMethod.MPESA, PaymentMethod.BANK), method, { it.label }, { method = it })
                if (method == PaymentMethod.MPESA) {
                    OutlinedTextField(value = mpesaCode, onValueChange = { mpesaCode = it }, label = { Text("M-Pesa Code") }, singleLine = true)
                }
            }
        },
        confirmButton = {
            val amt = amount.toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onSubmit(amt, method, mpesaCode) },
                enabled = !isSubmitting && amt > 0.0 && amt <= maxAmount + 0.01
            ) { Text("Confirm Payment") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
