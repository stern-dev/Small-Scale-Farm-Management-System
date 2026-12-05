package com.example.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Approval
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.logic.MoreModuleKey
import com.example.domain.logic.NavigationPolicy
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.viewmodel.FarmOperationalSnapshot

@Composable
fun AccountWorkspaceMenu(
    farm: Farm,
    farms: List<Farm>,
    member: FarmMember,
    onSwitchFarm: (String) -> Unit,
    onOpenTeamWorkspace: () -> Unit,
    onSignOut: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.testTag("top_account_menu_button")
        ) {
            Icon(
                imageVector = Icons.Default.AccountCircle,
                contentDescription = "Account, role and farm workspace menu",
                tint = MaterialTheme.colorScheme.primary
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.testTag("top_account_menu_dropdown")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = member.displayName.ifBlank { member.email },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (member.email.isNotBlank()) {
                    Text(
                        text = member.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                StatusPill(member.staffRole().label.uppercase(), EmeraldPrimary)
            }

            HorizontalDivider()

            if (farms.size > 1) {
                Text(
                    text = "Switch Workspace",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                farms.forEach { targetFarm ->
                    val isCurrent = targetFarm.id == farm.id
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = targetFarm.name,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isCurrent) Icons.Default.Check else Icons.Default.SwapHoriz,
                                contentDescription = null,
                                tint = if (isCurrent) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            expanded = false
                            if (!isCurrent) {
                                onSwitchFarm(targetFarm.id)
                            }
                        },
                        modifier = Modifier.testTag("menu_switch_farm_${targetFarm.id}")
                    )
                }
                HorizontalDivider()
            }

            DropdownMenuItem(
                text = { Text("Workspaces & Account") },
                leadingIcon = {
                    Icon(Icons.Default.Group, contentDescription = null)
                },
                onClick = {
                    expanded = false
                    onOpenTeamWorkspace()
                },
                modifier = Modifier.testTag("menu_workspaces_item")
            )

            DropdownMenuItem(
                text = { Text("Sign Out", color = CrimsonError, fontWeight = FontWeight.SemiBold) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = null,
                        tint = CrimsonError
                    )
                },
                onClick = {
                    expanded = false
                    onSignOut()
                },
                modifier = Modifier.testTag("menu_sign_out_item")
            )
        }
    }
}

@Composable
fun MoreHubScreen(
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    onOpenFinance: (Int) -> Unit,
    onOpenApprovalsTasks: (Int) -> Unit,
    onOpenReportsAdmin: (Int) -> Unit,
    onOpenActivityLog: () -> Unit = {}
) {
    val visibleModules = remember(capabilities) {
        NavigationPolicy.visibleMoreModules(capabilities)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Modules for ${capabilities.role.label}",
                subtitle = "Role-scoped workflows and workspace tools"
            )
        }

        visibleModules.forEach { module ->
            when (module) {
                MoreModuleKey.FINANCE_CONTACTS -> item(key = "hub_finance") {
                    if (capabilities.canViewFinancials) {
                        HubNavCard(
                            title = "Accounting, Purchases & Contacts",
                            subtitle = "Cashbook wallets, P&L, supply purchases, customer receivables & supplier payables",
                            icon = Icons.Default.AccountBalanceWallet,
                            badge = null,
                            badgeColor = EmeraldPrimary,
                            testTag = "hub_finance_card",
                            onClick = { onOpenFinance(0) }
                        )
                    } else {
                        HubNavCard(
                            title = "Customer Contacts & Credit",
                            subtitle = "View registered customers and credit balances for retail checkout",
                            icon = Icons.Default.People,
                            badge = "Contacts",
                            badgeColor = EmeraldPrimary,
                            testTag = "hub_finance_card",
                            onClick = { onOpenFinance(2) }
                        )
                    }
                }

                MoreModuleKey.APPROVALS -> item(key = "hub_approvals") {
                    HubNavCard(
                        title = "Approval Workflows",
                        subtitle = if (capabilities.canApproveRequests) {
                            "Review pending expenses, stock adjustments & wholesale retail discounts"
                        } else {
                            "Submit expense or stock adjustment requests and track status"
                        },
                        icon = Icons.Default.Approval,
                        badge = if (snapshot.pendingApprovalsCount > 0) "${snapshot.pendingApprovalsCount} pending" else null,
                        badgeColor = AmberWarning,
                        testTag = "hub_approvals_card",
                        onClick = { onOpenApprovalsTasks(0) }
                    )
                }

                MoreModuleKey.TASKS -> item(key = "hub_tasks") {
                    HubNavCard(
                        title = "Tasks, Calendar & Reminders",
                        subtitle = "Operational assignments, due dates, priority queues & device reminders",
                        icon = Icons.Default.TaskAlt,
                        badge = if (snapshot.overdueTasksCount > 0) "${snapshot.overdueTasksCount} overdue" else null,
                        badgeColor = CobaltAccent,
                        testTag = "hub_tasks_card",
                        onClick = { onOpenApprovalsTasks(1) }
                    )
                }

                MoreModuleKey.REPORTS_AUDIT -> item(key = "hub_reports") {
                    HubNavCard(
                        title = "Reports, Exports & Audit Trail",
                        subtitle = "Generate CSV/PDF reports & inspect the immutable activity ledger",
                        icon = Icons.Default.Assessment,
                        badge = null,
                        badgeColor = CobaltAccent,
                        testTag = "hub_reports_card",
                        onClick = { onOpenReportsAdmin(0) }
                    )
                }

                MoreModuleKey.ACTIVITY_LOG -> item(key = "hub_activity_log") {
                    HubNavCard(
                        title = "Activity Log",
                        subtitle = "System-wide compliance ledger across Poultry, Crops, Shop & Finance with CSV/PDF export",
                        icon = Icons.Default.History,
                        badge = if (snapshot.auditLogs.isNotEmpty()) "${snapshot.auditLogs.size} events" else null,
                        badgeColor = CobaltAccent,
                        testTag = "hub_activity_log_card",
                        onClick = onOpenActivityLog
                    )
                }

                MoreModuleKey.TEAM_WORKSPACES -> item(key = "hub_team") {
                    HubNavCard(
                        title = if (capabilities.canManageStaff) {
                            "Team, Roles & Workspaces"
                        } else {
                            "Workspaces & Account"
                        },
                        subtitle = if (capabilities.canManageStaff) {
                            "Invite staff by Google email, assign roles, switch workspaces or sign out"
                        } else {
                            "View team directory, switch farm workspaces, check invites or sign out"
                        },
                        icon = Icons.Default.Group,
                        badge = null,
                        badgeColor = EmeraldPrimary,
                        testTag = "hub_team_card",
                        onClick = { onOpenReportsAdmin(2) }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HubNavCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badge: String?,
    badgeColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (badge != null) {
                StatusPill(badge.uppercase(), badgeColor)
            }
        }
    }
}
