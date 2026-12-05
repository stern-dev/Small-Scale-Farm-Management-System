package com.example.domain.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.ConsolidatedPnl
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.WalletBalances
import com.example.domain.model.AuditLog
import com.example.domain.model.CropCycle
import com.example.domain.model.Customer
import com.example.domain.model.Department
import com.example.domain.model.Flock
import com.example.domain.model.InventoryItem
import com.example.domain.model.Sale
import com.example.domain.model.SaleLineItem
import com.example.domain.model.StaffRole
import com.example.domain.model.Supplier
import java.io.File
import java.io.OutputStream

enum class ReportKind(val title: String, val fileSlug: String) {
    FINANCIAL_PNL("Financial P&L & Cashbook", "mamafarm_financial_pnl"),
    INVENTORY_VALUATION("Inventory Valuation", "mamafarm_inventory_valuation"),
    SALES_MPESA("Sales & M-Pesa Reconciliation", "mamafarm_sales_reconciliation"),
    PRODUCTION_REPORT("Poultry & Crop Production", "mamafarm_production_report"),
    CONTACTS_AGING("Receivables & Payables", "mamafarm_receivables_payables")
}

object ReportExportService {

    fun generateCsv(
        kind: ReportKind,
        farmName: String,
        pnl: ConsolidatedPnl,
        wallets: WalletBalances,
        inventory: List<InventoryItem>,
        sales: List<Sale>,
        flocks: List<Flock>,
        crops: List<CropCycle>,
        customers: List<Customer>,
        suppliers: List<Supplier>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# MamaFarm Report: ${kind.title} — $farmName")
        sb.appendLine("# Generated: ${FormatUtils.formatDateTime(System.currentTimeMillis())}")
        when (kind) {
            ReportKind.FINANCIAL_PNL -> {
                sb.appendLine("Department,Revenue_KES,COGS_KES,Expenses_KES,Net_Profit_KES")
                pnl.departments.forEach { d ->
                    sb.appendLine("${csvEsc(d.department.label)},${d.revenueKes},${d.cogsKes},${d.expensesKes},${d.netProfitKes}")
                }
                sb.appendLine("CONSOLIDATED,${pnl.totalRevenueKes},${pnl.totalCogsKes},${pnl.totalExpensesKes},${pnl.netProfitKes}")
                sb.appendLine()
                sb.appendLine("Wallet,Balance_KES")
                sb.appendLine("Cash on Hand,${wallets.cashKes}")
                sb.appendLine("M-Pesa,${wallets.mpesaKes}")
                sb.appendLine("Bank,${wallets.bankKes}")
                sb.appendLine("Accounts Receivable,${wallets.receivablesKes}")
                sb.appendLine("Accounts Payable,${wallets.payablesKes}")
                sb.appendLine("Inventory Valuation,${wallets.inventoryValuationKes}")
            }
            ReportKind.INVENTORY_VALUATION -> {
                sb.appendLine("SKU,Name,Category,Unit,Central,Poultry,Crops,Retail,Total,AvgUnitCost_KES,RetailPrice_KES,Valuation_KES,SourceDept,Origin")
                inventory.forEach { i ->
                    val valKes = BusinessCalculations.roundCurrency(i.totalQty * i.avgUnitCostKes)
                    sb.appendLine("${csvEsc(i.sku)},${csvEsc(i.name)},${csvEsc(i.category)},${csvEsc(i.unit)},${i.centralStoreQty},${i.poultryQty},${i.cropQty},${i.retailQty},${i.totalQty},${i.avgUnitCostKes},${i.retailPriceKes},$valKes,${csvEsc(i.originDepartment().label)},${csvEsc(i.originLabel ?: "")}")
                }
            }
            ReportKind.SALES_MPESA -> {
                sb.appendLine("Receipt,Date,Customer,Cashier,PaymentMethod,MpesaCode,Subtotal_KES,Discount_KES,Total_KES,COGS_KES,Voided")
                sales.forEach { s ->
                    val dt = s.createdAt?.toDate()?.time?.let { FormatUtils.formatDateTime(it) } ?: "Pending"
                    sb.appendLine("${csvEsc(s.receiptNumber)},${csvEsc(dt)},${csvEsc(s.customerName)},${csvEsc(s.cashierName)},${csvEsc(s.paymentMethod)},${csvEsc(s.mpesaCode ?: "")},${s.subtotalKes},${s.discountKes},${s.totalKes},${s.cogsKes},${s.voided}")
                }
            }
            ReportKind.PRODUCTION_REPORT -> {
                sb.appendLine("Type,Name,Location_Or_Plot,Status,Primary_Metric,Secondary_Metric,Cost_KES")
                flocks.forEach { f ->
                    val mortPct = FormatUtils.formatPercent(BusinessCalculations.flockMortalityRatePercent(f))
                    val harvestInfo = if (f.totalBirdsHarvested > 0L) " | Harvested: ${f.totalBirdsHarvested} (${f.totalMeatYieldKg} kg)" else ""
                    sb.appendLine("Poultry Flock,${csvEsc(f.name)},${csvEsc(f.houseName)},${csvEsc(f.status)},Usable Eggs: ${f.totalEggsUsable},Live Birds: ${f.currentCount} (Mort $mortPct)$harvestInfo,${f.totalFeedCostKes + f.acquisitionCostKes}")
                }
                crops.forEach { c ->
                    val unitCost = BusinessCalculations.cropCostPerUsableUnit(c)
                    sb.appendLine("Crop Cycle,${csvEsc(c.cropName)},${csvEsc(c.plotName)},${csvEsc(c.status)},Usable Yield: ${c.usableYieldQty},Loss: ${c.harvestedLossQty} (Unit Cost KES $unitCost),${c.accumulatedCostKes}")
                }
            }
            ReportKind.CONTACTS_AGING -> {
                sb.appendLine("PartyType,Name,Phone,Category_Or_Type,CreditLimit_KES,OutstandingBalance_KES")
                customers.forEach { c ->
                    sb.appendLine("Customer (Receivable),${csvEsc(c.name)},${csvEsc(c.phone)},${csvEsc(c.customerType)},${c.creditLimitKes},${c.balanceDueKes}")
                }
                suppliers.forEach { s ->
                    sb.appendLine("Supplier (Payable),${csvEsc(s.name)},${csvEsc(s.phone)},${csvEsc(s.category)},0,${s.balancePayableKes}")
                }
            }
        }
        return sb.toString()
    }

    fun writePdfReport(
        output: OutputStream,
        kind: ReportKind,
        farmName: String,
        pnl: ConsolidatedPnl,
        wallets: WalletBalances,
        inventory: List<InventoryItem>,
        sales: List<Sale>,
        flocks: List<Flock>,
        crops: List<CropCycle>,
        customers: List<Customer>,
        suppliers: List<Supplier>
    ) {
        val lines = buildReportLines(kind, farmName, pnl, wallets, inventory, sales, flocks, crops, customers, suppliers)
        writeLinesToPdf(output, "MamaFarm — ${kind.title}", lines)
    }

    fun generateAuditCsv(
        farmName: String,
        logs: List<AuditLog>,
        filterDescription: String
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# MamaFarm Compliance Activity Log — $farmName")
        sb.appendLine("# Generated: ${FormatUtils.formatDateTime(System.currentTimeMillis())}")
        sb.appendLine("# Filters: $filterDescription")
        sb.appendLine("# Total Matched Events: ${logs.size}")
        sb.appendLine("Timestamp,Department,Action,Entity_Type,Entity_ID,Actor_Name,Actor_Role,Actor_UID,Audit_Log_ID,Summary")
        logs.forEach { log ->
            val ts = log.createdAt?.toDate()?.time?.let { FormatUtils.formatDateTime(it) } ?: "Pending"
            val dept = Department.fromWire(log.department).label
            val role = StaffRole.fromWire(log.actorRole).label
            sb.appendLine(
                listOf(
                    csvEsc(ts),
                    csvEsc(dept),
                    csvEsc(log.action),
                    csvEsc(log.entityType),
                    csvEsc(log.entityId),
                    csvEsc(log.actorName),
                    csvEsc(role),
                    csvEsc(log.actorUid),
                    csvEsc(log.id),
                    csvEsc(log.summary)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun writeAuditPdf(
        output: OutputStream,
        farmName: String,
        logs: List<AuditLog>,
        filterDescription: String
    ) {
        val lines = buildAuditReportLines(farmName, logs, filterDescription)
        writeLinesToPdf(output, "MamaFarm — Compliance Activity Log", lines)
    }

    fun buildAuditReportLines(
        farmName: String,
        logs: List<AuditLog>,
        filterDescription: String
    ): List<String> = buildList {
        add("Workspace: $farmName")
        add("Generated: ${FormatUtils.formatDateTime(System.currentTimeMillis())}")
        wrapLine("Filters: $filterDescription", 88).forEach { add(it) }
        add("Total Matched Events: ${logs.size}")
        add("------------------------------------------------------------------------")
        if (logs.isEmpty()) {
            add("No compliance audit events matched the selected filters.")
        } else {
            logs.forEach { log ->
                val ts = log.createdAt?.toDate()?.time?.let { FormatUtils.formatDateTime(it) } ?: "Pending"
                val dept = Department.fromWire(log.department).label
                val role = StaffRole.fromWire(log.actorRole).label
                val entityRef = if (log.entityId.isNotBlank()) "${log.entityType} #${log.entityId}" else log.entityType
                wrapLine("[$ts] $dept | ${log.action} ($entityRef)", 88).forEach { add(it) }
                wrapLine("  Actor: ${log.actorName.ifBlank { "System" }} ($role) [UID: ${log.actorUid.ifBlank { "N/A" }}]", 88).forEach { add(it) }
                wrapLine("  Summary: ${log.summary}", 88).forEach { add(it) }
                add("")
            }
        }
    }

    private fun wrapLine(text: String, maxChars: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val result = mutableListOf<String>()
        var remaining = text
        while (remaining.length > maxChars) {
            val breakIdx = remaining.lastIndexOf(' ', maxChars).takeIf { it > 0 } ?: maxChars
            result.add(remaining.substring(0, breakIdx).trimEnd())
            remaining = "  " + remaining.substring(breakIdx).trimStart()
        }
        if (remaining.isNotBlank()) result.add(remaining)
        return result
    }

    fun buildReceiptLines(
        farmName: String,
        sale: Sale,
        items: List<SaleLineItem>
    ): List<String> {
        val dt = sale.createdAt?.toDate()?.time?.let { FormatUtils.formatDateTime(it) } ?: FormatUtils.formatDateTime(System.currentTimeMillis())
        return buildList {
            add("FARM: $farmName")
            add("RECEIPT: ${sale.receiptNumber}${if (sale.voided) " [VOIDED]" else ""}")
            add("DATE: $dt")
            add("CASHIER: ${sale.cashierName}")
            add("CUSTOMER: ${sale.customerName}")
            add("PAYMENT: ${sale.paymentMethod.uppercase()}${sale.mpesaCode?.let { " ($it)" } ?: ""}")
            add("----------------------------------------")
            if (items.isEmpty()) {
                add(sale.itemsSummary)
            } else {
                items.forEach { line ->
                    add("${line.itemName} (${line.quantity} ${line.unit} x ${FormatUtils.formatKes(line.unitPriceKes)}) = ${FormatUtils.formatKes(line.lineTotalKes)}")
                }
            }
            add("----------------------------------------")
            add("SUBTOTAL: ${FormatUtils.formatKes(sale.subtotalKes)}")
            if (sale.discountKes > 0.0) {
                add("DISCOUNT: -${FormatUtils.formatKes(sale.discountKes)}")
            }
            add("TOTAL PAID: ${FormatUtils.formatKes(sale.totalKes)}")
            add("Thank you for supporting MamaFarm!")
        }
    }

    fun shareCacheFileIntent(
        context: Context,
        fileName: String,
        mimeType: String,
        writer: (OutputStream) -> Unit
    ): Intent {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.outputStream().use { writer(it) }
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun writeLinesToPdf(output: OutputStream, title: String, lines: List<String>) {
        val doc = PdfDocument()
        val titlePaint = Paint().apply {
            color = Color.rgb(15, 23, 42)
            textSize = 15f
            isFakeBoldText = true
        }
        val bodyPaint = Paint().apply {
            color = Color.rgb(30, 41, 59)
            textSize = 10.5f
        }
        val accentPaint = Paint().apply {
            color = Color.rgb(5, 150, 105)
            strokeWidth = 2f
        }

        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val lineHeight = 16f
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas
        var y = 46f

        fun drawHeader() {
            canvas.drawText(title, margin, y, titlePaint)
            y += 10f
            canvas.drawLine(margin, y, pageWidth - margin, y, accentPaint)
            y += 20f
        }

        drawHeader()
        for (line in lines) {
            if (y > pageHeight - 40f) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = 46f
                drawHeader()
            }
            canvas.drawText(line.take(92), margin, y, bodyPaint)
            y += lineHeight
        }
        doc.finishPage(page)
        doc.writeTo(output)
        doc.close()
    }

    private fun buildReportLines(
        kind: ReportKind,
        farmName: String,
        pnl: ConsolidatedPnl,
        wallets: WalletBalances,
        inventory: List<InventoryItem>,
        sales: List<Sale>,
        flocks: List<Flock>,
        crops: List<CropCycle>,
        customers: List<Customer>,
        suppliers: List<Supplier>
    ): List<String> = buildList {
        add("Workspace: $farmName")
        add("Generated: ${FormatUtils.formatDateTime(System.currentTimeMillis())}")
        add("------------------------------------------------------------------------")
        when (kind) {
            ReportKind.FINANCIAL_PNL -> {
                add("DEPARTMENTAL & CONSOLIDATED P&L (KES)")
                pnl.departments.forEach { d ->
                    add("${d.department.label}: Rev ${FormatUtils.formatKes(d.revenueKes)} | COGS ${FormatUtils.formatKes(d.cogsKes)} | Exp ${FormatUtils.formatKes(d.expensesKes)} | Net ${FormatUtils.formatKes(d.netProfitKes)}")
                }
                add("CONSOLIDATED NET PROFIT: ${FormatUtils.formatKes(pnl.netProfitKes)}")
                add("")
                add("WALLETS & BALANCES")
                add("Cash on Hand: ${FormatUtils.formatKes(wallets.cashKes)}")
                add("M-Pesa Balance: ${FormatUtils.formatKes(wallets.mpesaKes)}")
                add("Bank Account: ${FormatUtils.formatKes(wallets.bankKes)}")
                add("Accounts Receivable: ${FormatUtils.formatKes(wallets.receivablesKes)}")
                add("Accounts Payable: ${FormatUtils.formatKes(wallets.payablesKes)}")
                add("Inventory Valuation: ${FormatUtils.formatKes(wallets.inventoryValuationKes)}")
            }
            ReportKind.INVENTORY_VALUATION -> {
                add("INVENTORY VALUATION (Total: ${FormatUtils.formatKes(wallets.inventoryValuationKes)})")
                val byOrigin = BusinessCalculations.calculateInventoryValuationByOrigin(inventory)
                byOrigin.forEach { (dept, valKes) ->
                    if (valKes > 0.0) {
                        add("  Origin ${dept.label}: ${FormatUtils.formatKes(valKes)}")
                    }
                }
                add("")
                inventory.forEach { i ->
                    val valKes = i.totalQty * i.avgUnitCostKes
                    val originTag = i.originLabel?.takeIf { it.isNotBlank() }?.let { "${i.originDepartment().label} - $it" } ?: i.originDepartment().label
                    add("[${i.sku}] ${i.name} ($originTag): Total ${FormatUtils.formatQty(i.totalQty, i.unit)} (Retail ${i.retailQty}, Central ${i.centralStoreQty}) = ${FormatUtils.formatKes(valKes)}")
                }
            }
            ReportKind.SALES_MPESA -> {
                add("RETAIL SALES & M-PESA RECONCILIATION")
                sales.forEach { s ->
                    add("${s.receiptNumber} | ${s.paymentMethod.uppercase()} ${s.mpesaCode ?: ""} | ${s.customerName} | ${FormatUtils.formatKes(s.totalKes)} | COGS ${FormatUtils.formatKes(s.cogsKes)}${if (s.voided) " [VOID]" else ""}")
                }
            }
            ReportKind.PRODUCTION_REPORT -> {
                add("POULTRY FLOCKS")
                flocks.forEach { f ->
                    val mort = FormatUtils.formatPercent(BusinessCalculations.flockMortalityRatePercent(f))
                    val harvestSeg = if (f.totalBirdsHarvested > 0L) " | Harvested ${f.totalBirdsHarvested} (${f.totalMeatYieldKg} kg)" else ""
                    add("${f.name} (${f.houseName}): Live ${f.currentCount}/${f.initialCount} (Mort $mort)$harvestSeg | Usable Eggs ${f.totalEggsUsable} | Feed ${FormatUtils.formatKes(f.totalFeedCostKes)}")
                }
                add("")
                add("CROP CYCLES")
                crops.forEach { c ->
                    add("${c.cropName} on ${c.plotName}: Cost ${FormatUtils.formatKes(c.accumulatedCostKes)} | Usable ${c.usableYieldQty} | Loss ${c.harvestedLossQty} | ${c.status.uppercase()}")
                }
            }
            ReportKind.CONTACTS_AGING -> {
                add("CUSTOMER RECEIVABLES (Total: ${FormatUtils.formatKes(wallets.receivablesKes)})")
                customers.forEach { c ->
                    add("${c.name} (${c.phone}): Due ${FormatUtils.formatKes(c.balanceDueKes)} / Limit ${FormatUtils.formatKes(c.creditLimitKes)}")
                }
                add("")
                add("SUPPLIER PAYABLES (Total: ${FormatUtils.formatKes(wallets.payablesKes)})")
                suppliers.forEach { s ->
                    add("${s.name} (${s.phone}): Payable ${FormatUtils.formatKes(s.balancePayableKes)}")
                }
            }
        }
    }

    private fun csvEsc(raw: String): String {
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
