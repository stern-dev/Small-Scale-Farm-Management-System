package com.example.domain.logic

import com.example.domain.model.CropCycle
import com.example.domain.model.Customer
import com.example.domain.model.Department
import com.example.domain.model.Flock
import com.example.domain.model.InventoryItem
import com.example.domain.model.LedgerEntry
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Sale
import com.example.domain.model.StockLocation
import com.example.domain.model.Supplier
import com.google.firebase.Timestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

data class CartLine(
    val item: InventoryItem,
    val quantity: Double
) {
    val lineTotalKes: Double get() = quantity * item.retailPriceKes
    val lineCogsKes: Double get() = quantity * item.avgUnitCostKes
}

data class CartSummary(
    val subtotalKes: Double,
    val discountKes: Double,
    val discountPercent: Double,
    val netTotalKes: Double,
    val totalCogsKes: Double,
    val grossMarginKes: Double,
    val grossMarginPercent: Double
)

data class WalletBalances(
    val cashKes: Double,
    val mpesaKes: Double,
    val bankKes: Double,
    val receivablesKes: Double,
    val payablesKes: Double,
    val inventoryValuationKes: Double
) {
    val liquidTotalKes: Double get() = cashKes + mpesaKes + bankKes
}

data class DepartmentPnl(
    val department: Department,
    val revenueKes: Double,
    val cogsKes: Double,
    val expensesKes: Double
) {
    val netProfitKes: Double get() = revenueKes - cogsKes - expensesKes
}

data class StoreStockSummary(
    val location: StockLocation,
    val stockedSkuCount: Int,
    val totalUnits: Double,
    val valuationKes: Double
)

data class ConsolidatedPnl(
    val departments: List<DepartmentPnl>,
    val totalRevenueKes: Double,
    val totalCogsKes: Double,
    val totalExpensesKes: Double
) {
    val netProfitKes: Double get() = totalRevenueKes - totalCogsKes - totalExpensesKes
}

data class DailyCashFlowSummary(
    val retailSalesKes: Double,
    val salesCount: Int,
    val paymentsCollectedKes: Double,
    val paymentsCount: Int,
    val operationalExpensesKes: Double,
    val payableSettlementsKes: Double,
    val outflowsCount: Int,
    val totalInflowsKes: Double,
    val totalOutflowsKes: Double,
    val netCashFlowKes: Double
)

object BusinessCalculations {

    fun calculateCartSummary(lines: List<CartLine>, discountKes: Double): CartSummary {
        val subtotal = lines.sumOf { it.lineTotalKes }
        val clampedDiscount = discountKes.coerceIn(0.0, subtotal)
        val discountPct = if (subtotal > 0.0) (clampedDiscount / subtotal) * 100.0 else 0.0
        val netTotal = (subtotal - clampedDiscount).coerceAtLeast(0.0)
        val cogs = lines.sumOf { it.lineCogsKes }
        val margin = netTotal - cogs
        val marginPct = if (netTotal > 0.0) (margin / netTotal) * 100.0 else 0.0
        return CartSummary(
            subtotalKes = roundCurrency(subtotal),
            discountKes = roundCurrency(clampedDiscount),
            discountPercent = discountPct,
            netTotalKes = roundCurrency(netTotal),
            totalCogsKes = roundCurrency(cogs),
            grossMarginKes = roundCurrency(margin),
            grossMarginPercent = marginPct
        )
    }

    fun calculateWeightedAverageUnitCost(
        existingQty: Double,
        existingAvgCostKes: Double,
        addedQty: Double,
        addedUnitCostKes: Double
    ): Double {
        if (addedQty <= 0.0) return existingAvgCostKes
        val safeOldQty = max(0.0, existingQty)
        val totalQty = safeOldQty + addedQty
        if (totalQty <= 0.0) return 0.0
        val totalValue = (safeOldQty * existingAvgCostKes) + (addedQty * addedUnitCostKes)
        return roundCurrency(totalValue / totalQty)
    }

    fun flockMortalityRatePercent(flock: Flock): Double {
        if (flock.initialCount <= 0L) return 0.0
        return (flock.totalMortality.toDouble() / flock.initialCount.toDouble()) * 100.0
    }

    fun flockLayingRatePercent(usableEggsTodayOrTotal: Long, currentBirdCount: Long): Double {
        if (currentBirdCount <= 0L) return 0.0
        return (usableEggsTodayOrTotal.toDouble() / currentBirdCount.toDouble()) * 100.0
    }

    fun feedCostPerUsableEgg(flock: Flock): Double {
        if (flock.totalEggsUsable <= 0L) return 0.0
        return flock.totalFeedCostKes / flock.totalEggsUsable.toDouble()
    }

    fun suggestEggInventoryCreditQty(usableEggs: Long, unit: String): Double {
        if (usableEggs <= 0L) return 0.0
        val normalized = unit.trim().lowercase(Locale.US)
        return when {
            "tray" in normalized || "crate" in normalized -> roundCurrency(usableEggs.toDouble() / 30.0)
            "dozen" in normalized || "doz" in normalized -> roundCurrency(usableEggs.toDouble() / 12.0)
            else -> usableEggs.toDouble()
        }
    }

    fun cropCostPerUsableUnit(crop: CropCycle): Double {
        if (crop.usableYieldQty <= 0.0) return 0.0
        return roundCurrency(crop.accumulatedCostKes / crop.usableYieldQty)
    }

    fun allocatedFlockHarvestCostKes(flock: Flock, birdsHarvested: Long): Double {
        if (birdsHarvested <= 0L) return 0.0
        val effectiveBatchBirds = max(1L, flock.initialCount - flock.totalMortality)
        val totalFlockCost = (flock.acquisitionCostKes + flock.totalFeedCostKes).coerceAtLeast(0.0)
        if (totalFlockCost <= 0.0) return 0.0
        return roundCurrency(totalFlockCost * (birdsHarvested.toDouble() / effectiveBatchBirds.toDouble()))
    }

    fun flockMeatYieldPerBirdKg(flock: Flock): Double {
        if (flock.totalBirdsHarvested <= 0L) return 0.0
        return flock.totalMeatYieldKg / flock.totalBirdsHarvested.toDouble()
    }

    fun calculateInventoryValuation(items: List<InventoryItem>): Double =
        roundCurrency(items.sumOf { it.totalQty * it.avgUnitCostKes })

    fun calculateInventoryValuationByOrigin(items: List<InventoryItem>): Map<Department, Double> =
        Department.entries.associateWith { dept ->
            roundCurrency(
                items.filter { it.originDepartment() == dept }
                    .sumOf { it.totalQty * it.avgUnitCostKes }
            )
        }

    fun calculateStoreStockSummaries(items: List<InventoryItem>): List<StoreStockSummary> =
        StockLocation.entries.map { loc ->
            val stocked = items.filter { it.qtyIn(loc) > 0.0 }
            val units = roundCurrency(stocked.sumOf { it.qtyIn(loc) })
            val valuation = roundCurrency(stocked.sumOf { it.qtyIn(loc) * it.avgUnitCostKes })
            StoreStockSummary(
                location = loc,
                stockedSkuCount = stocked.size,
                totalUnits = units,
                valuationKes = valuation
            )
        }

    fun highestStockLocationFor(item: InventoryItem): StockLocation =
        StockLocation.entries
            .maxByOrNull { item.qtyIn(it) }
            ?.takeIf { item.qtyIn(it) > 0.0 }
            ?: StockLocation.CENTRAL_STORE

    fun calculateWalletBalances(
        ledgerEntries: List<LedgerEntry>,
        customers: List<Customer>,
        suppliers: List<Supplier>,
        inventoryItems: List<InventoryItem>
    ): WalletBalances {
        var cash = 0.0
        var mpesa = 0.0
        var bank = 0.0

        ledgerEntries.forEach { entry ->
            val signedDelta = when (entry.entryType) {
                "income", "receivable_payment" -> entry.amountKes
                "expense", "payable_payment" -> -entry.amountKes
                else -> 0.0 // cogs & credit sales do not move cash/mpesa/bank directly
            }
            when (entry.channel) {
                PaymentMethod.CASH.wire -> cash += signedDelta
                PaymentMethod.MPESA.wire -> mpesa += signedDelta
                PaymentMethod.BANK.wire -> bank += signedDelta
            }
        }

        val receivables = customers.sumOf { it.balanceDueKes }
        val payables = suppliers.sumOf { it.balancePayableKes }
        val inventoryVal = calculateInventoryValuation(inventoryItems)

        return WalletBalances(
            cashKes = roundCurrency(cash),
            mpesaKes = roundCurrency(mpesa),
            bankKes = roundCurrency(bank),
            receivablesKes = roundCurrency(receivables),
            payablesKes = roundCurrency(payables),
            inventoryValuationKes = inventoryVal
        )
    }

    fun calculateConsolidatedPnl(ledgerEntries: List<LedgerEntry>): ConsolidatedPnl {
        val depts = Department.entries.map { dept ->
            val deptEntries = ledgerEntries.filter { it.department == dept.wire }
            val revenue = deptEntries.filter { it.entryType == "income" }.sumOf { it.amountKes }
            val cogs = deptEntries.filter { it.entryType == "cogs" }.sumOf { it.amountKes }
            val expenses = deptEntries.filter { it.entryType == "expense" }.sumOf { it.amountKes }
            DepartmentPnl(
                department = dept,
                revenueKes = roundCurrency(revenue),
                cogsKes = roundCurrency(cogs),
                expensesKes = roundCurrency(expenses)
            )
        }
        return ConsolidatedPnl(
            departments = depts,
            totalRevenueKes = roundCurrency(depts.sumOf { it.revenueKes }),
            totalCogsKes = roundCurrency(depts.sumOf { it.cogsKes }),
            totalExpensesKes = roundCurrency(depts.sumOf { it.expensesKes })
        )
    }

    fun calculateActiveSalesSummary(sales: List<Sale>): Pair<Double, Double> {
        val active = sales.filter { !it.voided }
        val revenue = roundCurrency(active.sumOf { it.totalKes })
        val cogs = roundCurrency(active.sumOf { it.cogsKes })
        return revenue to cogs
    }

    fun calculateDailyCashFlow(
        sales: List<Sale>,
        ledgerEntries: List<LedgerEntry>,
        referenceTimeMillis: Long = System.currentTimeMillis()
    ): DailyCashFlowSummary {
        val cal = Calendar.getInstance().apply {
            timeInMillis = referenceTimeMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayStartMillis = cal.timeInMillis
        cal.add(Calendar.DAY_OF_MONTH, 1)
        val dayEndMillis = cal.timeInMillis

        val todayActiveSales = sales.filter {
            !it.voided && isSameLocalCalendarDay(it.createdAt, dayStartMillis, dayEndMillis)
        }
        val retailSalesKes = roundCurrency(todayActiveSales.sumOf { it.totalKes })

        val todayLedger = ledgerEntries.filter {
            isSameLocalCalendarDay(it.createdAt, dayStartMillis, dayEndMillis)
        }
        val todayPayments = todayLedger.filter { it.entryType == "receivable_payment" }
        val paymentsCollectedKes = roundCurrency(todayPayments.sumOf { it.amountKes })

        val todayExpenses = todayLedger.filter { it.entryType == "expense" }
        val todayPayables = todayLedger.filter { it.entryType == "payable_payment" }
        val operationalExpensesKes = roundCurrency(todayExpenses.sumOf { it.amountKes })
        val payableSettlementsKes = roundCurrency(todayPayables.sumOf { it.amountKes })

        val totalInflowsKes = roundCurrency(retailSalesKes + paymentsCollectedKes)
        val totalOutflowsKes = roundCurrency(operationalExpensesKes + payableSettlementsKes)
        val netCashFlowKes = roundCurrency(totalInflowsKes - totalOutflowsKes)

        return DailyCashFlowSummary(
            retailSalesKes = retailSalesKes,
            salesCount = todayActiveSales.size,
            paymentsCollectedKes = paymentsCollectedKes,
            paymentsCount = todayPayments.size,
            operationalExpensesKes = operationalExpensesKes,
            payableSettlementsKes = payableSettlementsKes,
            outflowsCount = todayExpenses.size + todayPayables.size,
            totalInflowsKes = totalInflowsKes,
            totalOutflowsKes = totalOutflowsKes,
            netCashFlowKes = netCashFlowKes
        )
    }

    private fun isSameLocalCalendarDay(
        timestamp: Timestamp?,
        dayStartMillis: Long,
        dayEndMillis: Long
    ): Boolean {
        val millis = timestamp?.toDate()?.time ?: return true
        return millis in dayStartMillis until dayEndMillis
    }

    fun roundCurrency(value: Double): Double = (value * 100.0).roundToLong() / 100.0
}

object FormatUtils {
    private val numberFormat = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    private val qtyFormat = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }
    private val dateTimeFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US)
    private val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.US)

    fun formatKes(amount: Double): String = "KES ${numberFormat.format(amount)}"

    fun formatQty(qty: Double, unit: String): String = "${qtyFormat.format(qty)} $unit"

    fun formatPercent(pct: Double): String = String.format(Locale.US, "%.1f%%", pct)

    fun formatDateTime(millis: Long): String = dateTimeFormat.format(Date(millis))

    fun formatDate(millis: Long): String = dateFormat.format(Date(millis))

    fun formatEditableQty(qty: Double): String {
        if (qty <= 0.0) return ""
        val asLong = qty.toLong()
        return if (kotlin.math.abs(qty - asLong.toDouble()) < 0.0001) {
            asLong.toString()
        } else {
            String.format(Locale.US, "%.2f", qty).trimEnd('0').trimEnd('.')
        }
    }
}
