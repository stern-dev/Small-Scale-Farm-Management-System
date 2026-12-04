package com.example.domain.logic

import com.example.domain.model.Farm
import com.example.domain.model.StaffRole

data class RoleCapabilities(
    val role: StaffRole,
    val canManageStaff: Boolean,
    val canManagePoultry: Boolean,
    val canManageCropsAndPlots: Boolean,
    val canManageInventory: Boolean,
    val canTransferStock: Boolean,
    val canOperatePos: Boolean,
    val canVoidSale: Boolean,
    val maxPosDiscountPercent: Double,
    val canManagePurchases: Boolean,
    val canManageSuppliers: Boolean,
    val canManageCustomers: Boolean,
    val canRecordDirectExpense: Boolean,
    val directExpenseLimitKes: Double,
    val canViewFinancials: Boolean,
    val canViewAuditLogs: Boolean,
    val canApproveRequests: Boolean,
    val canSelfApprove: Boolean,
    val canExportReports: Boolean
)

object RolePolicy {
    fun capabilitiesFor(role: StaffRole, farm: Farm? = null): RoleCapabilities = when (role) {
        StaffRole.OWNER -> RoleCapabilities(
            role = role,
            canManageStaff = true,
            canManagePoultry = true,
            canManageCropsAndPlots = true,
            canManageInventory = true,
            canTransferStock = true,
            canOperatePos = true,
            canVoidSale = true,
            maxPosDiscountPercent = 100.0,
            canManagePurchases = true,
            canManageSuppliers = true,
            canManageCustomers = true,
            canRecordDirectExpense = true,
            directExpenseLimitKes = Double.MAX_VALUE,
            canViewFinancials = true,
            canViewAuditLogs = true,
            canApproveRequests = true,
            canSelfApprove = true,
            canExportReports = true
        )
        StaffRole.MANAGER -> RoleCapabilities(
            role = role,
            canManageStaff = true,
            canManagePoultry = true,
            canManageCropsAndPlots = true,
            canManageInventory = true,
            canTransferStock = true,
            canOperatePos = true,
            canVoidSale = true,
            maxPosDiscountPercent = farm?.managerMaxDiscountPercent?.coerceIn(0.0, 100.0) ?: 25.0,
            canManagePurchases = true,
            canManageSuppliers = true,
            canManageCustomers = true,
            canRecordDirectExpense = true,
            directExpenseLimitKes = farm?.managerDirectExpenseLimitKes?.coerceIn(0.0, 10_000_000.0) ?: 25_000.0,
            canViewFinancials = true,
            canViewAuditLogs = true,
            canApproveRequests = true,
            canSelfApprove = false,
            canExportReports = true
        )
        StaffRole.SUPERVISOR -> RoleCapabilities(
            role = role,
            canManageStaff = false,
            canManagePoultry = true,
            canManageCropsAndPlots = true,
            canManageInventory = true,
            canTransferStock = true,
            canOperatePos = false,
            canVoidSale = false,
            maxPosDiscountPercent = 0.0,
            canManagePurchases = false,
            canManageSuppliers = false,
            canManageCustomers = false,
            canRecordDirectExpense = false,
            directExpenseLimitKes = 0.0,
            canViewFinancials = false,
            canViewAuditLogs = false,
            canApproveRequests = false,
            canSelfApprove = false,
            canExportReports = false
        )
        StaffRole.CASHIER -> RoleCapabilities(
            role = role,
            canManageStaff = false,
            canManagePoultry = false,
            canManageCropsAndPlots = false,
            canManageInventory = false,
            canTransferStock = false,
            canOperatePos = true,
            canVoidSale = false,
            maxPosDiscountPercent = 5.0,
            canManagePurchases = false,
            canManageSuppliers = false,
            canManageCustomers = true,
            canRecordDirectExpense = false,
            directExpenseLimitKes = 0.0,
            canViewFinancials = false,
            canViewAuditLogs = false,
            canApproveRequests = false,
            canSelfApprove = false,
            canExportReports = false
        )
        StaffRole.ACCOUNTANT -> RoleCapabilities(
            role = role,
            canManageStaff = false,
            canManagePoultry = false,
            canManageCropsAndPlots = false,
            canManageInventory = true,
            canTransferStock = true,
            canOperatePos = false,
            canVoidSale = false,
            maxPosDiscountPercent = 0.0,
            canManagePurchases = true,
            canManageSuppliers = true,
            canManageCustomers = true,
            canRecordDirectExpense = true,
            directExpenseLimitKes = 50_000.0,
            canViewFinancials = true,
            canViewAuditLogs = true,
            canApproveRequests = false,
            canSelfApprove = false,
            canExportReports = true
        )
    }
}
