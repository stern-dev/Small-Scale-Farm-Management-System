package com.example

import com.example.domain.export.ReportExportService
import com.example.domain.export.ReportKind
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.CartLine
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RolePolicy
import com.example.domain.model.CropCycle
import com.example.domain.model.Customer
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.Flock
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.LedgerEntry
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Sale
import com.example.domain.model.SaleLineItem
import com.example.domain.model.StaffRole
import com.example.domain.model.Supplier
import com.example.domain.model.TransferReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
