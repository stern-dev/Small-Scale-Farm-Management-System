package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.domain.logic.RolePolicy
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.StaffRole
import com.example.ui.components.FilterChipRow
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoTextStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActiveRbacSummaryCard(
    member: FarmMember,
    farm: Farm,
    capabilities: RoleCapabilities,
    modifier: Modifier = Modifier
) {
    val role = member.staffRole()
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("rbac_summary_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = EmeraldPrimary)
                    Column {
                        Text(
                            text = "Active Google Role & Permissions",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${member.displayName} • ${member.email}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(role.label.uppercase(), EmeraldPrimary)
            }

            HorizontalDivider()

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PermissionBadge(
                    label = if (capabilities.canOperatePos) {
                        "POS Max Discount: ${FormatUtils.formatPercent(capabilities.maxPosDiscountPercent)}"
                    } else {
                        "POS Terminal: Restricted"
                    },
                    granted = capabilities.canOperatePos
                )
                PermissionBadge(
                    label = when {
                        role == StaffRole.OWNER -> "Direct Expense: Unlimited"
                        capabilities.canRecordDirectExpense ->
                            "Direct Expense: ${FormatUtils.formatKes(capabilities.directExpenseLimitKes)}"
                        else -> "Direct Expense: Approval Only"
                    },
                    granted = capabilities.canRecordDirectExpense
                )
                PermissionBadge(
                    label = if (capabilities.canManagePoultry || capabilities.canManageCropsAndPlots) {
                        "Farm Ops & Harvests"
                    } else {
                        "Farm Ops: Read Only"
                    },
                    granted = capabilities.canManagePoultry || capabilities.canManageCropsAndPlots
                )
                PermissionBadge(
                    label = if (capabilities.canApproveRequests) "Approve Requests" else "Approve: Restricted",
                    granted = capabilities.canApproveRequests
                )
                PermissionBadge(
                    label = if (capabilities.canVoidSale) "Void POS Sales" else "Void Sales: Restricted",
                    granted = capabilities.canVoidSale
                )
                PermissionBadge(
                    label = if (capabilities.canViewFinancials) "Accounting & Exports" else "Financials: Hidden",
                    granted = capabilities.canViewFinancials
                )
                PermissionBadge(
                    label = if (capabilities.canManageStaff) "Pre-Register Staff" else "Team Admin: Restricted",
                    granted = capabilities.canManageStaff
                )
            }
            Text(
                text = "Workspace: ${farm.name} (${farm.currency})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PermissionBadge(
    label: String,
    granted: Boolean
) {
    Surface(
        color = if (granted) EmeraldPrimary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(
            1.dp,
            if (granted) EmeraldPrimary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Lock,
                contentDescription = null,
                tint = if (granted) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = if (granted) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ManagerLimitsPolicyCard(
    farm: Farm,
    isOwner: Boolean,
    isBusy: Boolean,
    onEditClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("manager_limits_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, CobaltAccent.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = CobaltAccent)
                    Column {
                        Text(
                            text = "Farm Manager Authority Limits",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isOwner) {
                                "Owner-configured thresholds applied to Farm Managers"
                            } else {
                                "Configured by Farm Owner for this workspace"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isOwner) {
                    OutlinedButton(
                        onClick = onEditClick,
                        enabled = !isBusy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_manager_limits_button")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Edit Limits")
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Direct Expense Cap",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = FormatUtils.formatKes(farm.managerDirectExpenseLimitKes),
                        style = MonoTextStyle.copy(fontWeight = FontWeight.Bold)
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Max POS Discount",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = FormatUtils.formatPercent(farm.managerMaxDiscountPercent),
                        style = MonoTextStyle.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
fun EditManagerLimitsDialog(
    farm: Farm,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (expenseLimitKes: Double, discountPercent: Double) -> Unit
) {
    var expenseText by remember(farm.id) {
        mutableStateOf(farm.managerDirectExpenseLimitKes.toLong().toString())
    }
    var discountText by remember(farm.id) {
        mutableStateOf(farm.managerMaxDiscountPercent.toString().removeSuffix(".0"))
    }
    val parsedExpense = expenseText.toDoubleOrNull()
    val parsedDiscount = discountText.toDoubleOrNull()
    val isValid = parsedExpense != null && parsedExpense in 0.0..10_000_000.0 &&
        parsedDiscount != null && parsedDiscount in 0.0..100.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Farm Manager Policy Limits") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Set the direct expense ceiling (KES) and maximum POS discount (%) allowed for Farm Managers without Owner approval.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = expenseText,
                    onValueChange = { expenseText = it },
                    label = { Text("Direct Expense Limit (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manager_expense_limit_input")
                )
                OutlinedTextField(
                    value = discountText,
                    onValueChange = { discountText = it },
                    label = { Text("Max POS Discount (%)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manager_discount_limit_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsedExpense != null && parsedDiscount != null) {
                        onSave(parsedExpense, parsedDiscount)
                    }
                },
                enabled = !isBusy && isValid,
                modifier = Modifier.testTag("save_manager_limits_button")
            ) {
                Text("Save Limits")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun PreRegisterStaffDialog(
    farm: Farm,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (email: String, invitedName: String, role: StaffRole) -> Unit
) {
    var invitedName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(StaffRole.CASHIER) }
    val assignableRoles = StaffRole.entries.filter { it != StaffRole.OWNER }
    val previewCaps = remember(role, farm) { RolePolicy.capabilitiesFor(role, farm) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.PersonAdd, contentDescription = null, tint = EmeraldPrimary)
                Text("Pre-Register Staff Email")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Register a team member's Google account before their first login. Signing in with Google links them straight into ${farm.name}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = invitedName,
                    onValueChange = { invitedName = it },
                    label = { Text("Staff Full Name (Optional)") },
                    placeholder = { Text("e.g., Grace Wanjiku") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preregister_name_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Google Account Email") },
                    placeholder = { Text("staff@gmail.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preregister_email_input")
                )
                Text(
                    text = "Assign Role",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FilterChipRow(assignableRoles, role, { it.label }, { role = it })

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = buildRoleSummaryText(role, previewCaps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(email, invitedName, role) },
                enabled = !isBusy && email.trim().contains("@") && email.trim().length >= 3,
                modifier = Modifier.testTag("confirm_preregister_button")
            ) {
                Text("Pre-Register")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun buildRoleSummaryText(role: StaffRole, caps: RoleCapabilities): String = when (role) {
    StaffRole.OWNER -> "Full unrestricted control across all departments, finance, staff & policy limits."
    StaffRole.MANAGER -> "Manages operations, pre-registers staff, approves requests (no self-approval), up to ${FormatUtils.formatKes(caps.directExpenseLimitKes)} expense & ${FormatUtils.formatPercent(caps.maxPosDiscountPercent)} POS discount."
    StaffRole.SUPERVISOR -> "Runs Poultry, Crops, Plots & Shared Inventory transfers. Financial reports & POS restricted."
    StaffRole.CASHIER -> "Operates Retail POS checkout (up to ${FormatUtils.formatPercent(caps.maxPosDiscountPercent)} discount) & customer credit balances."
    StaffRole.ACCOUNTANT -> "Manages Accounting P&L, purchases, suppliers, exports, Audit Trail & expenses up to ${FormatUtils.formatKes(caps.directExpenseLimitKes)}."
}
