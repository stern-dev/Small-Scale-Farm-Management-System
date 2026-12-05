package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Approval
import androidx.compose.material.icons.filled.Egg
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.RoleCapabilities
import com.example.domain.logic.FormatUtils
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.ui.components.CashflowChannelBar
import com.example.ui.components.DailyCashFlowSummaryCard
import com.example.ui.components.DepartmentPnlChart
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.viewmodel.FarmOperationalSnapshot

@Composable
fun DashboardScreen(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    onNavigateToPos: () -> Unit,
    onNavigateToPoultry: () -> Unit,
    onNavigateToCrops: () -> Unit,
    onNavigateToInventory: () -> Unit,
    onNavigateToApprovals: () -> Unit,
    onNavigateToTasks: () -> Unit,
    onNavigateToFinance: () -> Unit
) {
    val activeFlocks = snapshot.flocks.filter { it.status == "active" }
    val totalLiveBirds = activeFlocks.sumOf { it.currentCount }
    val totalUsableEggs = snapshot.flocks.sumOf { it.totalEggsUsable }
    val activeCrops = snapshot.crops.filter { it.status == "planted" || it.status == "growing" }
    val (salesRev, _) = BusinessCalculations.calculateActiveSalesSummary(snapshot.sales)
    val dailyCashFlow = remember(snapshot.sales, snapshot.ledgerEntries) {
        BusinessCalculations.calculateDailyCashFlow(
            sales = snapshot.sales,
            ledgerEntries = snapshot.ledgerEntries
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.size(4.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(farm.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${member.displayName} • ${farm.location.ifBlank { "Kenya" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(member.staffRole().label.uppercase(), EmeraldPrimary)
                }
            }
        }

        // Quick Operational Actions (Role-aware)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (capabilities.canOperatePos) {
                    FilledTonalButton(
                        onClick = onNavigateToPos,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("dash_quick_pos")
                    ) {
                        Icon(Icons.Default.PointOfSale, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("POS Sale")
                    }
                }
                if (capabilities.canManagePoultry) {
                    FilledTonalButton(
                        onClick = onNavigateToPoultry,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("dash_quick_poultry")
                    ) {
                        Icon(Icons.Default.Egg, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Poultry")
                    }
                }
                if (capabilities.canManageCropsAndPlots) {
                    FilledTonalButton(
                        onClick = onNavigateToCrops,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("dash_quick_crops")
                    ) {
                        Icon(Icons.Default.Agriculture, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Crops")
                    }
                }
            }
        }

        // KPI Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (capabilities.canViewFinancials) {
                        KpiMetricCard(
                            title = "Liquid Balance",
                            value = FormatUtils.formatKes(snapshot.wallets.liquidTotalKes),
                            subtitle = "Cash + M-Pesa + Bank",
                            icon = Icons.Default.AccountBalanceWallet,
                            accentColor = EmeraldPrimary,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToFinance
                        )
                        KpiMetricCard(
                            title = "Net Profit (P&L)",
                            value = FormatUtils.formatKes(snapshot.consolidatedPnl.netProfitKes),
                            subtitle = "Rev ${FormatUtils.formatKes(snapshot.consolidatedPnl.totalRevenueKes)}",
                            icon = Icons.AutoMirrored.Filled.TrendingUp,
                            accentColor = if (snapshot.consolidatedPnl.netProfitKes >= 0) EmeraldPrimary else CrimsonError,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToFinance
                        )
                    } else if (capabilities.canOperatePos) {
                        KpiMetricCard(
                            title = "Retail Sales",
                            value = FormatUtils.formatKes(salesRev),
                            subtitle = "${snapshot.sales.count { !it.voided }} completed receipts",
                            icon = Icons.Default.ShoppingCart,
                            accentColor = EmeraldPrimary,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToPos
                        )
                        if (capabilities.canManageInventory) {
                            KpiMetricCard(
                                title = "Inventory SKUs",
                                value = "${snapshot.inventory.size}",
                                subtitle = "${snapshot.lowStockItems.size} low stock alerts",
                                icon = Icons.Default.Inventory2,
                                accentColor = CobaltAccent,
                                modifier = Modifier.weight(1f),
                                onClick = onNavigateToInventory
                            )
                        } else {
                            val openTasks = snapshot.tasks.count { it.status != "done" }
                            KpiMetricCard(
                                title = "Active Tasks",
                                value = "$openTasks",
                                subtitle = "${snapshot.overdueTasksCount} overdue",
                                icon = Icons.Default.TaskAlt,
                                accentColor = CobaltAccent,
                                modifier = Modifier.weight(1f),
                                onClick = onNavigateToTasks
                            )
                        }
                    } else {
                        KpiMetricCard(
                            title = "Inventory SKUs",
                            value = "${snapshot.inventory.size}",
                            subtitle = "${snapshot.lowStockItems.size} low stock alerts",
                            icon = Icons.Default.Inventory2,
                            accentColor = CobaltAccent,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToInventory
                        )
                        KpiMetricCard(
                            title = "Pending Alerts",
                            value = "${snapshot.pendingApprovalsCount + snapshot.lowStockItems.size + snapshot.overdueTasksCount}",
                            subtitle = "${snapshot.pendingApprovalsCount} approvals • ${snapshot.overdueTasksCount} overdue",
                            icon = Icons.Default.NotificationsActive,
                            accentColor = if (snapshot.pendingApprovalsCount + snapshot.overdueTasksCount > 0) AmberWarning else EmeraldPrimary,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToApprovals
                        )
                    }
                }

                if (capabilities.canManagePoultry || capabilities.canManageCropsAndPlots || capabilities.canViewFinancials) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMetricCard(
                            title = "Poultry Flocks",
                            value = "$totalLiveBirds birds",
                            subtitle = "$totalUsableEggs usable eggs logged",
                            icon = Icons.Default.Egg,
                            accentColor = AmberWarning,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToPoultry
                        )
                        KpiMetricCard(
                            title = "Active Crops",
                            value = "${activeCrops.size} cycles",
                            subtitle = "${snapshot.plots.size} plots registered",
                            icon = Icons.Default.Agriculture,
                            accentColor = EmeraldPrimary,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToCrops
                        )
                    }
                } else if (capabilities.canManageCustomers) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val retailUnits = snapshot.inventory.sumOf { it.retailQty }
                        KpiMetricCard(
                            title = "Retail Shop Stock",
                            value = "${retailUnits.toInt()} units",
                            subtitle = "${snapshot.inventory.count { it.retailQty > 0 }} items on shelf",
                            icon = Icons.Default.ShoppingCart,
                            accentColor = CobaltAccent,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToPos
                        )
                        KpiMetricCard(
                            title = "Customer Credit Due",
                            value = FormatUtils.formatKes(snapshot.wallets.receivablesKes),
                            subtitle = "${snapshot.customers.size} registered customers",
                            icon = Icons.Default.AccountBalanceWallet,
                            accentColor = AmberWarning,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToFinance
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (capabilities.canManageInventory) {
                        KpiMetricCard(
                            title = "Inventory Value",
                            value = FormatUtils.formatKes(snapshot.wallets.inventoryValuationKes),
                            subtitle = "${snapshot.inventory.size} tracked SKUs",
                            icon = Icons.Default.Inventory2,
                            accentColor = CobaltAccent,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToInventory
                        )
                    } else {
                        val readyCount = snapshot.inventory.count { it.retailQty > 0 }
                        KpiMetricCard(
                            title = "Shop Products",
                            value = "$readyCount SKUs",
                            subtitle = "Ready for retail POS",
                            icon = Icons.Default.Inventory2,
                            accentColor = CobaltAccent,
                            modifier = Modifier.weight(1f),
                            onClick = onNavigateToPos
                        )
                    }
                    KpiMetricCard(
                        title = "Pending Alerts",
                        value = "${snapshot.pendingApprovalsCount + snapshot.lowStockItems.size + snapshot.overdueTasksCount}",
                        subtitle = "${snapshot.pendingApprovalsCount} approvals • ${snapshot.overdueTasksCount} overdue",
                        icon = Icons.Default.NotificationsActive,
                        accentColor = if (snapshot.pendingApprovalsCount + snapshot.overdueTasksCount > 0) AmberWarning else EmeraldPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToApprovals
                    )
                }
            }
        }

        // Real Analytics & Daily Cash Flow (only shown with financial P&L rights)
        if (capabilities.canViewFinancials) {
            item {
                DailyCashFlowSummaryCard(
                    summary = dailyCashFlow,
                    onClick = onNavigateToFinance
                )
            }
            item {
                CashflowChannelBar(wallets = snapshot.wallets)
            }
            item {
                DepartmentPnlChart(pnl = snapshot.consolidatedPnl)
            }
        }

        // Actionable Live Notifications / Operational Alerts
        item {
            SectionHeader(
                title = "Live Alerts & Reminders",
                subtitle = "Derived from inventory thresholds, approval queue, and task deadlines"
            )
        }

        val visibleLowStock = if (capabilities.canManageInventory) snapshot.lowStockItems else emptyList()
        if (visibleLowStock.isEmpty() && snapshot.pendingApprovalsCount == 0 && snapshot.overdueTasksCount == 0) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.TaskAlt,
                    title = "All Clear",
                    description = "No low-stock warnings, pending approvals, or overdue farm tasks right now.",
                    actionLabel = "View Tasks",
                    onAction = onNavigateToTasks
                )
            }
        } else {
            if (snapshot.pendingApprovalsCount > 0) {
                item {
                    AlertBannerCard(
                        title = "${snapshot.pendingApprovalsCount} Approval Request(s) Pending",
                        subtitle = "Expenses or stock adjustments waiting for Owner/Manager review.",
                        color = AmberWarning,
                        icon = Icons.Default.Approval,
                        onClick = onNavigateToApprovals
                    )
                }
            }
            if (visibleLowStock.isNotEmpty()) {
                item {
                    val names = visibleLowStock.take(3).joinToString(", ") { "${it.name} (${it.totalQty})" }
                    AlertBannerCard(
                        title = "${visibleLowStock.size} Low Stock Item(s)",
                        subtitle = names,
                        color = CrimsonError,
                        icon = Icons.Default.WarningAmber,
                        onClick = onNavigateToInventory
                    )
                }
            }
            if (snapshot.overdueTasksCount > 0) {
                item {
                    AlertBannerCard(
                        title = "${snapshot.overdueTasksCount} Overdue Task(s)",
                        subtitle = "Open Tasks & Calendar to complete or reschedule.",
                        color = CobaltAccent,
                        icon = Icons.Default.TaskAlt,
                        onClick = onNavigateToTasks
                    )
                }
            }
        }

        item { Spacer(Modifier.size(20.dp)) }
    }
}

@Composable
private fun AlertBannerCard(
    title: String,
    subtitle: String,
    color: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.08f)),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = color)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = color)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
