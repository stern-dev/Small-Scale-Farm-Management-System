package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBusiness
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import com.example.domain.export.ReportExportService
import com.example.domain.export.ReportKind
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmInvite
import com.example.domain.model.FarmMember
import com.example.domain.model.StaffRole
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FilterChipRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoTextStyle
import com.example.ui.viewmodel.FarmOperationalSnapshot
import com.example.ui.viewmodel.WorkspaceViewModel

@Composable
fun ReportsAuditTeamScreen(
    farm: Farm,
    farms: List<Farm>,
    member: FarmMember,
    members: List<FarmMember>,
    farmInvites: List<FarmInvite>,
    incomingInvites: List<FarmInvite>,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    initialTab: Int = 0,
    isWorkspaceBusy: Boolean,
    workspaceViewModel: WorkspaceViewModel,
    onExportMessage: (String) -> Unit,
    onSignOut: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(initialTab) }
    LaunchedEffect(initialTab) { activeTab = initialTab }
    val tabs = listOf("Reports", "Audit Trail", "Team & Workspace")

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(title, maxLines = 1) },
                    modifier = Modifier.testTag("admin_tab_$idx")
                )
            }
        }
        when (activeTab) {
            0 -> ReportsExportTab(farm, capabilities, snapshot, onExportMessage)
            1 -> AuditLogsTab(capabilities, snapshot)
            2 -> TeamWorkspaceTab(
                farm = farm,
                farms = farms,
                member = member,
                members = members,
                farmInvites = farmInvites,
                incomingInvites = incomingInvites,
                capabilities = capabilities,
                isBusy = isWorkspaceBusy,
                workspaceViewModel = workspaceViewModel,
                onSignOut = onSignOut
            )
        }
    }
}

@Composable
private fun ReportsExportTab(
    farm: Farm,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    onExportMessage: (String) -> Unit
) {
    if (!capabilities.canExportReports) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.Default.Assessment,
                title = "Report Exports Restricted",
                description = "Financial P&L and valuation exports are available to Owners, Farm Managers, and Accountants."
            )
        }
        return
    }

    val context = LocalContext.current
    var selectedKind by remember { mutableStateOf(ReportKind.FINANCIAL_PNL) }

    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val csv = ReportExportService.generateCsv(
                    kind = selectedKind,
                    farmName = farm.name,
                    pnl = snapshot.consolidatedPnl,
                    wallets = snapshot.wallets,
                    inventory = snapshot.inventory,
                    sales = snapshot.sales,
                    flocks = snapshot.flocks,
                    crops = snapshot.crops,
                    customers = snapshot.customers,
                    suppliers = snapshot.suppliers
                )
                context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
            }.onSuccess { onExportMessage("CSV exported cleanly.") }
                .onFailure { onExportMessage(it.localizedMessage ?: "CSV export failed.") }
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    ReportExportService.writePdfReport(
                        output = out,
                        kind = selectedKind,
                        farmName = farm.name,
                        pnl = snapshot.consolidatedPnl,
                        wallets = snapshot.wallets,
                        inventory = snapshot.inventory,
                        sales = snapshot.sales,
                        flocks = snapshot.flocks,
                        crops = snapshot.crops,
                        customers = snapshot.customers,
                        suppliers = snapshot.suppliers
                    )
                }
            }.onSuccess { onExportMessage("PDF report saved.") }
                .onFailure { onExportMessage(it.localizedMessage ?: "PDF export failed.") }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(title = "Reports & Exports", subtitle = "Real-time CSV & PDF documents from stored farm data")
        }
        item {
            FilterChipRow(
                items = ReportKind.entries,
                selected = selectedKind,
                label = { it.title },
                onSelect = { selectedKind = it }
            )
        }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { csvLauncher.launch("${selectedKind.fileSlug}.csv") },
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("export_csv_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CSV")
                }
                OutlinedButton(
                    onClick = { pdfLauncher.launch("${selectedKind.fileSlug}.pdf") },
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("export_pdf_button")
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save PDF")
                }
                Button(
                    onClick = {
                        val intent = ReportExportService.shareCacheFileIntent(
                            context = context,
                            fileName = "${selectedKind.fileSlug}.pdf",
                            mimeType = "application/pdf",
                            writer = { out ->
                                ReportExportService.writePdfReport(
                                    output = out,
                                    kind = selectedKind,
                                    farmName = farm.name,
                                    pnl = snapshot.consolidatedPnl,
                                    wallets = snapshot.wallets,
                                    inventory = snapshot.inventory,
                                    sales = snapshot.sales,
                                    flocks = snapshot.flocks,
                                    crops = snapshot.crops,
                                    customers = snapshot.customers,
                                    suppliers = snapshot.suppliers
                                )
                            }
                        )
                        context.startActivity(Intent.createChooser(intent, "Share ${selectedKind.title}"))
                    },
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("share_pdf_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share")
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Live Preview: ${selectedKind.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    when (selectedKind) {
                        ReportKind.FINANCIAL_PNL -> {
                            snapshot.consolidatedPnl.departments.forEach { d ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(d.department.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        FormatUtils.formatKes(d.netProfitKes),
                                        style = MonoTextStyle,
                                        color = if (d.netProfitKes >= 0) EmeraldPrimary else CrimsonError
                                    )
                                }
                            }
                            Text(
                                "Consolidated Net Profit: ${FormatUtils.formatKes(snapshot.consolidatedPnl.netProfitKes)}",
                                style = MonoTextStyle.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                        ReportKind.INVENTORY_VALUATION -> {
                            Text("SKUs Tracked: ${snapshot.inventory.size} • Valuation: ${FormatUtils.formatKes(snapshot.wallets.inventoryValuationKes)}", style = MonoTextStyle)
                            val byOrigin = BusinessCalculations.calculateInventoryValuationByOrigin(snapshot.inventory)
                            byOrigin.forEach { (dept, valKes) ->
                                if (valKes > 0.0) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${dept.label} Origin", style = MaterialTheme.typography.labelMedium, color = CobaltAccent)
                                        Text(FormatUtils.formatKes(valKes), style = MonoTextStyle, color = CobaltAccent)
                                    }
                                }
                            }
                            snapshot.inventory.take(12).forEach { i ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${i.name} (${i.totalQty} ${i.unit} • ${i.originDepartment().label})", style = MaterialTheme.typography.bodySmall)
                                    Text(FormatUtils.formatKes(i.totalQty * i.avgUnitCostKes), style = MonoTextStyle)
                                }
                            }
                        }
                        ReportKind.SALES_MPESA -> {
                            val active = snapshot.sales.filter { !it.voided }
                            Text("Receipts: ${active.size} • Revenue: ${FormatUtils.formatKes(active.sumOf { it.totalKes })}", style = MonoTextStyle)
                            snapshot.sales.take(12).forEach { s ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${s.receiptNumber} (${s.paymentMethod.uppercase()}${s.mpesaCode?.let { " $it" } ?: ""})", style = MaterialTheme.typography.bodySmall)
                                    Text(FormatUtils.formatKes(s.totalKes), style = MonoTextStyle)
                                }
                            }
                        }
                        ReportKind.PRODUCTION_REPORT -> {
                            Text("Flocks: ${snapshot.flocks.size} • Crop Cycles: ${snapshot.crops.size}", style = MaterialTheme.typography.bodyMedium)
                            snapshot.flocks.forEach { f ->
                                val harvestPart = if (f.totalBirdsHarvested > 0L) " • ${f.totalBirdsHarvested} harvested (${f.totalMeatYieldKg} kg)" else ""
                                Text("Flock ${f.name}: ${f.currentCount} birds • ${f.totalEggsUsable} usable eggs$harvestPart", style = MaterialTheme.typography.bodySmall)
                            }
                            snapshot.crops.forEach { c ->
                                Text("Crop ${c.cropName} (${c.plotName}): ${c.usableYieldQty} usable • Cost ${FormatUtils.formatKes(c.accumulatedCostKes)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        ReportKind.CONTACTS_AGING -> {
                            Text("Receivables: ${FormatUtils.formatKes(snapshot.wallets.receivablesKes)} • Payables: ${FormatUtils.formatKes(snapshot.wallets.payablesKes)}", style = MonoTextStyle)
                            snapshot.customers.filter { it.balanceDueKes > 0 }.forEach { c ->
                                Text("Customer ${c.name}: Due ${FormatUtils.formatKes(c.balanceDueKes)}", style = MaterialTheme.typography.bodySmall)
                            }
                            snapshot.suppliers.filter { it.balancePayableKes > 0 }.forEach { s ->
                                Text("Supplier ${s.name}: Payable ${FormatUtils.formatKes(s.balancePayableKes)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun AuditLogsTab(
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot
) {
    if (!capabilities.canViewAuditLogs) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.Default.Description,
                title = "Audit Trail Restricted",
                description = "Full system audit logs are visible to Owners, Farm Managers, and Accountants."
            )
        }
        return
    }

    var search by remember { mutableStateOf("") }
    var deptFilter by remember { mutableStateOf<Department?>(null) }

    val filtered = remember(snapshot.auditLogs, search, deptFilter) {
        snapshot.auditLogs.filter { log ->
            val deptOk = deptFilter == null || log.department == deptFilter?.wire
            val searchOk = search.isBlank() ||
                log.summary.contains(search, ignoreCase = true) ||
                log.action.contains(search, ignoreCase = true) ||
                log.actorName.contains(search, ignoreCase = true)
            deptOk && searchOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(title = "Immutable Audit Trail", subtitle = "${filtered.size} recorded event(s)")
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search action, actor, or summary") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            FilterChipRow(
                items = listOf<Department?>(null) + Department.entries,
                selected = deptFilter,
                label = { it?.label ?: "All" },
                onSelect = { deptFilter = it }
            )
        }
        items(filtered.take(80), key = { it.id }) { log ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatusPill(log.action, CobaltAccent)
                        Text(
                            log.createdAt?.toDate()?.time?.let { FormatUtils.formatDateTime(it) } ?: "Just now",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(log.summary, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${log.actorName} (${StaffRole.fromWire(log.actorRole).label}) • ${Department.fromWire(log.department).label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun TeamWorkspaceTab(
    farm: Farm,
    farms: List<Farm>,
    member: FarmMember,
    members: List<FarmMember>,
    farmInvites: List<FarmInvite>,
    incomingInvites: List<FarmInvite>,
    capabilities: RoleCapabilities,
    isBusy: Boolean,
    workspaceViewModel: WorkspaceViewModel,
    onSignOut: () -> Unit
) {
    var showInviteDialog by remember { mutableStateOf(false) }
    var showManagerLimitsDialog by remember { mutableStateOf(false) }
    var showNewFarmDialog by remember { mutableStateOf(false) }
    var editMemberTarget by remember { mutableStateOf<FarmMember?>(null) }
    val isOwner = farm.ownerUid == member.uid

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            ActiveRbacSummaryCard(
                member = member,
                farm = farm,
                capabilities = capabilities
            )
        }
        item {
            ManagerLimitsPolicyCard(
                farm = farm,
                isOwner = isOwner,
                isBusy = isBusy,
                onEditClick = { showManagerLimitsDialog = true }
            )
        }
        item {
            SectionHeader(
                title = "Active Team",
                subtitle = "${members.size} member(s) in ${farm.name}",
                actionLabel = if (capabilities.canManageStaff) "+ Pre-Register" else null,
                onAction = if (capabilities.canManageStaff) ({ showInviteDialog = true }) else null
            )
        }
        if (capabilities.canManageStaff && members.size > 1) {
            item {
                OutlinedButton(
                    onClick = { workspaceViewModel.syncTeamAccess(farm) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sync Workspace Records to Newly Joined Staff")
                }
            }
        }
        items(members, key = { it.uid }) { m ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(m.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(m.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                            StatusPill(m.staffRole().label.uppercase(), EmeraldPrimary)
                            if (!m.active) StatusPill("DISABLED", CrimsonError)
                        }
                    }
                    if (isOwner && m.uid != farm.ownerUid) {
                        OutlinedButton(
                            onClick = { editMemberTarget = m },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) { Text("Role") }
                    }
                }
            }
        }

        if (farmInvites.isNotEmpty()) {
            item { SectionHeader(title = "Pre-Registered Staff (Pending Login)") }
            items(farmInvites, key = { it.id }) { inv ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val titleText = if (!inv.invitedName.isNullOrBlank()) {
                                "${inv.invitedName} • ${inv.invitedEmail}"
                            } else {
                                inv.invitedEmail
                            }
                            Text(titleText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Role: ${StaffRole.fromWire(inv.role).label} • ${inv.status.uppercase()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (inv.status == "pending") AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (inv.status == "pending") {
                            TextButton(onClick = { workspaceViewModel.revokeInvite(inv.id) }) {
                                Text("Revoke", color = CrimsonError)
                            }
                        }
                    }
                }
            }
        }

        if (incomingInvites.isNotEmpty()) {
            item { SectionHeader(title = "Invitations for You") }
            items(incomingInvites, key = { it.id }) { inv ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(inv.farmName, style = MaterialTheme.typography.titleSmall)
                            Text("Role: ${StaffRole.fromWire(inv.role).label}", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { workspaceViewModel.acceptInvite(inv) }, enabled = !isBusy) {
                            Text("Join")
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Workspaces (${farms.size})",
                actionLabel = "+ New Farm",
                onAction = { showNewFarmDialog = true }
            )
        }
        items(farms, key = { it.id }) { f ->
            val isCurrent = f.id == farm.id
            Card(
                onClick = { if (!isCurrent) workspaceViewModel.switchFarm(f.id) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, if (isCurrent) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("${f.location.ifBlank { "Kenya" }} • ${f.memberUids.size} member(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (isCurrent) StatusPill("ACTIVE", EmeraldPrimary) else Text("Switch", color = CobaltAccent)
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onSignOut,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("team_sign_out_button")
            ) {
                Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sign Out")
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showInviteDialog) {
        PreRegisterStaffDialog(
            farm = farm,
            isBusy = isBusy,
            onDismiss = { showInviteDialog = false },
            onSubmit = { email, invitedName, role ->
                workspaceViewModel.inviteStaff(farm, email, invitedName, role, member)
                showInviteDialog = false
            }
        )
    }

    if (showManagerLimitsDialog && isOwner) {
        EditManagerLimitsDialog(
            farm = farm,
            isBusy = isBusy,
            onDismiss = { showManagerLimitsDialog = false },
            onSave = { expenseLimitKes, discountPercent ->
                workspaceViewModel.updateManagerPolicyLimits(farm, member, expenseLimitKes, discountPercent)
                showManagerLimitsDialog = false
            }
        )
    }

    if (showNewFarmDialog) {
        var name by remember { mutableStateOf("") }
        var location by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFarmDialog = false },
            title = { Text("Create New MamaFarm Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Farm Name") }, singleLine = true)
                    OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("County / Location") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        workspaceViewModel.createFarm(name, location)
                        showNewFarmDialog = false
                    },
                    enabled = !isBusy && name.trim().length >= 2
                ) {
                    Icon(Icons.Default.AddBusiness, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Create")
                }
            },
            dismissButton = { TextButton(onClick = { showNewFarmDialog = false }) { Text("Cancel") } }
        )
    }

    editMemberTarget?.let { target ->
        var role by remember { mutableStateOf(target.staffRole()) }
        var active by remember { mutableStateOf(target.active) }
        val editableRoles = StaffRole.entries.filter { it != StaffRole.OWNER }
        AlertDialog(
            onDismissRequest = { editMemberTarget = null },
            title = { Text("Edit Role — ${target.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChipRow(editableRoles, role, { it.label }, { role = it })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = active, onCheckedChange = { active = it })
                        Text("Account Active")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        workspaceViewModel.updateMemberRole(farm, target, role, active, member)
                        editMemberTarget = null
                    },
                    enabled = !isBusy
                ) { Text("Update Staff") }
            },
            dismissButton = { TextButton(onClick = { editMemberTarget = null }) { Text("Cancel") } }
        )
    }
}
