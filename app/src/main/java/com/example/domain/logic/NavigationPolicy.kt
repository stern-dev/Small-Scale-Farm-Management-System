package com.example.domain.logic

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.viewmodel.WorkspaceState

enum class RootSessionRoute(val route: String) {
    AUTH("root/auth"),
    LOADING("root/loading"),
    ERROR("root/error"),
    WORKSPACE_SETUP("root/workspace_setup"),
    ACCESS_DISABLED("root/access_disabled"),
    SHELL("root/shell")
}

enum class TopSection(val route: String, val label: String, val icon: ImageVector) {
    OVERVIEW("overview", "Overview", Icons.Default.Dashboard),
    POS("pos", "POS Shop", Icons.Default.PointOfSale),
    FARM_OPS("farm_ops?tab={tab}", "Farm Ops", Icons.Default.Agriculture),
    INVENTORY("inventory", "Inventory", Icons.Default.Inventory2),
    MORE("more_hub", "More", Icons.Default.Menu)
}

object ShellRoutes {
    const val OVERVIEW = "overview"
    const val POS = "pos"
    const val FARM_OPS_PATTERN = "farm_ops?tab={tab}"
    const val INVENTORY = "inventory"
    const val MORE_HUB = "more_hub"
    const val MORE_FINANCE_PATTERN = "more_finance?tab={tab}"
    const val MORE_APPROVALS_PATTERN = "more_approvals?tab={tab}"
    const val MORE_ADMIN_PATTERN = "more_admin?tab={tab}"
    const val MORE_ACTIVITY_LOG = "more_activity_log"

    fun farmOps(tab: Int = 0): String = "farm_ops?tab=$tab"
    fun moreFinance(tab: Int = 0): String = "more_finance?tab=$tab"
    fun moreApprovals(tab: Int = 0): String = "more_approvals?tab=$tab"
    fun moreAdmin(tab: Int = 0): String = "more_admin?tab=$tab"
}

enum class MoreModuleKey {
    FINANCE_CONTACTS,
    APPROVALS,
    TASKS,
    REPORTS_AUDIT,
    ACTIVITY_LOG,
    TEAM_WORKSPACES
}

object NavigationPolicy {

    fun resolveRootSessionRoute(
        isSignedIn: Boolean,
        workspaceState: WorkspaceState
    ): RootSessionRoute {
        if (!isSignedIn) return RootSessionRoute.AUTH
        return when (workspaceState) {
            is WorkspaceState.Loading -> RootSessionRoute.LOADING
            is WorkspaceState.Error -> RootSessionRoute.ERROR
            is WorkspaceState.Ready -> {
                val activeFarm = workspaceState.activeFarm
                val member = workspaceState.currentMember
                when {
                    activeFarm == null || member == null -> RootSessionRoute.WORKSPACE_SETUP
                    !member.active -> RootSessionRoute.ACCESS_DISABLED
                    else -> RootSessionRoute.SHELL
                }
            }
        }
    }

    fun visibleTopSections(capabilities: RoleCapabilities): List<TopSection> {
        return buildList {
            add(TopSection.OVERVIEW)
            if (capabilities.canOperatePos) {
                add(TopSection.POS)
            }
            if (capabilities.canManagePoultry || capabilities.canManageCropsAndPlots) {
                add(TopSection.FARM_OPS)
            }
            if (capabilities.canManageInventory) {
                add(TopSection.INVENTORY)
            }
            add(TopSection.MORE)
        }
    }

    fun visibleMoreModules(capabilities: RoleCapabilities): List<MoreModuleKey> {
        return buildList {
            if (canAccessFinanceOrContacts(capabilities)) {
                add(MoreModuleKey.FINANCE_CONTACTS)
            }
            add(MoreModuleKey.APPROVALS)
            add(MoreModuleKey.TASKS)
            if (capabilities.canExportReports || capabilities.canViewAuditLogs) {
                add(MoreModuleKey.REPORTS_AUDIT)
            }
            if (capabilities.canViewAuditLogs) {
                add(MoreModuleKey.ACTIVITY_LOG)
            }
            add(MoreModuleKey.TEAM_WORKSPACES)
        }
    }

    fun canAccessFinanceOrContacts(capabilities: RoleCapabilities): Boolean {
        return capabilities.canViewFinancials ||
            capabilities.canManageCustomers ||
            capabilities.canManageSuppliers ||
            capabilities.canManagePurchases
    }

    fun defaultFinanceTab(capabilities: RoleCapabilities): Int {
        return if (capabilities.canViewFinancials) 0 else 2
    }

    fun defaultAdminTab(capabilities: RoleCapabilities): Int {
        return if (capabilities.canExportReports || capabilities.canViewAuditLogs) 0 else 2
    }

    fun isShellRouteAllowed(
        routePattern: String?,
        tabArg: Int,
        capabilities: RoleCapabilities
    ): Boolean {
        if (routePattern.isNullOrBlank()) return true
        return when {
            routePattern == ShellRoutes.OVERVIEW -> true
            routePattern == ShellRoutes.POS -> capabilities.canOperatePos
            routePattern.startsWith("farm_ops") ->
                capabilities.canManagePoultry || capabilities.canManageCropsAndPlots
            routePattern == ShellRoutes.INVENTORY -> capabilities.canManageInventory
            routePattern == ShellRoutes.MORE_HUB -> true
            routePattern.startsWith("more_approvals") -> true
            routePattern.startsWith("more_finance") -> canAccessFinanceOrContacts(capabilities)
            routePattern == ShellRoutes.MORE_ACTIVITY_LOG -> capabilities.canViewAuditLogs
            routePattern.startsWith("more_admin") -> {
                if (tabArg == 2) true
                else capabilities.canExportReports || capabilities.canViewAuditLogs
            }
            else -> false
        }
    }

    fun sectionForRoute(routePattern: String?): TopSection {
        return when {
            routePattern == ShellRoutes.POS -> TopSection.POS
            routePattern?.startsWith("farm_ops") == true -> TopSection.FARM_OPS
            routePattern == ShellRoutes.INVENTORY -> TopSection.INVENTORY
            routePattern == ShellRoutes.MORE_HUB ||
                routePattern?.startsWith("more_") == true -> TopSection.MORE
            else -> TopSection.OVERVIEW
        }
    }

    fun titleForRoute(routePattern: String?, tabArg: Int, capabilities: RoleCapabilities): String {
        return when {
            routePattern?.startsWith("more_finance") == true ->
                if (capabilities.canViewFinancials) "Finance & Contacts" else "Customer Contacts"
            routePattern?.startsWith("more_approvals") == true -> "Approvals & Tasks"
            routePattern == ShellRoutes.MORE_ACTIVITY_LOG -> "Activity Log"
            routePattern?.startsWith("more_admin") == true ->
                if (tabArg == 2 || (!capabilities.canExportReports && !capabilities.canViewAuditLogs)) {
                    "Team & Workspaces"
                } else {
                    "Reports, Audit & Team"
                }
            else -> sectionForRoute(routePattern).label
        }
    }
}
