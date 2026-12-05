package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StaffRole(val wire: String, val label: String) {
    OWNER("owner", "Owner"),
    MANAGER("manager", "Farm Manager"),
    SUPERVISOR("supervisor", "Supervisor"),
    CASHIER("cashier", "Shop Cashier"),
    ACCOUNTANT("accountant", "Accountant");

    companion object {
        fun fromWire(raw: String?): StaffRole =
            entries.firstOrNull { it.wire == raw } ?: CASHIER
    }
}

enum class BirdType(val wire: String, val label: String) {
    LAYERS("layers", "Layers"),
    BROILERS("broilers", "Broilers"),
    KIENYEJI("kienyeji", "Kienyeji");

    companion object {
        fun fromWire(raw: String?): BirdType =
            entries.firstOrNull { it.wire == raw } ?: LAYERS
    }
}

enum class Department(val wire: String, val label: String) {
    POULTRY("poultry", "Poultry"),
    CROPS("crops", "Crops"),
    RETAIL_SHOP("retail_shop", "Retail Shop"),
    GENERAL_FARM("general_farm", "General Farm");

    companion object {
        fun fromWire(raw: String?): Department =
            entries.firstOrNull { it.wire == raw } ?: GENERAL_FARM
    }
}

enum class StockLocation(val wire: String, val label: String) {
    CENTRAL_STORE("central_store", "Central Store"),
    POULTRY("poultry", "Poultry Unit"),
    CROPS("crops", "Crop Store"),
    RETAIL_SHOP("retail_shop", "Retail Shop");

    companion object {
        fun fromWire(raw: String?): StockLocation =
            entries.firstOrNull { it.wire == raw } ?: CENTRAL_STORE
    }
}

enum class InventoryCategory(val wire: String, val label: String) {
    EGGS("eggs", "Eggs"),
    CROP_PRODUCE("crop_produce", "Crop Produce"),
    MEAT("meat", "Poultry Meat"),
    FEED("feed", "Poultry Feed"),
    INPUTS("inputs", "Farm Inputs"),
    RETAIL_GOODS("retail_goods", "Retail Goods"),
    EQUIPMENT("equipment", "Equipment");

    fun defaultSourceDepartment(): Department = when (this) {
        EGGS, MEAT -> Department.POULTRY
        CROP_PRODUCE -> Department.CROPS
        RETAIL_GOODS -> Department.RETAIL_SHOP
        FEED, INPUTS, EQUIPMENT -> Department.GENERAL_FARM
    }

    companion object {
        fun fromWire(raw: String?): InventoryCategory =
            entries.firstOrNull { it.wire == raw } ?: RETAIL_GOODS
    }
}

enum class TransferReason(val wire: String, val label: String) {
    RESTOCK("restock", "Dept Restock"),
    AUTO_HARVEST_TO_RETAIL("auto_harvest_to_retail", "Auto-Transfer to Retail"),
    CROP_TO_POULTRY_FEED("crop_to_poultry_feed", "Crop -> Poultry Feed");

    companion object {
        fun fromWire(raw: String?): TransferReason =
            entries.firstOrNull { it.wire == raw } ?: RESTOCK
    }
}

enum class PaymentMethod(val wire: String, val label: String) {
    CASH("cash", "Cash"),
    MPESA("mpesa", "M-Pesa"),
    BANK("bank", "Bank"),
    CREDIT("credit", "Credit");

    companion object {
        fun fromWire(raw: String?): PaymentMethod =
            entries.firstOrNull { it.wire == raw } ?: CASH
    }
}

enum class ApprovalType(val wire: String, val label: String) {
    EXPENSE("expense", "Expense Approval"),
    STOCK_ADJUSTMENT("stock_adjustment", "Stock Adjustment"),
    RETAIL_DISCOUNT("retail_discount", "Retail Discount");

    companion object {
        fun fromWire(raw: String?): ApprovalType =
            entries.firstOrNull { it.wire == raw } ?: EXPENSE
    }
}

enum class ApprovalStatus(val wire: String, val label: String) {
    PENDING("pending", "Pending"),
    APPROVED("approved", "Approved"),
    REJECTED("rejected", "Rejected");

    companion object {
        fun fromWire(raw: String?): ApprovalStatus =
            entries.firstOrNull { it.wire == raw } ?: PENDING
    }
}

enum class TaskPriority(val wire: String, val label: String) {
    LOW("low", "Low"),
    MEDIUM("medium", "Medium"),
    HIGH("high", "High");

    companion object {
        fun fromWire(raw: String?): TaskPriority =
            entries.firstOrNull { it.wire == raw } ?: MEDIUM
    }
}

enum class TaskStatus(val wire: String, val label: String) {
    PENDING("pending", "Pending"),
    IN_PROGRESS("in_progress", "In Progress"),
    COMPLETED("completed", "Completed");

    companion object {
        fun fromWire(raw: String?): TaskStatus =
            entries.firstOrNull { it.wire == raw } ?: PENDING
    }
}

enum class CropStage(val wire: String, val label: String) {
    PLANTED("planted", "Planted"),
    GROWING("growing", "Growing"),
    HARVESTED("harvested", "Harvested"),
    CLOSED("closed", "Closed");

    fun nextActionLabel(): String? = when (this) {
        PLANTED -> "Mark Growing"
        GROWING, HARVESTED -> "Close & Release Plot"
        CLOSED -> null
    }

    fun nextExplicitStage(): CropStage? = when (this) {
        PLANTED -> GROWING
        GROWING, HARVESTED -> CLOSED
        CLOSED -> null
    }

    companion object {
        fun fromWire(raw: String?): CropStage =
            entries.firstOrNull { it.wire == raw } ?: PLANTED
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val activeFarmId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Farm(
    @DocumentId val id: String = "",
    val name: String = "",
    val location: String = "",
    val currency: String = "KES",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val managerDirectExpenseLimitKes: Double = 25_000.0,
    val managerMaxDiscountPercent: Double = 25.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FarmInvite(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val farmName: String = "",
    val farmOwnerUid: String = "",
    val invitedEmail: String = "",
    val invitedName: String? = null,
    val role: String = StaffRole.CASHIER.wire,
    val status: String = "pending",
    val invitedByUid: String = "",
    val invitedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FarmMember(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: String = StaffRole.CASHIER.wire,
    val active: Boolean = true,
    val inviteId: String? = null,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun staffRole(): StaffRole = StaffRole.fromWire(role)
}

@Keep
@IgnoreExtraProperties
data class Flock(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val name: String = "",
    val birdType: String = BirdType.LAYERS.wire,
    val houseName: String = "",
    val defaultProduceItemId: String? = null,
    val initialCount: Long = 0L,
    val currentCount: Long = 0L,
    val totalMortality: Long = 0L,
    val totalBirdsHarvested: Long = 0L,
    val totalMeatYieldKg: Double = 0.0,
    val totalEggsUsable: Long = 0L,
    val totalEggsRejected: Long = 0L,
    val totalFeedCostKes: Double = 0.0,
    val acquisitionCostKes: Double = 0.0,
    val status: String = "active",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PoultryLog(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val flockId: String = "",
    val flockName: String = "",
    val logType: String = "egg_collection",
    val eggsCollected: Long = 0L,
    val eggsRejected: Long = 0L,
    val usableEggs: Long = 0L,
    val birdsHarvested: Long = 0L,
    val dressedWeightKg: Double = 0.0,
    val produceInventoryItemId: String? = null,
    val inventoryCreditQty: Double = 0.0,
    val autoTransferredToRetail: Boolean = false,
    val feedItemId: String? = null,
    val feedSourceLocation: String? = null,
    val feedQty: Double = 0.0,
    val mortalityCount: Long = 0L,
    val costKes: Double = 0.0,
    val notes: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Plot(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val name: String = "",
    val acreage: Double = 0.0,
    val soilType: String = "",
    val irrigationSource: String = "",
    val status: String = "available",
    val activeCropId: String? = null,
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FarmingSeason(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val name: String = "",
    val startDateLabel: String = "",
    val endDateLabel: String = "",
    val status: String = "active",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CropCycle(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val cropName: String = "",
    val variety: String = "",
    val plotId: String = "",
    val plotName: String = "",
    val seasonId: String = "",
    val seasonName: String = "",
    val produceInventoryItemId: String? = null,
    val plantedDateLabel: String = "",
    val expectedHarvestLabel: String = "",
    val accumulatedCostKes: Double = 0.0,
    val harvestedGrossQty: Double = 0.0,
    val harvestedLossQty: Double = 0.0,
    val usableYieldQty: Double = 0.0,
    val status: String = "planted",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CropActivity(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val cropId: String = "",
    val cropName: String = "",
    val activityType: String = "input_usage",
    val inventoryItemId: String? = null,
    val quantityUsed: Double = 0.0,
    val costKes: Double = 0.0,
    val harvestGrossQty: Double = 0.0,
    val harvestLossQty: Double = 0.0,
    val usableYieldQty: Double = 0.0,
    val qualityGrade: String = "",
    val autoTransferredToRetail: Boolean = false,
    val sourceLocation: String? = null,
    val notes: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class InventoryItem(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val sku: String = "",
    val name: String = "",
    val category: String = InventoryCategory.RETAIL_GOODS.wire,
    val unit: String = "pcs",
    val sourceDepartment: String = Department.GENERAL_FARM.wire,
    val originBatchId: String? = null,
    val originLabel: String? = null,
    val centralStoreQty: Double = 0.0,
    val poultryQty: Double = 0.0,
    val cropQty: Double = 0.0,
    val retailQty: Double = 0.0,
    val totalQty: Double = 0.0,
    val avgUnitCostKes: Double = 0.0,
    val retailPriceKes: Double = 0.0,
    val reorderThreshold: Double = 5.0,
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun qtyIn(location: StockLocation): Double = when (location) {
        StockLocation.CENTRAL_STORE -> centralStoreQty
        StockLocation.POULTRY -> poultryQty
        StockLocation.CROPS -> cropQty
        StockLocation.RETAIL_SHOP -> retailQty
    }

    fun originDepartment(): Department = Department.fromWire(sourceDepartment)
}

@Keep
@IgnoreExtraProperties
data class StockMovement(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val movementType: String = "adjustment",
    val department: String = StockLocation.CENTRAL_STORE.wire,
    val quantityDelta: Double = 0.0,
    val unitCostKes: Double = 0.0,
    val referenceId: String = "",
    val notes: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StockTransfer(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val sourceDepartment: String = StockLocation.CENTRAL_STORE.wire,
    val destinationDepartment: String = StockLocation.RETAIL_SHOP.wire,
    val transferReason: String = TransferReason.RESTOCK.wire,
    val referenceId: String? = null,
    val quantity: Double = 0.0,
    val unitCostKes: Double = 0.0,
    val notes: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Customer(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val name: String = "",
    val phone: String = "",
    val customerType: String = "retail",
    val creditLimitKes: Double = 0.0,
    val balanceDueKes: Double = 0.0,
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Supplier(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val name: String = "",
    val phone: String = "",
    val category: String = "",
    val balancePayableKes: Double = 0.0,
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Sale(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val receiptNumber: String = "",
    val customerId: String? = null,
    val customerName: String = "Walk-in Customer",
    val subtotalKes: Double = 0.0,
    val discountKes: Double = 0.0,
    val totalKes: Double = 0.0,
    val cogsKes: Double = 0.0,
    val paymentMethod: String = PaymentMethod.CASH.wire,
    val mpesaCode: String? = null,
    val itemCount: Long = 0L,
    val itemsSummary: String = "",
    val cashierUid: String = "",
    val cashierName: String = "",
    val voided: Boolean = false,
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SaleLineItem(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val saleId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val unit: String = "",
    val sourceDepartment: String = Department.RETAIL_SHOP.wire,
    val itemCategory: String = InventoryCategory.RETAIL_GOODS.wire,
    val quantity: Double = 0.0,
    val unitPriceKes: Double = 0.0,
    val unitCostKes: Double = 0.0,
    val lineTotalKes: Double = 0.0,
    val lineCogsKes: Double = 0.0,
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Purchase(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val supplierId: String = "",
    val supplierName: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val quantity: Double = 0.0,
    val unitCostKes: Double = 0.0,
    val totalCostKes: Double = 0.0,
    val paymentMethod: String = PaymentMethod.CASH.wire,
    val mpesaCode: String? = null,
    val paymentStatus: String = "paid",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val entryType: String = "income",
    val department: String = Department.GENERAL_FARM.wire,
    val category: String = "",
    val amountKes: Double = 0.0,
    val channel: String = PaymentMethod.CASH.wire,
    val mpesaCode: String? = null,
    val description: String = "",
    val referenceId: String = "",
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ApprovalRequest(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val requestType: String = ApprovalType.EXPENSE.wire,
    val department: String = Department.GENERAL_FARM.wire,
    val title: String = "",
    val details: String = "",
    val amountKes: Double = 0.0,
    val targetItemId: String? = null,
    val targetDepartment: String? = null,
    val quantityDelta: Double? = null,
    val paymentChannel: String? = null,
    val mpesaCode: String? = null,
    val status: String = ApprovalStatus.PENDING.wire,
    val requestedByUid: String = "",
    val requestedByName: String = "",
    val reviewedByUid: String? = null,
    val reviewedByName: String? = null,
    val reviewNote: String? = null,
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FarmTask(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val title: String = "",
    val notes: String = "",
    val department: String = Department.GENERAL_FARM.wire,
    val assignedToUid: String = "",
    val assignedToName: String = "",
    val dueDateMillis: Long = 0L,
    val priority: String = TaskPriority.MEDIUM.wire,
    val status: String = TaskStatus.PENDING.wire,
    val reminderEnabled: Boolean = false,
    val memberUids: List<String> = emptyList(),
    val createdByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val farmId: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val actorRole: String = StaffRole.OWNER.wire,
    val department: String = Department.GENERAL_FARM.wire,
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)
