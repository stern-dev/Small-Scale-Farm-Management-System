package com.example.data.firebase

import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.CartLine
import com.example.domain.logic.RolePolicy
import com.example.domain.model.ApprovalRequest
import com.example.domain.model.ApprovalStatus
import com.example.domain.model.ApprovalType
import com.example.domain.model.Customer
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Purchase
import com.example.domain.model.Sale
import com.example.domain.model.SaleLineItem
import com.example.domain.model.StockLocation
import com.example.domain.model.Supplier
import com.example.domain.model.TaskPriority
import com.example.domain.model.TaskStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CommerceFinanceRepository(private val db: FirebaseFirestore) {

    private val auth = Firebase.auth

    private fun requireActorUid(actor: FarmMember): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google.")
        check(uid == actor.uid && actor.active) { "Active authenticated staff profile required." }
        return uid
    }

    suspend fun completePosSale(
        farm: Farm,
        actor: FarmMember,
        memberUids: List<String>,
        cartLines: List<CartLine>,
        discountKes: Double,
        paymentMethod: PaymentMethod,
        mpesaCode: String?,
        customerId: String?,
        customerName: String
    ): Result<String> {
        val farmId = farm.id
        val farmRef = db.collection("farms").document(farmId)
        val saleRef = farmRef.collection("sales").document()
        return try {
            val uid = requireActorUid(actor)
            val caps = RolePolicy.capabilitiesFor(actor.staffRole(), farm)
            check(caps.canOperatePos) { "Your role cannot process retail POS sales." }
            require(cartLines.isNotEmpty()) { "Cart cannot be empty." }
            val summary = BusinessCalculations.calculateCartSummary(cartLines, discountKes)
            require(summary.discountPercent <= caps.maxPosDiscountPercent + 0.01) {
                "Discount ${String.format("%.1f", summary.discountPercent)}% exceeds your role limit (${caps.maxPosDiscountPercent}%). Submit an Approval Request instead."
            }
            if (paymentMethod == PaymentMethod.MPESA) {
                require(!mpesaCode.isNullOrBlank()) { "Enter the M-Pesa transaction code." }
            }
            if (paymentMethod == PaymentMethod.CREDIT) {
                require(!customerId.isNullOrBlank()) { "Select a registered customer for Credit sales." }
            }

            val receiptNumber = "MF-" + UUID.randomUUID().toString().take(6).uppercase()

            db.runTransaction { tx ->
                // 1. Read all inventory items & optional customer BEFORE any writes
                val itemSnaps = cartLines.map { line ->
                    line to tx.get(farmRef.collection("inventoryItems").document(line.item.id))
                }
                val customerSnap = customerId?.let {
                    tx.get(farmRef.collection("customers").document(it))
                }

                // Validate stock and credit limit
                val resolvedItems = itemSnaps.map { (line, snap) ->
                    val item = snap.toObject(InventoryItem::class.java)
                        ?: throw IllegalStateException("Product ${line.item.name} no longer exists.")
                    require(line.quantity > 0.0) { "Quantity for ${item.name} must be positive." }
                    require(item.retailQty >= line.quantity) {
                        "Insufficient retail stock for ${item.name}: ${item.retailQty} ${item.unit} available."
                    }
                    Triple(line, snap.reference, item)
                }

                val customer = customerSnap?.toObject(Customer::class.java)
                if (paymentMethod == PaymentMethod.CREDIT) {
                    checkNotNull(customer) { "Selected customer not found." }
                    val newBalance = customer.balanceDueKes + summary.netTotalKes
                    require(newBalance <= customer.creditLimitKes) {
                        "Sale exceeds ${customer.name}'s credit limit (Limit: KES ${customer.creditLimitKes}, Current Due: KES ${customer.balanceDueKes})."
                    }
                }

                val itemsSummaryText = resolvedItems
                    .joinToString(", ") { (line, _, item) -> "${item.name} x${line.quantity}" }
                    .take(300)

                val saleMap = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "receiptNumber" to receiptNumber,
                    "customerName" to (customer?.name ?: customerName.trim().ifBlank { "Walk-in Customer" }).take(80),
                    "subtotalKes" to summary.subtotalKes,
                    "discountKes" to summary.discountKes,
                    "totalKes" to summary.netTotalKes,
                    "cogsKes" to summary.totalCogsKes,
                    "paymentMethod" to paymentMethod.wire,
                    "itemCount" to resolvedItems.size.toLong(),
                    "itemsSummary" to itemsSummaryText,
                    "cashierUid" to uid,
                    "cashierName" to actor.displayName.ifBlank { "Cashier" }.take(80),
                    "voided" to false,
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                customerId?.let { saleMap["customerId"] = it }
                mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { saleMap["mpesaCode"] = it.take(40) }
                tx.set(saleRef, saleMap)

                // 2. Write line items, deduct stock, write stock movements
                resolvedItems.forEach { (line, itemRef, item) ->
                    val lineTotal = BusinessCalculations.roundCurrency(line.quantity * item.retailPriceKes)
                    val lineCogs = BusinessCalculations.roundCurrency(line.quantity * item.avgUnitCostKes)
                    tx.set(
                        saleRef.collection("items").document(),
                        mapOf(
                            "farmId" to farmId,
                            "saleId" to saleRef.id,
                            "itemId" to item.id,
                            "itemName" to item.name,
                            "unit" to item.unit,
                            "sourceDepartment" to item.sourceDepartment,
                            "itemCategory" to item.category,
                            "quantity" to line.quantity,
                            "unitPriceKes" to item.retailPriceKes,
                            "unitCostKes" to item.avgUnitCostKes,
                            "lineTotalKes" to lineTotal,
                            "lineCogsKes" to lineCogs,
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.update(
                        itemRef,
                        mapOf(
                            "retailQty" to (item.retailQty - line.quantity),
                            "totalQty" to (item.totalQty - line.quantity).coerceAtLeast(0.0),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(
                        farmRef.collection("stockMovements").document(),
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to item.id,
                            "itemName" to item.name,
                            "movementType" to "retail_sale",
                            "department" to StockLocation.RETAIL_SHOP.wire,
                            "quantityDelta" to -line.quantity,
                            "unitCostKes" to item.avgUnitCostKes,
                            "referenceId" to saleRef.id,
                            "notes" to "POS Sale $receiptNumber",
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                // 3. Accounting entries (Revenue + COGS)
                val revEntry = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "entryType" to "income",
                    "department" to Department.RETAIL_SHOP.wire,
                    "category" to "Retail Sales",
                    "amountKes" to summary.netTotalKes,
                    "channel" to paymentMethod.wire,
                    "description" to "Receipt $receiptNumber: $itemsSummaryText".take(240),
                    "referenceId" to saleRef.id,
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { revEntry["mpesaCode"] = it.take(40) }
                tx.set(farmRef.collection("ledgerEntries").document(), revEntry)

                if (summary.totalCogsKes > 0.0) {
                    tx.set(
                        farmRef.collection("ledgerEntries").document(),
                        mapOf(
                            "farmId" to farmId,
                            "entryType" to "cogs",
                            "department" to Department.RETAIL_SHOP.wire,
                            "category" to "Cost of Goods Sold",
                            "amountKes" to summary.totalCogsKes,
                            "channel" to "inventory_cost",
                            "description" to "COGS for $receiptNumber",
                            "referenceId" to saleRef.id,
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                // 4. Customer Receivable if Credit
                if (paymentMethod == PaymentMethod.CREDIT && customer != null && customerSnap != null) {
                    tx.update(
                        customerSnap.reference,
                        mapOf(
                            "balanceDueKes" to BusinessCalculations.roundCurrency(customer.balanceDueKes + summary.netTotalKes),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                // 5. Audit Trail
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.RETAIL_SHOP.wire,
                        action = "SALE_COMPLETED",
                        entityType = "Sale",
                        entityId = saleRef.id,
                        summary = "POS Sale $receiptNumber (${paymentMethod.label}) for KES ${summary.netTotalKes}",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(saleRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, saleRef.path)
            Result.failure(e)
        }
    }

    suspend fun voidSale(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        sale: Sale,
        lineItems: List<SaleLineItem>
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val saleRef = farmRef.collection("sales").document(sale.id)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canVoidSale) {
                "Only Owner or Farm Manager can void sales."
            }
            require(!sale.voided) { "Sale is already voided." }

            db.runTransaction { tx ->
                val freshSale = tx.get(saleRef).toObject(Sale::class.java)
                    ?: throw IllegalStateException("Sale not found.")
                require(!freshSale.voided) { "Sale is already voided." }

                val itemSnaps = lineItems.map { line ->
                    line to tx.get(farmRef.collection("inventoryItems").document(line.itemId))
                }
                val customerSnap = freshSale.customerId?.let {
                    tx.get(farmRef.collection("customers").document(it))
                }

                tx.update(
                    saleRef,
                    mapOf(
                        "voided" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                itemSnaps.forEach { (line, snap) ->
                    val item = snap.toObject(InventoryItem::class.java)
                    if (item != null) {
                        tx.update(
                            snap.reference,
                            mapOf(
                                "retailQty" to (item.retailQty + line.quantity),
                                "totalQty" to (item.totalQty + line.quantity),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            farmRef.collection("stockMovements").document(),
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to item.id,
                                "itemName" to item.name,
                                "movementType" to "adjustment",
                                "department" to StockLocation.RETAIL_SHOP.wire,
                                "quantityDelta" to line.quantity,
                                "unitCostKes" to item.avgUnitCostKes,
                                "referenceId" to sale.id,
                                "notes" to "Voided sale ${sale.receiptNumber}",
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                if (freshSale.paymentMethod == PaymentMethod.CREDIT.wire) {
                    val cust = customerSnap?.toObject(Customer::class.java)
                    if (cust != null) {
                        tx.update(
                            customerSnap.reference,
                            mapOf(
                                "balanceDueKes" to (cust.balanceDueKes - freshSale.totalKes).coerceAtLeast(0.0),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                } else {
                    tx.set(
                        farmRef.collection("ledgerEntries").document(),
                        mapOf(
                            "farmId" to farmId,
                            "entryType" to "expense",
                            "department" to Department.RETAIL_SHOP.wire,
                            "category" to "Sales Void / Refund",
                            "amountKes" to freshSale.totalKes,
                            "channel" to freshSale.paymentMethod,
                            "description" to "Voided receipt ${freshSale.receiptNumber}",
                            "referenceId" to freshSale.id,
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.RETAIL_SHOP.wire,
                        action = "SALE_VOIDED",
                        entityType = "Sale",
                        entityId = freshSale.id,
                        summary = "Voided receipt ${freshSale.receiptNumber} (KES ${freshSale.totalKes})",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, saleRef.path)
            Result.failure(e)
        }
    }

    suspend fun createCustomer(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        name: String,
        phone: String,
        customerType: String,
        creditLimitKes: Double
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val custRef = farmRef.collection("customers").document()
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageCustomers) {
                "Your role cannot create customers."
            }
            val cleanName = name.trim()
            require(cleanName.length in 1..80) { "Customer name is required." }
            require(creditLimitKes >= 0.0) { "Credit limit cannot be negative." }

            val batch = db.batch()
            batch.set(
                custRef,
                mapOf(
                    "farmId" to farmId,
                    "name" to cleanName,
                    "phone" to phone.trim().take(30),
                    "customerType" to if (customerType == "wholesale") "wholesale" else "retail",
                    "creditLimitKes" to BusinessCalculations.roundCurrency(creditLimitKes),
                    "balanceDueKes" to 0.0,
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                farmRef.collection("auditLogs").document(),
                buildAuditLogMap(
                    farmId = farmId,
                    actor = actor,
                    department = Department.RETAIL_SHOP.wire,
                    action = "CUSTOMER_CREATED",
                    entityType = "Customer",
                    entityId = custRef.id,
                    summary = "Added customer '$cleanName'",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(custRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, custRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordCustomerPayment(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        customerId: String,
        amountKes: Double,
        paymentMethod: PaymentMethod,
        mpesaCode: String?
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val custRef = farmRef.collection("customers").document(customerId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageCustomers) {
                "Your role cannot record customer payments."
            }
            require(amountKes > 0.0) { "Payment amount must be greater than zero." }
            require(paymentMethod != PaymentMethod.CREDIT) { "Choose Cash, M-Pesa, or Bank to settle balance." }

            db.runTransaction { tx ->
                val cust = tx.get(custRef).toObject(Customer::class.java)
                    ?: throw IllegalStateException("Customer not found.")
                require(amountKes <= cust.balanceDueKes + 0.01) {
                    "Payment exceeds customer balance due (KES ${cust.balanceDueKes})."
                }
                val newBalance = (cust.balanceDueKes - amountKes).coerceAtLeast(0.0)
                tx.update(
                    custRef,
                    mapOf(
                        "balanceDueKes" to BusinessCalculations.roundCurrency(newBalance),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                val ledgerRef = farmRef.collection("ledgerEntries").document()
                val ledgerMap = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "entryType" to "receivable_payment",
                    "department" to Department.RETAIL_SHOP.wire,
                    "category" to "Customer Credit Settlement",
                    "amountKes" to BusinessCalculations.roundCurrency(amountKes),
                    "channel" to paymentMethod.wire,
                    "description" to "Payment from ${cust.name}",
                    "referenceId" to custRef.id,
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { ledgerMap["mpesaCode"] = it.take(40) }
                tx.set(ledgerRef, ledgerMap)
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.RETAIL_SHOP.wire,
                        action = "RECEIVABLE_COLLECTED",
                        entityType = "Customer",
                        entityId = customerId,
                        summary = "Collected KES $amountKes from ${cust.name} via ${paymentMethod.label}",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, custRef.path)
            Result.failure(e)
        }
    }

    suspend fun createSupplier(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        name: String,
        phone: String,
        category: String
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val supRef = farmRef.collection("suppliers").document()
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageSuppliers) {
                "Your role cannot create suppliers."
            }
            val cleanName = name.trim()
            require(cleanName.length in 1..80) { "Supplier name is required." }

            val batch = db.batch()
            batch.set(
                supRef,
                mapOf(
                    "farmId" to farmId,
                    "name" to cleanName,
                    "phone" to phone.trim().take(30),
                    "category" to category.trim().take(60),
                    "balancePayableKes" to 0.0,
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                farmRef.collection("auditLogs").document(),
                buildAuditLogMap(
                    farmId = farmId,
                    actor = actor,
                    department = Department.GENERAL_FARM.wire,
                    action = "SUPPLIER_CREATED",
                    entityType = "Supplier",
                    entityId = supRef.id,
                    summary = "Added supplier '$cleanName'",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(supRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, supRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordSupplyPurchase(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        supplierId: String,
        itemId: String,
        quantity: Double,
        unitCostKes: Double,
        paymentMethod: PaymentMethod,
        mpesaCode: String?
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val supRef = farmRef.collection("suppliers").document(supplierId)
        val itemRef = farmRef.collection("inventoryItems").document(itemId)
        val purchaseRef = farmRef.collection("purchases").document()
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManagePurchases) {
                "Your role cannot record supply purchases."
            }
            require(quantity > 0.0 && unitCostKes >= 0.0) { "Quantity must be positive and unit cost non-negative." }
            if (paymentMethod == PaymentMethod.MPESA) {
                require(!mpesaCode.isNullOrBlank()) { "Enter M-Pesa transaction code." }
            }

            db.runTransaction { tx ->
                val supplier = tx.get(supRef).toObject(Supplier::class.java)
                    ?: throw IllegalStateException("Supplier not found.")
                val item = tx.get(itemRef).toObject(InventoryItem::class.java)
                    ?: throw IllegalStateException("Inventory item not found.")

                val totalCost = BusinessCalculations.roundCurrency(quantity * unitCostKes)
                val newAvgCost = BusinessCalculations.calculateWeightedAverageUnitCost(
                    existingQty = item.totalQty,
                    existingAvgCostKes = item.avgUnitCostKes,
                    addedQty = quantity,
                    addedUnitCostKes = unitCostKes
                )
                val isPaid = paymentMethod != PaymentMethod.CREDIT

                val purchaseMap = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "supplierId" to supplierId,
                    "supplierName" to supplier.name,
                    "itemId" to itemId,
                    "itemName" to item.name,
                    "quantity" to quantity,
                    "unitCostKes" to BusinessCalculations.roundCurrency(unitCostKes),
                    "totalCostKes" to totalCost,
                    "paymentMethod" to paymentMethod.wire,
                    "paymentStatus" to if (isPaid) "paid" else "unpaid",
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { purchaseMap["mpesaCode"] = it.take(40) }
                tx.set(purchaseRef, purchaseMap)

                tx.update(
                    itemRef,
                    mapOf(
                        "centralStoreQty" to (item.centralStoreQty + quantity),
                        "totalQty" to (item.totalQty + quantity),
                        "avgUnitCostKes" to newAvgCost,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    farmRef.collection("stockMovements").document(),
                    mapOf(
                        "farmId" to farmId,
                        "itemId" to itemId,
                        "itemName" to item.name,
                        "movementType" to "purchase",
                        "department" to StockLocation.CENTRAL_STORE.wire,
                        "quantityDelta" to quantity,
                        "unitCostKes" to BusinessCalculations.roundCurrency(unitCostKes),
                        "referenceId" to purchaseRef.id,
                        "notes" to "Purchased from ${supplier.name}",
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (isPaid) {
                    val ledgerMap = mutableMapOf<String, Any>(
                        "farmId" to farmId,
                        "entryType" to "expense",
                        "department" to Department.GENERAL_FARM.wire,
                        "category" to "Supply Purchase",
                        "amountKes" to totalCost,
                        "channel" to paymentMethod.wire,
                        "description" to "Purchased $quantity ${item.unit} ${item.name} from ${supplier.name}",
                        "referenceId" to purchaseRef.id,
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { ledgerMap["mpesaCode"] = it.take(40) }
                    tx.set(farmRef.collection("ledgerEntries").document(), ledgerMap)
                } else {
                    tx.update(
                        supRef,
                        mapOf(
                            "balancePayableKes" to BusinessCalculations.roundCurrency(supplier.balancePayableKes + totalCost),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.GENERAL_FARM.wire,
                        action = "PURCHASE_RECORDED",
                        entityType = "Purchase",
                        entityId = purchaseRef.id,
                        summary = "Purchased $quantity ${item.unit} ${item.name} from ${supplier.name} (KES $totalCost, ${if (isPaid) paymentMethod.label else "On Credit"})",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(purchaseRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, purchaseRef.path)
            Result.failure(e)
        }
    }

    suspend fun settleSupplierPayable(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        supplierId: String,
        purchaseToMarkPaid: Purchase?,
        amountKes: Double,
        paymentMethod: PaymentMethod,
        mpesaCode: String?
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val supRef = farmRef.collection("suppliers").document(supplierId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManagePurchases) {
                "Your role cannot settle supplier payables."
            }
            require(amountKes > 0.0) { "Amount must be greater than zero." }
            require(paymentMethod != PaymentMethod.CREDIT) { "Choose Cash, M-Pesa, or Bank." }

            db.runTransaction { tx ->
                val supplier = tx.get(supRef).toObject(Supplier::class.java)
                    ?: throw IllegalStateException("Supplier not found.")
                require(amountKes <= supplier.balancePayableKes + 0.01) {
                    "Payment exceeds supplier payable (KES ${supplier.balancePayableKes})."
                }
                val newBal = (supplier.balancePayableKes - amountKes).coerceAtLeast(0.0)
                tx.update(
                    supRef,
                    mapOf(
                        "balancePayableKes" to BusinessCalculations.roundCurrency(newBal),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (purchaseToMarkPaid != null && purchaseToMarkPaid.paymentStatus == "unpaid" && amountKes >= purchaseToMarkPaid.totalCostKes - 0.01) {
                    val purchaseUpdate = mutableMapOf<String, Any>(
                        "paymentStatus" to "paid",
                        "paymentMethod" to paymentMethod.wire,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { purchaseUpdate["mpesaCode"] = it.take(40) }
                    tx.update(farmRef.collection("purchases").document(purchaseToMarkPaid.id), purchaseUpdate)
                }
                val ledgerMap = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "entryType" to "payable_payment",
                    "department" to Department.GENERAL_FARM.wire,
                    "category" to "Supplier Payable Settlement",
                    "amountKes" to BusinessCalculations.roundCurrency(amountKes),
                    "channel" to paymentMethod.wire,
                    "description" to "Paid supplier ${supplier.name}",
                    "referenceId" to (purchaseToMarkPaid?.id ?: supplierId),
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { ledgerMap["mpesaCode"] = it.take(40) }
                tx.set(farmRef.collection("ledgerEntries").document(), ledgerMap)
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.GENERAL_FARM.wire,
                        action = "PAYABLE_SETTLED",
                        entityType = "Supplier",
                        entityId = supplierId,
                        summary = "Settled KES $amountKes to ${supplier.name} via ${paymentMethod.label}",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, supRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordDirectExpense(
        farm: Farm,
        actor: FarmMember,
        memberUids: List<String>,
        department: Department,
        category: String,
        amountKes: Double,
        channel: PaymentMethod,
        mpesaCode: String?,
        description: String
    ): Result<Unit> {
        val farmId = farm.id
        val farmRef = db.collection("farms").document(farmId)
        val ledgerRef = farmRef.collection("ledgerEntries").document()
        return try {
            val uid = requireActorUid(actor)
            val caps = RolePolicy.capabilitiesFor(actor.staffRole(), farm)
            check(caps.canRecordDirectExpense) { "Your role must submit expenses for approval." }
            require(amountKes > 0.0) { "Amount must be positive." }
            require(amountKes <= caps.directExpenseLimitKes) {
                "Amount exceeds your direct limit (KES ${caps.directExpenseLimitKes}). Submit an Approval Request."
            }
            require(channel != PaymentMethod.CREDIT) { "Choose Cash, M-Pesa, or Bank." }

            val batch = db.batch()
            val ledgerMap = mutableMapOf<String, Any>(
                "farmId" to farmId,
                "entryType" to "expense",
                "department" to department.wire,
                "category" to category.trim().ifBlank { "Operating Expense" }.take(60),
                "amountKes" to BusinessCalculations.roundCurrency(amountKes),
                "channel" to channel.wire,
                "description" to description.trim().ifBlank { category }.take(240),
                "referenceId" to ledgerRef.id,
                "memberUids" to memberUids,
                "createdByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { ledgerMap["mpesaCode"] = it.take(40) }
            batch.set(ledgerRef, ledgerMap)
            batch.set(
                farmRef.collection("auditLogs").document(),
                buildAuditLogMap(
                    farmId = farmId,
                    actor = actor,
                    department = department.wire,
                    action = "EXPENSE_RECORDED",
                    entityType = "LedgerEntry",
                    entityId = ledgerRef.id,
                    summary = "Recorded ${department.label} expense '${category.trim()}' for KES $amountKes",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ledgerRef.path)
            Result.failure(e)
        }
    }

    suspend fun submitApprovalRequest(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        requestType: ApprovalType,
        department: Department,
        title: String,
        details: String,
        amountKes: Double,
        targetItemId: String? = null,
        targetDepartment: StockLocation? = null,
        quantityDelta: Double? = null,
        paymentChannel: PaymentMethod? = null,
        mpesaCode: String? = null
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val reqRef = farmRef.collection("approvals").document()
        return try {
            val uid = requireActorUid(actor)
            require(title.trim().length in 1..100) { "Request title is required." }
            require(amountKes >= 0.0) { "Amount cannot be negative." }

            val reqMap = mutableMapOf<String, Any>(
                "farmId" to farmId,
                "requestType" to requestType.wire,
                "department" to department.wire,
                "title" to title.trim().take(100),
                "details" to details.trim().take(400),
                "amountKes" to BusinessCalculations.roundCurrency(amountKes),
                "status" to ApprovalStatus.PENDING.wire,
                "requestedByUid" to uid,
                "requestedByName" to actor.displayName.ifBlank { "Staff" }.take(80),
                "memberUids" to memberUids,
                "createdByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            targetItemId?.let { reqMap["targetItemId"] = it }
            targetDepartment?.let { reqMap["targetDepartment"] = it.wire }
            quantityDelta?.let { reqMap["quantityDelta"] = it }
            paymentChannel?.takeIf { it != PaymentMethod.CREDIT }?.let { reqMap["paymentChannel"] = it.wire }
            mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { reqMap["mpesaCode"] = it.take(40) }

            val batch = db.batch()
            batch.set(reqRef, reqMap)
            batch.set(
                farmRef.collection("auditLogs").document(),
                buildAuditLogMap(
                    farmId = farmId,
                    actor = actor,
                    department = department.wire,
                    action = "APPROVAL_REQUESTED",
                    entityType = "ApprovalRequest",
                    entityId = reqRef.id,
                    summary = "Requested ${requestType.label}: ${title.trim()} (KES $amountKes)",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(reqRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, reqRef.path)
            Result.failure(e)
        }
    }

    suspend fun reviewApprovalRequest(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        request: ApprovalRequest,
        approve: Boolean,
        reviewNote: String
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val reqRef = farmRef.collection("approvals").document(request.id)
        return try {
            val uid = requireActorUid(actor)
            val caps = RolePolicy.capabilitiesFor(actor.staffRole())
            check(caps.canApproveRequests) { "Your role cannot approve or reject requests." }
            if (request.requestedByUid == uid) {
                check(caps.canSelfApprove) { "Managers cannot approve their own requests." }
            }

            db.runTransaction { tx ->
                val freshReq = tx.get(reqRef).toObject(ApprovalRequest::class.java)
                    ?: throw IllegalStateException("Approval request not found.")
                require(freshReq.status == ApprovalStatus.PENDING.wire) {
                    "This request has already been ${freshReq.status}."
                }
                val itemSnap = if (approve && freshReq.requestType == ApprovalType.STOCK_ADJUSTMENT.wire && !freshReq.targetItemId.isNullOrBlank()) {
                    tx.get(farmRef.collection("inventoryItems").document(freshReq.targetItemId))
                } else null

                val newStatus = if (approve) ApprovalStatus.APPROVED.wire else ApprovalStatus.REJECTED.wire
                tx.update(
                    reqRef,
                    mapOf(
                        "status" to newStatus,
                        "reviewedByUid" to uid,
                        "reviewedByName" to actor.displayName.ifBlank { "Reviewer" }.take(80),
                        "reviewNote" to reviewNote.trim().take(300),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (approve) {
                    when (ApprovalType.fromWire(freshReq.requestType)) {
                        ApprovalType.EXPENSE -> if (freshReq.amountKes > 0.0) {
                            val ledgerMap = mutableMapOf<String, Any>(
                                "farmId" to farmId,
                                "entryType" to "expense",
                                "department" to freshReq.department,
                                "category" to "Approved Expense",
                                "amountKes" to freshReq.amountKes,
                                "channel" to (freshReq.paymentChannel ?: PaymentMethod.CASH.wire),
                                "description" to "${freshReq.title}: ${freshReq.details}".take(240),
                                "referenceId" to freshReq.id,
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            freshReq.mpesaCode?.takeIf { it.isNotBlank() }?.let { ledgerMap["mpesaCode"] = it }
                            tx.set(farmRef.collection("ledgerEntries").document(), ledgerMap)
                        }
                        ApprovalType.STOCK_ADJUSTMENT -> {
                            val item = itemSnap?.toObject(InventoryItem::class.java)
                            val delta = freshReq.quantityDelta ?: 0.0
                            val loc = StockLocation.fromWire(freshReq.targetDepartment)
                            if (item != null && delta != 0.0) {
                                var c = item.centralStoreQty
                                var p = item.poultryQty
                                var cr = item.cropQty
                                var r = item.retailQty
                                when (loc) {
                                    StockLocation.CENTRAL_STORE -> c = (c + delta).coerceAtLeast(0.0)
                                    StockLocation.POULTRY -> p = (p + delta).coerceAtLeast(0.0)
                                    StockLocation.CROPS -> cr = (cr + delta).coerceAtLeast(0.0)
                                    StockLocation.RETAIL_SHOP -> r = (r + delta).coerceAtLeast(0.0)
                                }
                                tx.update(
                                    itemSnap.reference,
                                    mapOf(
                                        "centralStoreQty" to c,
                                        "poultryQty" to p,
                                        "cropQty" to cr,
                                        "retailQty" to r,
                                        "totalQty" to (c + p + cr + r),
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                )
                                tx.set(
                                    farmRef.collection("stockMovements").document(),
                                    mapOf(
                                        "farmId" to farmId,
                                        "itemId" to item.id,
                                        "itemName" to item.name,
                                        "movementType" to "adjustment",
                                        "department" to loc.wire,
                                        "quantityDelta" to delta,
                                        "unitCostKes" to item.avgUnitCostKes,
                                        "referenceId" to freshReq.id,
                                        "notes" to "Approved adjustment: ${freshReq.title}",
                                        "memberUids" to memberUids,
                                        "createdByUid" to uid,
                                        "createdAt" to FieldValue.serverTimestamp(),
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                )
                            }
                        }
                        ApprovalType.RETAIL_DISCOUNT -> Unit
                    }
                }

                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = freshReq.department,
                        action = if (approve) "APPROVAL_APPROVED" else "APPROVAL_REJECTED",
                        entityType = "ApprovalRequest",
                        entityId = freshReq.id,
                        summary = "${if (approve) "Approved" else "Rejected"} '${freshReq.title}'",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, reqRef.path)
            Result.failure(e)
        }
    }

    suspend fun createTask(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        title: String,
        notes: String,
        department: Department,
        assignedToUid: String,
        assignedToName: String,
        dueDateMillis: Long,
        priority: TaskPriority,
        reminderEnabled: Boolean
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val taskRef = farmRef.collection("tasks").document()
        return try {
            val uid = requireActorUid(actor)
            val cleanTitle = title.trim()
            require(cleanTitle.length in 1..120) { "Task title is required." }
            require(dueDateMillis > 0L) { "Due date is required." }

            val batch = db.batch()
            batch.set(
                taskRef,
                mapOf(
                    "farmId" to farmId,
                    "title" to cleanTitle,
                    "notes" to notes.trim().take(400),
                    "department" to department.wire,
                    "assignedToUid" to assignedToUid,
                    "assignedToName" to assignedToName.trim().ifBlank { "Staff" }.take(80),
                    "dueDateMillis" to dueDateMillis,
                    "priority" to priority.wire,
                    "status" to TaskStatus.PENDING.wire,
                    "reminderEnabled" to reminderEnabled,
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                farmRef.collection("auditLogs").document(),
                buildAuditLogMap(
                    farmId = farmId,
                    actor = actor,
                    department = department.wire,
                    action = "TASK_CREATED",
                    entityType = "FarmTask",
                    entityId = taskRef.id,
                    summary = "Created task '$cleanTitle' assigned to $assignedToName",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(taskRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, taskRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateTaskStatus(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        taskId: String,
        taskTitle: String,
        department: String,
        newStatus: TaskStatus
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val taskRef = farmRef.collection("tasks").document(taskId)
        return try {
            requireActorUid(actor)
            val batch = db.batch()
            batch.update(
                taskRef,
                mapOf(
                    "status" to newStatus.wire,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                farmRef.collection("auditLogs").document(),
                buildAuditLogMap(
                    farmId = farmId,
                    actor = actor,
                    department = department,
                    action = "TASK_STATUS_UPDATED",
                    entityType = "FarmTask",
                    entityId = taskId,
                    summary = "Marked task '$taskTitle' as ${newStatus.label}",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, taskRef.path)
            Result.failure(e)
        }
    }
}
