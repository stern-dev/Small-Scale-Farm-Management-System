package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.CommerceFinanceRepository
import com.example.data.firebase.FarmSnapshotRepository
import com.example.data.firebase.ProductionRepository
import com.example.data.firebase.unwrapFirestoreFailure
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.CartLine
import com.example.domain.logic.CartSummary
import com.example.domain.logic.ConsolidatedPnl
import com.example.domain.logic.RolePolicy
import com.example.domain.logic.WalletBalances
import com.example.domain.model.ApprovalRequest
import com.example.domain.model.ApprovalStatus
import com.example.domain.model.ApprovalType
import com.example.domain.model.AuditLog
import com.example.domain.model.BirdType
import com.example.domain.model.CropActivity
import com.example.domain.model.CropCycle
import com.example.domain.model.Customer
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.FarmTask
import com.example.domain.model.FarmingSeason
import com.example.domain.model.Flock
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.LedgerEntry
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Plot
import com.example.domain.model.PoultryLog
import com.example.domain.model.Purchase
import com.example.domain.model.Sale
import com.example.domain.model.SaleLineItem
import com.example.domain.model.StaffRole
import com.example.domain.model.StockLocation
import com.example.domain.model.StockMovement
import com.example.domain.model.StockTransfer
import com.example.domain.model.Supplier
import com.example.domain.model.TaskPriority
import com.example.domain.model.TaskStatus
import com.example.domain.model.TransferReason
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FarmOperationalSnapshot(
    val flocks: List<Flock> = emptyList(),
    val poultryLogs: List<PoultryLog> = emptyList(),
    val plots: List<Plot> = emptyList(),
    val seasons: List<FarmingSeason> = emptyList(),
    val crops: List<CropCycle> = emptyList(),
    val cropActivities: List<CropActivity> = emptyList(),
    val inventory: List<InventoryItem> = emptyList(),
    val stockMovements: List<StockMovement> = emptyList(),
    val stockTransfers: List<StockTransfer> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val sales: List<Sale> = emptyList(),
    val purchases: List<Purchase> = emptyList(),
    val ledgerEntries: List<LedgerEntry> = emptyList(),
    val approvals: List<ApprovalRequest> = emptyList(),
    val tasks: List<FarmTask> = emptyList(),
    val auditLogs: List<AuditLog> = emptyList(),
    val wallets: WalletBalances = WalletBalances(0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
    val consolidatedPnl: ConsolidatedPnl = ConsolidatedPnl(emptyList(), 0.0, 0.0, 0.0),
    val lowStockItems: List<InventoryItem> = emptyList(),
    val pendingApprovalsCount: Int = 0,
    val overdueTasksCount: Int = 0
)

sealed interface FarmDataUiState {
    data object Loading : FarmDataUiState
    data class Success(val data: FarmOperationalSnapshot) : FarmDataUiState
    data class Error(val message: String) : FarmDataUiState
}

class FarmDataViewModel(
    private val snapshotRepo: FarmSnapshotRepository,
    private val productionRepo: ProductionRepository,
    private val commerceRepo: CommerceFinanceRepository,
    private val farmId: String,
    private val currentUserId: String,
    staffRole: StaffRole = StaffRole.OWNER
) : ViewModel() {

    private val roleCaps = RolePolicy.capabilitiesFor(staffRole)
    private val canReadProduction = roleCaps.canManagePoultry || roleCaps.canManageCropsAndPlots || roleCaps.canViewFinancials
    private val canReadSales = roleCaps.canOperatePos || roleCaps.canViewFinancials
    private val canReadCustomers = roleCaps.canManageCustomers
    private val canReadSuppliers = roleCaps.canManageSuppliers || roleCaps.canManagePoultry || roleCaps.canManageCropsAndPlots
    private val canReadFinanceAndAudit = roleCaps.canViewFinancials

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    // POS Cart State
    private val _cartQuantities = MutableStateFlow<Map<String, Double>>(emptyMap())
    val cartQuantities: StateFlow<Map<String, Double>> = _cartQuantities.asStateFlow()

    private val _selectedSaleReceipt = MutableStateFlow<Pair<Sale, List<SaleLineItem>>?>(null)
    val selectedSaleReceipt: StateFlow<Pair<Sale, List<SaleLineItem>>?> = _selectedSaleReceipt.asStateFlow()

    private val productionStream = combine(
        if (canReadProduction) snapshotRepo.observeFlocks(farmId, currentUserId) else flowOf(emptyList()),
        if (canReadProduction) snapshotRepo.observePoultryLogs(farmId, currentUserId) else flowOf(emptyList()),
        if (canReadProduction) snapshotRepo.observePlots(farmId, currentUserId) else flowOf(emptyList()),
        if (canReadProduction) snapshotRepo.observeSeasons(farmId, currentUserId) else flowOf(emptyList()),
        if (canReadProduction) snapshotRepo.observeCrops(farmId, currentUserId) else flowOf(emptyList())
    ) { flocks, logs, plots, seasons, crops ->
        ProductionSlice(flocks, logs, plots, seasons, crops)
    }

    private val inventoryStream = combine(
        if (canReadProduction) snapshotRepo.observeCropActivities(farmId, currentUserId) else flowOf(emptyList()),
        snapshotRepo.observeInventory(farmId, currentUserId),
        snapshotRepo.observeStockMovements(farmId, currentUserId),
        snapshotRepo.observeStockTransfers(farmId, currentUserId)
    ) { cropActs, inventory, movements, transfers ->
        InventorySlice(cropActs, inventory, movements, transfers)
    }

    private val commerceStream = combine(
        if (canReadCustomers) snapshotRepo.observeCustomers(farmId, currentUserId) else flowOf(emptyList()),
        if (canReadSuppliers) snapshotRepo.observeSuppliers(farmId, currentUserId) else flowOf(emptyList()),
        if (canReadSales) snapshotRepo.observeSales(farmId, currentUserId) else flowOf(emptyList()),
        if (canReadFinanceAndAudit) snapshotRepo.observePurchases(farmId, currentUserId) else flowOf(emptyList())
    ) { customers, suppliers, sales, purchases ->
        CommerceSlice(customers, suppliers, sales, purchases)
    }

    private val governanceStream = combine(
        if (canReadFinanceAndAudit) snapshotRepo.observeLedgerEntries(farmId, currentUserId) else flowOf(emptyList()),
        snapshotRepo.observeApprovals(farmId, currentUserId),
        snapshotRepo.observeTasks(farmId, currentUserId),
        if (canReadFinanceAndAudit) snapshotRepo.observeAuditLogs(farmId, currentUserId) else flowOf(emptyList())
    ) { ledger, approvals, tasks, audit ->
        GovernanceSlice(ledger, approvals, tasks, audit)
    }

    val uiState: StateFlow<FarmDataUiState> = combine(
        productionStream,
        inventoryStream,
        commerceStream,
        governanceStream
    ) { prod, inv, comm, gov ->
        val wallets = BusinessCalculations.calculateWalletBalances(
            ledgerEntries = gov.ledger,
            customers = comm.customers,
            suppliers = comm.suppliers,
            inventoryItems = inv.inventory
        )
        val pnl = BusinessCalculations.calculateConsolidatedPnl(gov.ledger)
        val lowStock = inv.inventory.filter { it.totalQty <= it.reorderThreshold }
        val pendingApprovals = gov.approvals.count { it.status == ApprovalStatus.PENDING.wire }
        val now = System.currentTimeMillis()
        val overdueTasks = gov.tasks.count { it.status != TaskStatus.COMPLETED.wire && it.dueDateMillis < now }

        FarmDataUiState.Success(
            FarmOperationalSnapshot(
                flocks = prod.flocks,
                poultryLogs = prod.poultryLogs,
                plots = prod.plots,
                seasons = prod.seasons,
                crops = prod.crops,
                cropActivities = prod.cropActivitiesOrEmpty(inv.cropActivities),
                inventory = inv.inventory,
                stockMovements = inv.movements,
                stockTransfers = inv.transfers,
                customers = comm.customers,
                suppliers = comm.suppliers,
                sales = comm.sales,
                purchases = comm.purchases,
                ledgerEntries = gov.ledger,
                approvals = gov.approvals,
                tasks = gov.tasks,
                auditLogs = gov.auditLogs,
                wallets = wallets,
                consolidatedPnl = pnl,
                lowStockItems = lowStock,
                pendingApprovalsCount = pendingApprovals,
                overdueTasksCount = overdueTasks
            )
        ) as FarmDataUiState
    }.catch { error ->
        val root = unwrapFirestoreFailure(error)
        emit(FarmDataUiState.Error(root.message ?: "Failed to sync farm operations"))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = FarmDataUiState.Loading
    )

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun dismissReceipt() {
        _selectedSaleReceipt.value = null
    }

    fun loadReceipt(sale: Sale) {
        viewModelScope.launch {
            val res = snapshotRepo.getSaleLineItems(farmId, sale.id, currentUserId)
            res.onSuccess { items -> _selectedSaleReceipt.value = sale to items }
                .onFailure { _feedbackMessage.value = it.localizedMessage ?: "Failed to load receipt items." }
        }
    }

    fun updateCartItem(item: InventoryItem, delta: Double) {
        val current = _cartQuantities.value.toMutableMap()
        val nextQty = ((current[item.id] ?: 0.0) + delta).coerceAtLeast(0.0)
        if (nextQty <= 0.0) {
            current.remove(item.id)
        } else if (nextQty <= item.retailQty) {
            current[item.id] = nextQty
        } else {
            _feedbackMessage.value = "Only ${item.retailQty} ${item.unit} available in Retail Shop."
            return
        }
        _cartQuantities.value = current
    }

    fun clearCart() {
        _cartQuantities.value = emptyMap()
    }

    fun buildCartLines(inventory: List<InventoryItem>): List<CartLine> =
        _cartQuantities.value.mapNotNull { (itemId, qty) ->
            val item = inventory.firstOrNull { it.id == itemId } ?: return@mapNotNull null
            if (qty > 0.0) CartLine(item, qty) else null
        }

    fun calculateCartSummary(inventory: List<InventoryItem>, discountKes: Double): CartSummary =
        BusinessCalculations.calculateCartSummary(buildCartLines(inventory), discountKes)

    // --- Actions ---
    private fun runMutation(successMsg: String, block: suspend () -> Result<*>) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = block()
            _isSubmitting.value = false
            _feedbackMessage.value = res.fold(
                onSuccess = { successMsg },
                onFailure = { it.localizedMessage ?: "Operation failed." }
            )
        }
    }

    fun completePosSale(
        farm: Farm,
        actor: FarmMember,
        inventory: List<InventoryItem>,
        discountKes: Double,
        paymentMethod: PaymentMethod,
        mpesaCode: String?,
        customer: Customer?
    ) {
        val lines = buildCartLines(inventory)
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = commerceRepo.completePosSale(
                farm = farm,
                actor = actor,
                memberUids = farm.memberUids,
                cartLines = lines,
                discountKes = discountKes,
                paymentMethod = paymentMethod,
                mpesaCode = mpesaCode,
                customerId = customer?.id,
                customerName = customer?.name ?: "Walk-in Customer"
            )
            _isSubmitting.value = false
            res.onSuccess { saleId ->
                clearCart()
                _feedbackMessage.value = "Sale completed and receipt generated."
                val itemsRes = snapshotRepo.getSaleLineItems(farm.id, saleId, currentUserId)
                val latestSales = (uiState.value as? FarmDataUiState.Success)?.data?.sales.orEmpty()
                val sale = latestSales.firstOrNull { it.id == saleId }
                if (sale != null) {
                    _selectedSaleReceipt.value = sale to itemsRes.getOrDefault(emptyList())
                }
            }.onFailure {
                _feedbackMessage.value = it.localizedMessage ?: "Failed to complete sale."
            }
        }
    }

    fun voidSale(farm: Farm, actor: FarmMember, sale: Sale) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val lineItems = snapshotRepo.getSaleLineItems(farm.id, sale.id, currentUserId).getOrDefault(emptyList())
            val res = commerceRepo.voidSale(farm.id, actor, farm.memberUids, sale, lineItems)
            _isSubmitting.value = false
            _feedbackMessage.value = res.fold(
                onSuccess = { "Sale ${sale.receiptNumber} voided and stock restored." },
                onFailure = { it.localizedMessage ?: "Failed to void sale." }
            )
        }
    }

    fun createFlock(
        farm: Farm, actor: FarmMember, name: String, birdType: BirdType, houseName: String,
        initialCount: Long, acquisitionCostKes: Double, recordExpense: Boolean,
        paymentMethod: PaymentMethod, mpesaCode: String?,
        defaultProduceItemId: String? = null
    ) = runMutation("Flock '$name' added.") {
        productionRepo.createFlock(farm.id, actor, farm.memberUids, name, birdType, houseName, initialCount, acquisitionCostKes, recordExpense, paymentMethod, mpesaCode, defaultProduceItemId)
    }

    fun recordEggProduction(
        farm: Farm, actor: FarmMember, flockId: String, eggsCollected: Long,
        eggsRejected: Long, targetEggItemId: String?, creditQty: Double,
        autoTransferToRetail: Boolean = false, notes: String
    ) = runMutation(
        if (autoTransferToRetail && targetEggItemId != null) "Egg production logged & transferred to Retail."
        else "Egg production logged & added to inventory."
    ) {
        productionRepo.recordEggProduction(farm.id, actor, farm.memberUids, flockId, eggsCollected, eggsRejected, targetEggItemId, creditQty, autoTransferToRetail, notes)
    }

    fun recordBirdHarvest(
        farm: Farm, actor: FarmMember, flockId: String, birdsHarvested: Long,
        dressedWeightKg: Double, targetMeatItemId: String?, creditQty: Double,
        autoTransferToRetail: Boolean = false, notes: String
    ) = runMutation(
        if (autoTransferToRetail && targetMeatItemId != null) "Bird harvest stocked & auto-transferred to Retail."
        else "Bird harvest recorded & flock updated."
    ) {
        productionRepo.recordBirdHarvest(farm.id, actor, farm.memberUids, flockId, birdsHarvested, dressedWeightKg, targetMeatItemId, creditQty, autoTransferToRetail, notes)
    }

    fun recordFeedIssue(
        farm: Farm, actor: FarmMember, flockId: String, feedItemId: String,
        sourceLocation: StockLocation, feedQty: Double, notes: String
    ) = runMutation(
        if (sourceLocation == StockLocation.CROPS) "Crop produce transferred internally & issued as feed."
        else "Feed issued & flock cost updated."
    ) {
        productionRepo.recordFeedIssue(farm.id, actor, farm.memberUids, flockId, feedItemId, sourceLocation, feedQty, notes)
    }

    fun recordMortalityOrHealth(
        farm: Farm, actor: FarmMember, flockId: String, isMortality: Boolean,
        mortalityCount: Long, treatmentCostKes: Double, paymentMethod: PaymentMethod,
        mpesaCode: String?, notes: String
    ) = runMutation(if (isMortality) "Mortality logged." else "Health treatment logged.") {
        productionRepo.recordMortalityOrHealth(farm.id, actor, farm.memberUids, flockId, isMortality, mortalityCount, treatmentCostKes, paymentMethod, mpesaCode, notes)
    }

    fun createPlot(farm: Farm, actor: FarmMember, name: String, acreage: Double, soilType: String, irrigation: String) =
        runMutation("Plot '$name' registered.") {
            productionRepo.createPlot(farm.id, actor, farm.memberUids, name, acreage, soilType, irrigation)
        }

    fun createSeason(farm: Farm, actor: FarmMember, name: String, startLabel: String, endLabel: String) =
        runMutation("Season '$name' created.") {
            productionRepo.createSeason(farm.id, actor, farm.memberUids, name, startLabel, endLabel)
        }

    fun plantCrop(
        farm: Farm, actor: FarmMember, cropName: String, variety: String,
        plot: Plot, season: FarmingSeason, plantedLabel: String, expectedHarvestLabel: String,
        produceInventoryItemId: String? = null
    ) = runMutation("Planted $cropName on ${plot.name}.") {
        productionRepo.plantCrop(farm.id, actor, farm.memberUids, cropName, variety, plot.id, plot.name, season.id, season.name, plantedLabel, expectedHarvestLabel, produceInventoryItemId)
    }

    fun updateCropGrowthStage(
        farm: Farm,
        actor: FarmMember,
        crop: CropCycle,
        targetStage: com.example.domain.model.CropStage
    ) = runMutation("${crop.cropName} stage updated to ${targetStage.label}.") {
        productionRepo.updateCropGrowthStage(farm.id, actor, farm.memberUids, crop.id, targetStage)
    }

    fun recordCropInputOrLabor(
        farm: Farm, actor: FarmMember, cropId: String, inventoryItemId: String?,
        sourceLocation: StockLocation, quantityUsed: Double, laborCostKes: Double,
        paymentMethod: PaymentMethod, mpesaCode: String?, notes: String
    ) = runMutation("Crop activity recorded.") {
        productionRepo.recordCropInputOrLabor(farm.id, actor, farm.memberUids, cropId, inventoryItemId, sourceLocation, quantityUsed, laborCostKes, paymentMethod, mpesaCode, notes)
    }

    fun recordCropHarvest(
        farm: Farm, actor: FarmMember, cropId: String, targetProduceItemId: String,
        grossQty: Double, lossQty: Double, grade: String, releasePlot: Boolean,
        autoTransferToRetail: Boolean = false, notes: String
    ) = runMutation("Harvest recorded & stocked into Crop Store.") {
        productionRepo.recordCropHarvest(farm.id, actor, farm.memberUids, cropId, targetProduceItemId, grossQty, lossQty, grade, releasePlot, autoTransferToRetail, notes)
    }

    fun createInventoryItem(
        farm: Farm, actor: FarmMember, sku: String, name: String, category: InventoryCategory,
        unit: String, initialLocation: StockLocation, initialQty: Double,
        unitCostKes: Double, retailPriceKes: Double, reorderThreshold: Double,
        sourceDepartment: Department = category.defaultSourceDepartment(),
        originBatchId: String? = null,
        originLabel: String? = null
    ) = runMutation("Inventory item '$name' added.") {
        productionRepo.createInventoryItem(
            farm.id, actor, farm.memberUids, sku, name, category, unit, initialLocation,
            initialQty, unitCostKes, retailPriceKes, reorderThreshold,
            sourceDepartment, originBatchId, originLabel
        )
    }

    fun transferStock(
        farm: Farm, actor: FarmMember, itemId: String, source: StockLocation,
        dest: StockLocation, quantity: Double, notes: String,
        transferReason: TransferReason = TransferReason.RESTOCK
    ) = runMutation("Stock transferred cleanly.") {
        productionRepo.transferStock(farm.id, actor, farm.memberUids, itemId, source, dest, quantity, notes, transferReason)
    }

    fun createCustomer(farm: Farm, actor: FarmMember, name: String, phone: String, type: String, creditLimitKes: Double) =
        runMutation("Customer '$name' saved.") {
            commerceRepo.createCustomer(farm.id, actor, farm.memberUids, name, phone, type, creditLimitKes)
        }

    fun recordCustomerPayment(farm: Farm, actor: FarmMember, customerId: String, amountKes: Double, method: PaymentMethod, mpesaCode: String?) =
        runMutation("Customer payment recorded.") {
            commerceRepo.recordCustomerPayment(farm.id, actor, farm.memberUids, customerId, amountKes, method, mpesaCode)
        }

    fun createSupplier(farm: Farm, actor: FarmMember, name: String, phone: String, category: String) =
        runMutation("Supplier '$name' saved.") {
            commerceRepo.createSupplier(farm.id, actor, farm.memberUids, name, phone, category)
        }

    fun recordSupplyPurchase(
        farm: Farm, actor: FarmMember, supplierId: String, itemId: String,
        quantity: Double, unitCostKes: Double, method: PaymentMethod, mpesaCode: String?
    ) = runMutation("Purchase recorded & inventory updated.") {
        commerceRepo.recordSupplyPurchase(farm.id, actor, farm.memberUids, supplierId, itemId, quantity, unitCostKes, method, mpesaCode)
    }

    fun settleSupplierPayable(
        farm: Farm, actor: FarmMember, supplierId: String, purchase: Purchase?,
        amountKes: Double, method: PaymentMethod, mpesaCode: String?
    ) = runMutation("Supplier payable settled.") {
        commerceRepo.settleSupplierPayable(farm.id, actor, farm.memberUids, supplierId, purchase, amountKes, method, mpesaCode)
    }

    fun recordDirectExpense(
        farm: Farm, actor: FarmMember, dept: Department, category: String,
        amountKes: Double, channel: PaymentMethod, mpesaCode: String?, description: String
    ) = runMutation("Expense posted to ledger.") {
        commerceRepo.recordDirectExpense(farm, actor, farm.memberUids, dept, category, amountKes, channel, mpesaCode, description)
    }

    fun submitApprovalRequest(
        farm: Farm, actor: FarmMember, type: ApprovalType, dept: Department,
        title: String, details: String, amountKes: Double, targetItemId: String? = null,
        targetDept: StockLocation? = null, qtyDelta: Double? = null,
        channel: PaymentMethod? = null, mpesaCode: String? = null
    ) = runMutation("Approval request submitted.") {
        commerceRepo.submitApprovalRequest(farm.id, actor, farm.memberUids, type, dept, title, details, amountKes, targetItemId, targetDept, qtyDelta, channel, mpesaCode)
    }

    fun reviewApproval(farm: Farm, actor: FarmMember, req: ApprovalRequest, approve: Boolean, note: String) =
        runMutation(if (approve) "Request approved & posted." else "Request rejected.") {
            commerceRepo.reviewApprovalRequest(farm.id, actor, farm.memberUids, req, approve, note)
        }

    fun createTask(
        farm: Farm, actor: FarmMember, title: String, notes: String, dept: Department,
        assignee: FarmMember, dueDateMillis: Long, priority: TaskPriority, reminderEnabled: Boolean
    ) = runMutation("Task '$title' scheduled.") {
        commerceRepo.createTask(farm.id, actor, farm.memberUids, title, notes, dept, assignee.uid, assignee.displayName, dueDateMillis, priority, reminderEnabled)
    }

    fun updateTaskStatus(farm: Farm, actor: FarmMember, task: FarmTask, status: TaskStatus) =
        runMutation("Task marked ${status.label}.") {
            commerceRepo.updateTaskStatus(farm.id, actor, farm.memberUids, task.id, task.title, task.department, status)
        }

    private data class ProductionSlice(
        val flocks: List<Flock>,
        val poultryLogs: List<PoultryLog>,
        val plots: List<Plot>,
        val seasons: List<FarmingSeason>,
        val crops: List<CropCycle>
    ) {
        fun cropActivitiesOrEmpty(list: List<CropActivity>) = list
    }

    private data class InventorySlice(
        val cropActivities: List<CropActivity>,
        val inventory: List<InventoryItem>,
        val movements: List<StockMovement>,
        val transfers: List<StockTransfer>
    )

    private data class CommerceSlice(
        val customers: List<Customer>,
        val suppliers: List<Supplier>,
        val sales: List<Sale>,
        val purchases: List<Purchase>
    )

    private data class GovernanceSlice(
        val ledger: List<LedgerEntry>,
        val approvals: List<ApprovalRequest>,
        val tasks: List<FarmTask>,
        val auditLogs: List<AuditLog>
    )
}
