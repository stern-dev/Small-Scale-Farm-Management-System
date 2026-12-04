package com.example.ui.screens

import android.Manifest
import android.os.Build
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Approval
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.ApprovalRequest
import com.example.domain.model.ApprovalStatus
import com.example.domain.model.ApprovalType
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.StockLocation
import com.example.domain.model.TaskPriority
import com.example.domain.model.TaskStatus
import com.example.domain.notifications.NotificationHelper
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
fun ApprovalsTasksScreen(
    farm: Farm,
    member: FarmMember,
    members: List<FarmMember>,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    initialTab: Int = 0,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var activeTab by remember { mutableIntStateOf(initialTab) }
    LaunchedEffect(initialTab) { activeTab = initialTab }
    val tabs = listOf("Approvals (${snapshot.pendingApprovalsCount})", "Tasks & Reminders")

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(title) },
                    modifier = Modifier.testTag("gov_tab_$idx")
                )
            }
        }
        when (activeTab) {
            0 -> ApprovalsTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
            1 -> TasksTab(farm, member, members, snapshot, isSubmitting, viewModel)
        }
    }
}

@Composable
private fun ApprovalsTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var statusFilter by remember { mutableStateOf<ApprovalStatus?>(null) }
    var showNewReq by remember { mutableStateOf(false) }
    var reviewTarget by remember { mutableStateOf<Pair<ApprovalRequest, Boolean>?>(null) }

    val filtered = remember(snapshot.approvals, statusFilter) {
        if (statusFilter == null) snapshot.approvals
        else snapshot.approvals.filter { it.status == statusFilter?.wire }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Approval Workflows",
                subtitle = "Expenses, stock adjustments & retail discounts",
                actionLabel = "+ New Request",
                onAction = { showNewReq = true }
            )
        }
        item {
            FilterChipRow(
                items = listOf<ApprovalStatus?>(null) + ApprovalStatus.entries,
                selected = statusFilter,
                label = { it?.label ?: "All" },
                onSelect = { statusFilter = it }
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Approval,
                    title = "No Approval Requests",
                    description = "Submit expense approvals, stock write-offs, or wholesale discount requests for Owner/Manager sign-off.",
                    actionLabel = "Submit Request",
                    onAction = { showNewReq = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { req ->
                val status = ApprovalStatus.fromWire(req.status)
                val statusColor = when (status) {
                    ApprovalStatus.PENDING -> AmberWarning
                    ApprovalStatus.APPROVED -> EmeraldPrimary
                    ApprovalStatus.REJECTED -> CrimsonError
                }
                val canReviewThis = status == ApprovalStatus.PENDING &&
                    capabilities.canApproveRequests &&
                    (capabilities.canSelfApprove || req.requestedByUid != member.uid)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(req.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StatusPill(status.label.uppercase(), statusColor)
                        }
                        Text(
                            "${ApprovalType.fromWire(req.requestType).label} • ${Department.fromWire(req.department).label} • By ${req.requestedByName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (req.details.isNotBlank()) {
                            Text(req.details, style = MaterialTheme.typography.bodySmall)
                        }
                        if (req.amountKes > 0.0) {
                            Text(FormatUtils.formatKes(req.amountKes), style = MonoTextStyle.copy(fontWeight = FontWeight.Bold), color = CobaltAccent)
                        }
                        if (!req.reviewedByName.isNullOrBlank()) {
                            Text(
                                "Reviewed by ${req.reviewedByName}${req.reviewNote?.takeIf { it.isNotBlank() }?.let { ": \"$it\"" } ?: ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor
                            )
                        }
                        if (canReviewThis) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { reviewTarget = req to false },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonError),
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                ) { Text("Reject") }
                                Button(
                                    onClick = { reviewTarget = req to true },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                ) { Text("Approve") }
                            }
                        } else if (status == ApprovalStatus.PENDING && capabilities.canApproveRequests && req.requestedByUid == member.uid && !capabilities.canSelfApprove) {
                            Text(
                                "Awaiting Owner review (Managers cannot self-approve).",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarning
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showNewReq) {
        NewApprovalDialog(
            inventory = snapshot.inventory,
            isSubmitting = isSubmitting,
            onDismiss = { showNewReq = false },
            onSubmit = { type, dept, title, details, amt, item, loc, delta, ch, code ->
                viewModel.submitApprovalRequest(
                    farm = farm,
                    actor = member,
                    type = type,
                    dept = dept,
                    title = title,
                    details = details,
                    amountKes = amt,
                    targetItemId = item?.id,
                    targetDept = loc,
                    qtyDelta = delta,
                    channel = ch,
                    mpesaCode = code
                )
                showNewReq = false
            }
        )
    }

    reviewTarget?.let { (req, approve) ->
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = { Text(if (approve) "Approve & Execute Request" else "Reject Request") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(req.title, style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Reviewer Note") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.reviewApproval(farm, member, req, approve, note)
                        reviewTarget = null
                    },
                    enabled = !isSubmitting
                ) { Text(if (approve) "Confirm Approval" else "Confirm Reject") }
            },
            dismissButton = { TextButton(onClick = { reviewTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun TasksTab(
    farm: Farm,
    member: FarmMember,
    members: List<FarmMember>,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    val context = LocalContext.current
    var filterStatus by remember { mutableStateOf<TaskStatus?>(null) }
    var showNewTask by remember { mutableStateOf(false) }

    val filtered = remember(snapshot.tasks, filterStatus) {
        if (filterStatus == null) snapshot.tasks
        else snapshot.tasks.filter { it.status == filterStatus?.wire }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Tasks, Calendar & Reminders",
                subtitle = "${snapshot.overdueTasksCount} overdue task(s)",
                actionLabel = "+ New Task",
                onAction = { showNewTask = true }
            )
        }
        item {
            FilterChipRow(
                items = listOf<TaskStatus?>(null) + TaskStatus.entries,
                selected = filterStatus,
                label = { it?.label ?: "All" },
                onSelect = { filterStatus = it }
            )
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.TaskAlt,
                    title = "No Scheduled Tasks",
                    description = "Assign vaccinations, weeding, restocking, or shop reconciliations with due dates and optional device reminders.",
                    actionLabel = "Schedule Task",
                    onAction = { showNewTask = true }
                )
            }
        } else {
            items(filtered, key = { it.id }) { task ->
                val status = TaskStatus.fromWire(task.status)
                val now = System.currentTimeMillis()
                val overdue = status != TaskStatus.COMPLETED && task.dueDateMillis < now
                val badgeColor = when {
                    overdue -> CrimsonError
                    status == TaskStatus.COMPLETED -> EmeraldPrimary
                    status == TaskStatus.IN_PROGRESS -> CobaltAccent
                    else -> AmberWarning
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(task.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StatusPill(if (overdue) "OVERDUE" else status.label.uppercase(), badgeColor)
                        }
                        Text(
                            "${Department.fromWire(task.department).label} • Assigned: ${task.assignedToName} • Due: ${FormatUtils.formatDate(task.dueDateMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (task.notes.isNotBlank()) {
                            Text(task.notes, style = MaterialTheme.typography.bodySmall)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            StatusPill("PRIORITY: ${TaskPriority.fromWire(task.priority).label.uppercase()}", CobaltAccent)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (status == TaskStatus.PENDING) {
                                    OutlinedButton(
                                        onClick = { viewModel.updateTaskStatus(farm, member, task, TaskStatus.IN_PROGRESS) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) { Text("Start") }
                                }
                                if (status != TaskStatus.COMPLETED) {
                                    Button(
                                        onClick = { viewModel.updateTaskStatus(farm, member, task, TaskStatus.COMPLETED) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) { Text("Complete") }
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showNewTask) {
        var title by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var dept by remember { mutableStateOf(Department.GENERAL_FARM) }
        var assignee by remember { mutableStateOf(members.firstOrNull() ?: member) }
        var dueDays by remember { mutableStateOf("1") }
        var priority by remember { mutableStateOf(TaskPriority.MEDIUM) }
        var reminderEnabled by remember { mutableStateOf(false) }

        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            reminderEnabled = granted
        }

        AlertDialog(
            onDismissRequest = { showNewTask = false },
            title = { Text("Schedule Farm Task") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Task Title") }, singleLine = true)
                    DropdownSelector("Department", Department.entries, dept, { it.label }, { dept = it })
                    DropdownSelector("Assign Staff", members.ifEmpty { listOf(member) }, assignee, { "${it.displayName} (${it.staffRole().label})" }, { assignee = it })
                    OutlinedTextField(
                        value = dueDays, onValueChange = { dueDays = it },
                        label = { Text("Due in (Days from today, e.g. 0, 1, 7)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    FilterChipRow(TaskPriority.entries, priority, { it.label }, { priority = it })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = reminderEnabled,
                            onCheckedChange = { checked ->
                                if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasNotificationPermission(context)) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    reminderEnabled = checked
                                }
                            }
                        )
                        Text("Send reminder notification")
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Checklist / Instructions") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val days = dueDays.toLongOrNull()?.coerceAtLeast(0L) ?: 1L
                        val dueMillis = System.currentTimeMillis() + days * 86_400_000L
                        viewModel.createTask(farm, member, title, notes, dept, assignee, dueMillis, priority, reminderEnabled)
                        if (reminderEnabled) {
                            NotificationHelper.sendOperationalAlert(
                                context,
                                (System.currentTimeMillis() % 100000).toInt(),
                                "MamaFarm Task Scheduled",
                                "$title assigned to ${assignee.displayName}"
                            )
                        }
                        showNewTask = false
                    },
                    enabled = !isSubmitting && title.isNotBlank()
                ) { Text("Schedule") }
            },
            dismissButton = { TextButton(onClick = { showNewTask = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun NewApprovalDialog(
    inventory: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (ApprovalType, Department, String, String, Double, InventoryItem?, StockLocation?, Double?, PaymentMethod?, String?) -> Unit
) {
    var type by remember { mutableStateOf(ApprovalType.EXPENSE) }
    var dept by remember { mutableStateOf(Department.GENERAL_FARM) }
    var title by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf(PaymentMethod.CASH) }
    var mpesaCode by remember { mutableStateOf("") }
    var targetItem by remember { mutableStateOf(inventory.firstOrNull()) }
    var targetLoc by remember { mutableStateOf(StockLocation.CENTRAL_STORE) }
    var qtyDelta by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Submit Approval Request") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChipRow(ApprovalType.entries, type, { it.label }, { type = it })
                DropdownSelector("Department", Department.entries, dept, { it.label }, { dept = it })
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Request Title") }, singleLine = true)
                if (type != ApprovalType.STOCK_ADJUSTMENT) {
                    OutlinedTextField(
                        value = amount, onValueChange = { amount = it },
                        label = { Text("Amount (KES)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    if (type == ApprovalType.EXPENSE) {
                        FilterChipRow(listOf(PaymentMethod.CASH, PaymentMethod.MPESA, PaymentMethod.BANK), channel, { it.label }, { channel = it })
                        if (channel == PaymentMethod.MPESA) {
                            OutlinedTextField(value = mpesaCode, onValueChange = { mpesaCode = it }, label = { Text("M-Pesa Code") }, singleLine = true)
                        }
                    }
                } else {
                    DropdownSelector("Inventory Item", inventory, targetItem, { it.name }, { targetItem = it })
                    DropdownSelector("Stock Location", StockLocation.entries, targetLoc, { it.label }, { targetLoc = it })
                    OutlinedTextField(
                        value = qtyDelta, onValueChange = { qtyDelta = it },
                        label = { Text("Qty Delta (e.g. -2 or +5)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
                OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("Justification / Details") })
            }
        },
        confirmButton = {
            val amtVal = amount.toDoubleOrNull() ?: 0.0
            val deltaVal = qtyDelta.toDoubleOrNull()
            val valid = !isSubmitting && title.isNotBlank() &&
                (type != ApprovalType.STOCK_ADJUSTMENT || (targetItem != null && (deltaVal ?: 0.0) != 0.0))
            Button(
                onClick = {
                    onSubmit(
                        type, dept, title, details, amtVal,
                        if (type == ApprovalType.STOCK_ADJUSTMENT) targetItem else null,
                        if (type == ApprovalType.STOCK_ADJUSTMENT) targetLoc else null,
                        if (type == ApprovalType.STOCK_ADJUSTMENT) deltaVal else null,
                        if (type == ApprovalType.EXPENSE) channel else null,
                        if (type == ApprovalType.EXPENSE && channel == PaymentMethod.MPESA) mpesaCode else null
                    )
                },
                enabled = valid
            ) { Text("Submit") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
