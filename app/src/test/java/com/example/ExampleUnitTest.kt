package com.example

import com.example.domain.export.ReportExportService
import com.example.domain.export.ReportKind
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.CartLine
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.MoreModuleKey
import com.example.domain.logic.NavigationPolicy
import com.example.domain.logic.RolePolicy
import com.example.domain.logic.RootSessionRoute
import com.example.domain.logic.ShellRoutes
import com.example.domain.logic.TopSection
import com.example.domain.model.AuditLog
import com.example.domain.model.CropCycle
import com.example.domain.model.CropStage
import com.example.domain.model.Customer
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.Flock
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.LedgerEntry
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Sale
import com.example.domain.model.SaleLineItem
import com.example.domain.model.StaffRole
import com.example.domain.model.StockLocation
import com.example.domain.model.Supplier
import com.example.domain.model.TransferReason
import com.example.ui.screens.AuditActorOption
import com.example.ui.screens.buildAuditFilterDescription
import com.example.ui.screens.filterAuditLogs
import com.example.ui.screens.formatAuditEntityLabel
import com.example.ui.viewmodel.WorkspaceState
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class ExampleUnitTest {

    @Test
    fun `rbac matrix enforces role permissions and approval boundaries`() {
        val owner = RolePolicy.capabilitiesFor(StaffRole.OWNER)
        val manager = RolePolicy.capabilitiesFor(StaffRole.MANAGER)
        val supervisor = RolePolicy.capabilitiesFor(StaffRole.SUPERVISOR)
        val cashier = RolePolicy.capabilitiesFor(StaffRole.CASHIER)
        val accountant = RolePolicy.capabilitiesFor(StaffRole.ACCOUNTANT)

        assertTrue(owner.canManageStaff)
        assertTrue(owner.canSelfApprove)
        assertTrue(owner.canVoidSale)
        assertEquals(100.0, owner.maxPosDiscountPercent, 0.01)

        assertTrue(manager.canApproveRequests)
        assertFalse(manager.canSelfApprove)
        assertEquals(25_000.0, manager.directExpenseLimitKes, 0.01)
        assertEquals(25.0, manager.maxPosDiscountPercent, 0.01)

        assertTrue(supervisor.canManagePoultry)
        assertTrue(supervisor.canManageCropsAndPlots)
        assertFalse(supervisor.canOperatePos)
        assertFalse(supervisor.canViewFinancials)

        assertTrue(cashier.canOperatePos)
        assertFalse(cashier.canVoidSale)
        assertEquals(5.0, cashier.maxPosDiscountPercent, 0.01)
        assertFalse(cashier.canViewAuditLogs)

        assertTrue(accountant.canViewFinancials)
        assertTrue(accountant.canViewAuditLogs)
        assertTrue(accountant.canExportReports)
        assertFalse(accountant.canOperatePos)
        assertFalse(accountant.canApproveRequests)
    }

    @Test
    fun `dynamic per-farm manager limits override defaults while keeping other roles fixed`() {
        val customFarm = Farm(
            id = "f-custom",
            name = "Eldoret Farm",
            managerDirectExpenseLimitKes = 75_000.0,
            managerMaxDiscountPercent = 12.5
        )
        val managerCaps = RolePolicy.capabilitiesFor(StaffRole.MANAGER, customFarm)
        assertEquals(75_000.0, managerCaps.directExpenseLimitKes, 0.01)
        assertEquals(12.5, managerCaps.maxPosDiscountPercent, 0.01)

        // Cashier and Owner limits remain unaffected by Manager overrides
        val cashierCaps = RolePolicy.capabilitiesFor(StaffRole.CASHIER, customFarm)
        assertEquals(5.0, cashierCaps.maxPosDiscountPercent, 0.01)
        assertEquals(0.0, cashierCaps.directExpenseLimitKes, 0.01)

        val ownerCaps = RolePolicy.capabilitiesFor(StaffRole.OWNER, customFarm)
        assertEquals(100.0, ownerCaps.maxPosDiscountPercent, 0.01)

        // Out-of-bounds farm values are safely clamped
        val clampedFarm = Farm(
            managerDirectExpenseLimitKes = -500.0,
            managerMaxDiscountPercent = 150.0
        )
        val clampedManager = RolePolicy.capabilitiesFor(StaffRole.MANAGER, clampedFarm)
        assertEquals(0.0, clampedManager.directExpenseLimitKes, 0.01)
        assertEquals(100.0, clampedManager.maxPosDiscountPercent, 0.01)
    }

    @Test
    fun `pos cart calculates subtotal discount net total cogs and margin accurately`() {
        val eggs = InventoryItem(
            id = "egg1",
            sku = "EGG-01",
            name = "Layer Eggs Tray",
            unit = "trays",
            retailQty = 40.0,
            totalQty = 40.0,
            avgUnitCostKes = 290.0,
            retailPriceKes = 420.0
        )
        val sukuma = InventoryItem(
            id = "crop1",
            sku = "CRP-01",
            name = "Sukuma Wiki",
            unit = "kg",
            retailQty = 25.0,
            totalQty = 25.0,
            avgUnitCostKes = 20.0,
            retailPriceKes = 60.0
        )
        val lines = listOf(CartLine(eggs, 3.0), CartLine(sukuma, 5.0))
        // Subtotal = 3*420 + 5*60 = 1260 + 300 = 1560
        // COGS = 3*290 + 5*20 = 870 + 100 = 970
        val summary = BusinessCalculations.calculateCartSummary(lines, discountKes = 60.0)
        assertEquals(1560.0, summary.subtotalKes, 0.01)
        assertEquals(60.0, summary.discountKes, 0.01)
        assertEquals(1500.0, summary.netTotalKes, 0.01)
        assertEquals(970.0, summary.totalCogsKes, 0.01)
        assertEquals(530.0, summary.grossMarginKes, 0.01)
        assertEquals(3.846, summary.discountPercent, 0.05)
    }

    @Test
    fun `weighted average unit cost reconciles purchases and harvests`() {
        val avgAfterPurchase = BusinessCalculations.calculateWeightedAverageUnitCost(
            existingQty = 10.0,
            existingAvgCostKes = 200.0,
            addedQty = 30.0,
            addedUnitCostKes = 240.0
        )
        // (2000 + 7200) / 40 = 230.00
        assertEquals(230.0, avgAfterPurchase, 0.01)

        val avgFromZero = BusinessCalculations.calculateWeightedAverageUnitCost(
            existingQty = 0.0,
            existingAvgCostKes = 0.0,
            addedQty = 50.0,
            addedUnitCostKes = 125.5
        )
        assertEquals(125.5, avgFromZero, 0.01)
    }

    @Test
    fun `poultry and crop kpis compute mortality laying and unit costs`() {
        val flock = Flock(
            id = "f1",
            name = "House A Layers",
            initialCount = 500L,
            currentCount = 485L,
            totalMortality = 15L,
            totalEggsUsable = 2000L,
            totalEggsRejected = 40L,
            totalFeedCostKes = 12000.0
        )
        assertEquals(3.0, BusinessCalculations.flockMortalityRatePercent(flock), 0.01)
        assertEquals(6.0, BusinessCalculations.feedCostPerUsableEgg(flock), 0.01)
        assertEquals(80.0, BusinessCalculations.flockLayingRatePercent(388L, 485L), 0.01)

        val crop = CropCycle(
            id = "c1",
            cropName = "Tomatoes",
            accumulatedCostKes = 24000.0,
            usableYieldQty = 600.0
        )
        assertEquals(40.0, BusinessCalculations.cropCostPerUsableUnit(crop), 0.01)
    }

    @Test
    fun `wallets and departmental pnl reconcile without double counting cogs or transfers`() {
        val ledger = listOf(
            LedgerEntry(entryType = "income", department = Department.RETAIL_SHOP.wire, amountKes = 4200.0, channel = PaymentMethod.MPESA.wire),
            LedgerEntry(entryType = "income", department = Department.RETAIL_SHOP.wire, amountKes = 1500.0, channel = PaymentMethod.CASH.wire),
            LedgerEntry(entryType = "income", department = Department.RETAIL_SHOP.wire, amountKes = 1000.0, channel = PaymentMethod.CREDIT.wire),
            LedgerEntry(entryType = "cogs", department = Department.RETAIL_SHOP.wire, amountKes = 3800.0, channel = "inventory_cost"),
            LedgerEntry(entryType = "expense", department = Department.POULTRY.wire, amountKes = 1200.0, channel = PaymentMethod.CASH.wire),
            LedgerEntry(entryType = "receivable_payment", department = Department.RETAIL_SHOP.wire, amountKes = 400.0, channel = PaymentMethod.MPESA.wire),
            LedgerEntry(entryType = "payable_payment", department = Department.GENERAL_FARM.wire, amountKes = 500.0, channel = PaymentMethod.BANK.wire)
        )
        val customers = listOf(Customer(name = "Mama Mboga", balanceDueKes = 600.0))
        val suppliers = listOf(Supplier(name = "Unga Feeds", balancePayableKes = 2500.0))
        val inventory = listOf(
            InventoryItem(name = "Layers Mash", centralStoreQty = 5.0, poultryQty = 3.0, totalQty = 8.0, avgUnitCostKes = 3100.0)
        )

        val wallets = BusinessCalculations.calculateWalletBalances(ledger, customers, suppliers, inventory)
        assertEquals(300.0, wallets.cashKes, 0.01)      // 1500 - 1200
        assertEquals(4600.0, wallets.mpesaKes, 0.01)    // 4200 + 400
        assertEquals(-500.0, wallets.bankKes, 0.01)     // -500
        assertEquals(600.0, wallets.receivablesKes, 0.01)
        assertEquals(2500.0, wallets.payablesKes, 0.01)
        assertEquals(24800.0, wallets.inventoryValuationKes, 0.01)

        val pnl = BusinessCalculations.calculateConsolidatedPnl(ledger)
        assertEquals(6700.0, pnl.totalRevenueKes, 0.01)
        assertEquals(3800.0, pnl.totalCogsKes, 0.01)
        assertEquals(1200.0, pnl.totalExpensesKes, 0.01)
        assertEquals(1700.0, pnl.netProfitKes, 0.01)
    }

    @Test
    fun `report export service builds accurate csvs and formatted receipts`() {
        val pnl = BusinessCalculations.calculateConsolidatedPnl(emptyList())
        val wallets = BusinessCalculations.calculateWalletBalances(emptyList(), emptyList(), emptyList(), emptyList())
        val inv = listOf(
            InventoryItem(
                sku = "EGG-01",
                name = "Grade \"A\" Eggs",
                category = InventoryCategory.EGGS.wire,
                unit = "trays",
                retailQty = 12.0,
                totalQty = 12.0,
                avgUnitCostKes = 300.0,
                retailPriceKes = 450.0
            )
        )
        val csv = ReportExportService.generateCsv(
            kind = ReportKind.INVENTORY_VALUATION,
            farmName = "MamaFarm Nakuru",
            pnl = pnl,
            wallets = wallets,
            inventory = inv,
            sales = emptyList(),
            flocks = emptyList(),
            crops = emptyList(),
            customers = emptyList(),
            suppliers = emptyList()
        )
        assertTrue(csv.contains("\"Grade \"\"A\"\" Eggs\""))
        assertTrue(csv.contains("3600.0"))

        val sale = Sale(
            receiptNumber = "MF-AB1234",
            customerName = "Wanjiku Mart",
            cashierName = "Grace",
            paymentMethod = PaymentMethod.MPESA.wire,
            mpesaCode = "SGH8812KL",
            subtotalKes = 900.0,
            discountKes = 50.0,
            totalKes = 850.0
        )
        val items = listOf(
            SaleLineItem(itemName = "Eggs", quantity = 2.0, unit = "trays", unitPriceKes = 450.0, lineTotalKes = 900.0)
        )
        val receipt = ReportExportService.buildReceiptLines("MamaFarm Nakuru", sale, items).joinToString("\n")
        assertTrue(receipt.contains("MF-AB1234"))
        assertTrue(receipt.contains("SGH8812KL"))
        assertTrue(receipt.contains(FormatUtils.formatKes(850.0)))
    }

    @Test
    fun `cross-department origin mapping bird harvest cost allocation and origin valuation reconcile accurately`() {
        assertEquals(Department.POULTRY, InventoryCategory.EGGS.defaultSourceDepartment())
        assertEquals(Department.POULTRY, InventoryCategory.MEAT.defaultSourceDepartment())
        assertEquals(Department.CROPS, InventoryCategory.CROP_PRODUCE.defaultSourceDepartment())
        assertEquals(Department.RETAIL_SHOP, InventoryCategory.RETAIL_GOODS.defaultSourceDepartment())
        assertEquals(Department.GENERAL_FARM, InventoryCategory.FEED.defaultSourceDepartment())
        assertEquals(TransferReason.CROP_TO_POULTRY_FEED, TransferReason.fromWire("crop_to_poultry_feed"))
        assertEquals(TransferReason.AUTO_HARVEST_TO_RETAIL, TransferReason.fromWire("auto_harvest_to_retail"))

        val broilerFlock = Flock(
            id = "b1",
            name = "Broilers Batch 1",
            initialCount = 200L,
            currentCount = 180L,
            totalMortality = 20L,
            totalBirdsHarvested = 60L,
            totalMeatYieldKg = 108.0,
            acquisitionCostKes = 18_000.0,
            totalFeedCostKes = 36_000.0
        )
        // Effective birds = 200 - 20 = 180; Total cost = 54,000 -> KES 300/bird -> 60 birds = 18,000
        assertEquals(18_000.0, BusinessCalculations.allocatedFlockHarvestCostKes(broilerFlock, 60L), 0.01)
        assertEquals(1.8, BusinessCalculations.flockMeatYieldPerBirdKg(broilerFlock), 0.01)

        val inv = listOf(
            InventoryItem(
                sku = "MEAT-01",
                name = "Dressed Broiler",
                category = InventoryCategory.MEAT.wire,
                sourceDepartment = Department.POULTRY.wire,
                originLabel = "Broilers Batch 1",
                unit = "kg",
                poultryQty = 20.0,
                retailQty = 30.0,
                totalQty = 50.0,
                avgUnitCostKes = 250.0
            ),
            InventoryItem(
                sku = "CRP-02",
                name = "Dry Maize",
                category = InventoryCategory.CROP_PRODUCE.wire,
                sourceDepartment = Department.CROPS.wire,
                originLabel = "Plot North",
                unit = "kg",
                cropQty = 100.0,
                totalQty = 100.0,
                avgUnitCostKes = 45.0
            ),
            InventoryItem(
                sku = "RET-01",
                name = "Cooking Oil",
                category = InventoryCategory.RETAIL_GOODS.wire,
                sourceDepartment = Department.RETAIL_SHOP.wire,
                unit = "L",
                retailQty = 10.0,
                totalQty = 10.0,
                avgUnitCostKes = 220.0
            )
        )
        val byOrigin = BusinessCalculations.calculateInventoryValuationByOrigin(inv)
        assertEquals(12_500.0, byOrigin[Department.POULTRY] ?: 0.0, 0.01)
        assertEquals(4_500.0, byOrigin[Department.CROPS] ?: 0.0, 0.01)
        assertEquals(2_200.0, byOrigin[Department.RETAIL_SHOP] ?: 0.0, 0.01)
        assertEquals(0.0, byOrigin[Department.GENERAL_FARM] ?: 0.0, 0.01)

        val prodCsv = ReportExportService.generateCsv(
            kind = ReportKind.PRODUCTION_REPORT,
            farmName = "MamaFarm Nakuru",
            pnl = BusinessCalculations.calculateConsolidatedPnl(emptyList()),
            wallets = BusinessCalculations.calculateWalletBalances(emptyList(), emptyList(), emptyList(), inv),
            inventory = inv,
            sales = emptyList(),
            flocks = listOf(broilerFlock),
            crops = emptyList(),
            customers = emptyList(),
            suppliers = emptyList()
        )
        assertTrue(prodCsv.contains("Harvested: 60 (108.0 kg)"))
    }

    @Test
    fun `navigation policy resolves root session route from auth and membership state`() {
        val farm = Farm(id = "f1", name = "Nakuru Main")
        val activeMember = FarmMember(uid = "u1", role = StaffRole.SUPERVISOR.wire, active = true)
        val disabledMember = FarmMember(uid = "u1", role = StaffRole.SUPERVISOR.wire, active = false)

        assertEquals(
            RootSessionRoute.AUTH,
            NavigationPolicy.resolveRootSessionRoute(isSignedIn = false, workspaceState = WorkspaceState.Loading)
        )
        assertEquals(
            RootSessionRoute.LOADING,
            NavigationPolicy.resolveRootSessionRoute(isSignedIn = true, workspaceState = WorkspaceState.Loading)
        )
        assertEquals(
            RootSessionRoute.ERROR,
            NavigationPolicy.resolveRootSessionRoute(isSignedIn = true, workspaceState = WorkspaceState.Error("Offline"))
        )
        assertEquals(
            RootSessionRoute.WORKSPACE_SETUP,
            NavigationPolicy.resolveRootSessionRoute(
                isSignedIn = true,
                workspaceState = WorkspaceState.Ready(null, emptyList(), null, emptyList(), null, emptyList(), emptyList())
            )
        )
        assertEquals(
            RootSessionRoute.ACCESS_DISABLED,
            NavigationPolicy.resolveRootSessionRoute(
                isSignedIn = true,
                workspaceState = WorkspaceState.Ready(null, listOf(farm), farm, listOf(disabledMember), disabledMember, emptyList(), emptyList())
            )
        )
        assertEquals(
            RootSessionRoute.SHELL,
            NavigationPolicy.resolveRootSessionRoute(
                isSignedIn = true,
                workspaceState = WorkspaceState.Ready(null, listOf(farm), farm, listOf(activeMember), activeMember, emptyList(), emptyList())
            )
        )
    }

    @Test
    fun `navigation policy filters bottom tabs more hub cards and route guards per role`() {
        val owner = RolePolicy.capabilitiesFor(StaffRole.OWNER)
        val manager = RolePolicy.capabilitiesFor(StaffRole.MANAGER)
        val supervisor = RolePolicy.capabilitiesFor(StaffRole.SUPERVISOR)
        val cashier = RolePolicy.capabilitiesFor(StaffRole.CASHIER)
        val accountant = RolePolicy.capabilitiesFor(StaffRole.ACCOUNTANT)

        assertEquals(
            listOf(TopSection.OVERVIEW, TopSection.POS, TopSection.FARM_OPS, TopSection.INVENTORY, TopSection.MORE),
            NavigationPolicy.visibleTopSections(owner)
        )
        assertEquals(
            NavigationPolicy.visibleTopSections(owner),
            NavigationPolicy.visibleTopSections(manager)
        )
        assertEquals(
            listOf(TopSection.OVERVIEW, TopSection.FARM_OPS, TopSection.INVENTORY, TopSection.MORE),
            NavigationPolicy.visibleTopSections(supervisor)
        )
        assertEquals(
            listOf(TopSection.OVERVIEW, TopSection.POS, TopSection.MORE),
            NavigationPolicy.visibleTopSections(cashier)
        )
        assertEquals(
            listOf(TopSection.OVERVIEW, TopSection.INVENTORY, TopSection.MORE),
            NavigationPolicy.visibleTopSections(accountant)
        )

        // Supervisor More hub omits Finance & Reports/Audit
        assertEquals(
            listOf(MoreModuleKey.APPROVALS, MoreModuleKey.TASKS, MoreModuleKey.TEAM_WORKSPACES),
            NavigationPolicy.visibleMoreModules(supervisor)
        )
        // Cashier More hub keeps Contacts, Approvals, Tasks, Workspaces and omits Reports/Audit
        assertEquals(
            listOf(MoreModuleKey.FINANCE_CONTACTS, MoreModuleKey.APPROVALS, MoreModuleKey.TASKS, MoreModuleKey.TEAM_WORKSPACES),
            NavigationPolicy.visibleMoreModules(cashier)
        )
        assertEquals(2, NavigationPolicy.defaultFinanceTab(cashier))
        assertEquals(0, NavigationPolicy.defaultFinanceTab(accountant))

        // Route RBAC guards
        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.POS, 0, supervisor))
        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_FINANCE_PATTERN, 0, supervisor))
        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_ADMIN_PATTERN, 0, supervisor))
        assertTrue(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_ADMIN_PATTERN, 2, supervisor))

        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.FARM_OPS_PATTERN, 0, cashier))
        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.INVENTORY, 0, cashier))
        assertTrue(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_FINANCE_PATTERN, 2, cashier))
        assertTrue(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_ADMIN_PATTERN, 2, cashier))
        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_ADMIN_PATTERN, 0, cashier))

        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.POS, 0, accountant))
        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.FARM_OPS_PATTERN, 0, accountant))
        assertTrue(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_ADMIN_PATTERN, 0, accountant))

        // Activity Log dedicated route & module card gated by canViewAuditLogs
        assertTrue(NavigationPolicy.visibleMoreModules(owner).contains(MoreModuleKey.ACTIVITY_LOG))
        assertTrue(NavigationPolicy.visibleMoreModules(manager).contains(MoreModuleKey.ACTIVITY_LOG))
        assertTrue(NavigationPolicy.visibleMoreModules(accountant).contains(MoreModuleKey.ACTIVITY_LOG))
        assertFalse(NavigationPolicy.visibleMoreModules(supervisor).contains(MoreModuleKey.ACTIVITY_LOG))
        assertFalse(NavigationPolicy.visibleMoreModules(cashier).contains(MoreModuleKey.ACTIVITY_LOG))

        assertTrue(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_ACTIVITY_LOG, 0, owner))
        assertTrue(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_ACTIVITY_LOG, 0, accountant))
        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_ACTIVITY_LOG, 0, supervisor))
        assertFalse(NavigationPolicy.isShellRouteAllowed(ShellRoutes.MORE_ACTIVITY_LOG, 0, cashier))
        assertEquals("Activity Log", NavigationPolicy.titleForRoute(ShellRoutes.MORE_ACTIVITY_LOG, 0, owner))
    }

    @Test
    fun `egg inventory credit helper auto-converts trays dozens and pieces accurately`() {
        assertEquals(10.0, BusinessCalculations.suggestEggInventoryCreditQty(300L, "trays"), 0.01)
        assertEquals(1.5, BusinessCalculations.suggestEggInventoryCreditQty(45L, "Tray"), 0.01)
        assertEquals(2.0, BusinessCalculations.suggestEggInventoryCreditQty(24L, "dozens"), 0.01)
        assertEquals(75.0, BusinessCalculations.suggestEggInventoryCreditQty(75L, "pcs"), 0.01)
        assertEquals(0.0, BusinessCalculations.suggestEggInventoryCreditQty(0L, "trays"), 0.01)

        assertEquals("10", FormatUtils.formatEditableQty(10.0))
        assertEquals("1.5", FormatUtils.formatEditableQty(1.5))
        assertEquals("", FormatUtils.formatEditableQty(0.0))
    }

    @Test
    fun `crop stage enum maps wire statuses transitions cleanly and calculates crop cost per usable unit`() {
        assertEquals(CropStage.PLANTED, CropStage.fromWire("planted"))
        assertEquals(CropStage.GROWING, CropStage.fromWire("growing"))
        assertEquals(CropStage.HARVESTED, CropStage.fromWire("harvested"))
        assertEquals(CropStage.CLOSED, CropStage.fromWire("closed"))
        assertEquals(CropStage.PLANTED, CropStage.fromWire("unknown"))

        assertEquals(CropStage.GROWING, CropStage.PLANTED.nextExplicitStage())
        assertEquals(CropStage.CLOSED, CropStage.GROWING.nextExplicitStage())
        assertEquals(CropStage.CLOSED, CropStage.HARVESTED.nextExplicitStage())
        assertNull(CropStage.CLOSED.nextExplicitStage())

        val crop = CropCycle(
            id = "c1",
            cropName = "Sukuma Wiki",
            accumulatedCostKes = 6_400.0,
            harvestedGrossQty = 180.0,
            harvestedLossQty = 20.0,
            usableYieldQty = 160.0,
            status = CropStage.HARVESTED.wire
        )
        assertEquals(40.0, BusinessCalculations.cropCostPerUsableUnit(crop), 0.01)
    }

    @Test
    fun `store stock summaries compute department counts valuations and highest stock store accurately`() {
        val eggs = InventoryItem(
            id = "e1",
            name = "Layer Eggs",
            unit = "trays",
            poultryQty = 10.0,
            retailQty = 4.0,
            totalQty = 14.0,
            avgUnitCostKes = 300.0
        )
        val maize = InventoryItem(
            id = "m1",
            name = "Dry Maize",
            unit = "kg",
            centralStoreQty = 20.0,
            cropQty = 80.0,
            totalQty = 100.0,
            avgUnitCostKes = 50.0
        )
        val summaries = BusinessCalculations.calculateStoreStockSummaries(listOf(eggs, maize))
            .associateBy { it.location }

        assertEquals(1, summaries[StockLocation.CENTRAL_STORE]?.stockedSkuCount)
        assertEquals(1_000.0, summaries[StockLocation.CENTRAL_STORE]?.valuationKes ?: 0.0, 0.01)

        assertEquals(1, summaries[StockLocation.POULTRY]?.stockedSkuCount)
        assertEquals(3_000.0, summaries[StockLocation.POULTRY]?.valuationKes ?: 0.0, 0.01)

        assertEquals(1, summaries[StockLocation.CROPS]?.stockedSkuCount)
        assertEquals(4_000.0, summaries[StockLocation.CROPS]?.valuationKes ?: 0.0, 0.01)

        assertEquals(1, summaries[StockLocation.RETAIL_SHOP]?.stockedSkuCount)
        assertEquals(1_200.0, summaries[StockLocation.RETAIL_SHOP]?.valuationKes ?: 0.0, 0.01)

        assertEquals(StockLocation.POULTRY, BusinessCalculations.highestStockLocationFor(eggs))
        assertEquals(StockLocation.CROPS, BusinessCalculations.highestStockLocationFor(maize))
        assertEquals(StockLocation.CENTRAL_STORE, BusinessCalculations.highestStockLocationFor(InventoryItem(id = "z")))
    }

    @Test
    fun `activity log filtering and compliance csv export honor department entity actor and query filters`() {
        val log1 = AuditLog(
            id = "a1",
            actorUid = "u-jane",
            actorName = "Jane Supervisor",
            actorRole = StaffRole.SUPERVISOR.wire,
            department = Department.POULTRY.wire,
            action = "EGG_COLLECTION",
            entityType = "Flock",
            entityId = "fl-1",
            summary = "Collected 120 usable eggs from Layers House 1"
        )
        val log2 = AuditLog(
            id = "a2",
            actorUid = "u-jane",
            actorName = "Jane Supervisor",
            actorRole = StaffRole.SUPERVISOR.wire,
            department = Department.CROPS.wire,
            action = "CROP_HARVEST",
            entityType = "CropCycle",
            entityId = "cr-9",
            summary = "Harvested 80 kg Grade A sukuma from Block B"
        )
        val log3 = AuditLog(
            id = "a3",
            actorUid = "u-peter",
            actorName = "Peter Cashier",
            actorRole = StaffRole.CASHIER.wire,
            department = Department.RETAIL_SHOP.wire,
            action = "POS_SALE",
            entityType = "Sale",
            entityId = "sl-44",
            summary = "Completed retail receipt MF-1002 via M-Pesa"
        )
        val all = listOf(log1, log2, log3)
        val actors = listOf(
            AuditActorOption("u-jane", "Jane Supervisor", "Supervisor"),
            AuditActorOption("u-peter", "Peter Cashier", "Shop Cashier")
        )

        assertEquals(listOf(log2), filterAuditLogs(all, "", Department.CROPS, null, null))
        assertEquals(listOf(log3), filterAuditLogs(all, "", null, "Sale", null))
        assertEquals(listOf(log1, log2), filterAuditLogs(all, "", null, null, "u-jane"))
        assertEquals(listOf(log1), filterAuditLogs(all, "Layers", null, null, "u-jane"))
        assertEquals("Crop Cycle", formatAuditEntityLabel("CropCycle"))

        val desc = buildAuditFilterDescription(
            query = "Layers",
            department = Department.POULTRY,
            entityType = "Flock",
            actorOptions = actors,
            selectedActorKey = "u-jane"
        )
        assertTrue(desc.contains("Dept: Poultry"))
        assertTrue(desc.contains("Entity: Flock"))
        assertTrue(desc.contains("Actor: Jane Supervisor"))

        val csv = ReportExportService.generateAuditCsv("Nakuru Main", listOf(log1), desc)
        assertTrue(csv.contains("# MamaFarm Compliance Activity Log — Nakuru Main"))
        assertTrue(csv.contains("# Filters: $desc"))
        assertTrue(csv.contains("# Total Matched Events: 1"))
        assertTrue(csv.contains("\"EGG_COLLECTION\""))
        assertTrue(csv.contains("\"Jane Supervisor\""))
        assertFalse(csv.contains("MF-1002"))
    }

    @Test
    fun `daily cash flow sums today active sales and payments minus expenses and payables while excluding cogs voided and prior days`() {
        val refMillis = 1_780_000_000_000L
        val sameDayMorning = Timestamp(Date(refMillis - 3_600_000L))
        val twoDaysAgo = Timestamp(Date(refMillis - 2L * 24L * 3_600_000L))

        val sales = listOf(
            Sale(id = "s1", totalKes = 3_500.0, voided = false, createdAt = sameDayMorning),
            Sale(id = "s2", totalKes = 1_200.0, voided = false, createdAt = null), // pending local write = today
            Sale(id = "s3", totalKes = 900.0, voided = true, createdAt = sameDayMorning), // voided excluded
            Sale(id = "s4", totalKes = 8_000.0, voided = false, createdAt = twoDaysAgo) // old excluded
        )
        val ledger = listOf(
            // POS auto-generated income row must not double-count retail sales
            LedgerEntry(id = "l1", entryType = "income", amountKes = 3_500.0, referenceId = "s1", createdAt = sameDayMorning),
            // Customer credit collection counts toward inflows
            LedgerEntry(id = "l2", entryType = "receivable_payment", amountKes = 800.0, createdAt = sameDayMorning),
            // COGS is non-cash accrual, excluded from cash outflows
            LedgerEntry(id = "l3", entryType = "cogs", amountKes = 2_100.0, createdAt = sameDayMorning),
            // Operational expense & supplier payment count toward outflows
            LedgerEntry(id = "l4", entryType = "expense", amountKes = 1_500.0, createdAt = sameDayMorning),
            LedgerEntry(id = "l5", entryType = "payable_payment", amountKes = 400.0, createdAt = null),
            // Prior day expense excluded
            LedgerEntry(id = "l6", entryType = "expense", amountKes = 9_999.0, createdAt = twoDaysAgo)
        )

        val summary = BusinessCalculations.calculateDailyCashFlow(
            sales = sales,
            ledgerEntries = ledger,
            referenceTimeMillis = refMillis
        )

        assertEquals(4_700.0, summary.retailSalesKes, 0.01)
        assertEquals(2, summary.salesCount)
        assertEquals(800.0, summary.paymentsCollectedKes, 0.01)
        assertEquals(1, summary.paymentsCount)
        assertEquals(5_500.0, summary.totalInflowsKes, 0.01)
        assertEquals(1_500.0, summary.operationalExpensesKes, 0.01)
        assertEquals(400.0, summary.payableSettlementsKes, 0.01)
        assertEquals(1_900.0, summary.totalOutflowsKes, 0.01)
        assertEquals(2, summary.outflowsCount)
        assertEquals(3_600.0, summary.netCashFlowKes, 0.01)
    }
}
