package com.example.data.firebase

import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.RolePolicy
import com.example.domain.model.BirdType
import com.example.domain.model.CropCycle
import com.example.domain.model.Department
import com.example.domain.model.FarmMember
import com.example.domain.model.Flock
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Plot
import com.example.domain.model.StockLocation
import com.example.domain.model.TransferReason
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class ProductionRepository(private val db: FirebaseFirestore) {

    private val auth = Firebase.auth

    private fun requireActorUid(actor: FarmMember): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google.")
        check(uid == actor.uid && actor.active) { "Active authenticated staff profile required." }
        return uid
    }

    suspend fun createFlock(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        name: String,
        birdType: BirdType,
        houseName: String,
        initialCount: Long,
        acquisitionCostKes: Double,
        recordAcquisitionExpense: Boolean,
        paymentMethod: PaymentMethod,
        mpesaCode: String?,
        defaultProduceItemId: String? = null
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val flockRef = farmRef.collection("flocks").document()
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManagePoultry) {
                "Your role cannot create poultry flocks."
            }
            val cleanName = name.trim()
            val cleanHouse = houseName.trim()
            require(cleanName.length in 1..80) { "Flock name must be 1 to 80 characters." }
            require(cleanHouse.length in 1..60) { "House/Pen name must be 1 to 60 characters." }
            require(initialCount in 1L..1_000_000L) { "Initial bird count must be at least 1." }
            require(acquisitionCostKes >= 0.0) { "Acquisition cost cannot be negative." }

            val flockMap = mutableMapOf<String, Any>(
                "farmId" to farmId,
                "name" to cleanName,
                "birdType" to birdType.wire,
                "houseName" to cleanHouse,
                "initialCount" to initialCount,
                "currentCount" to initialCount,
                "totalMortality" to 0L,
                "totalBirdsHarvested" to 0L,
                "totalMeatYieldKg" to 0.0,
                "totalEggsUsable" to 0L,
                "totalEggsRejected" to 0L,
                "totalFeedCostKes" to 0.0,
                "acquisitionCostKes" to BusinessCalculations.roundCurrency(acquisitionCostKes),
                "status" to "active",
                "memberUids" to memberUids,
                "createdByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            defaultProduceItemId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                flockMap["defaultProduceItemId"] = it
            }

            val batch = db.batch()
            batch.set(flockRef, flockMap)
            if (recordAcquisitionExpense && acquisitionCostKes > 0.0) {
                val ledgerRef = farmRef.collection("ledgerEntries").document()
                val ledgerMap = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "entryType" to "expense",
                    "department" to Department.POULTRY.wire,
                    "category" to "Flock Acquisition",
                    "amountKes" to BusinessCalculations.roundCurrency(acquisitionCostKes),
                    "channel" to paymentMethod.wire,
                    "description" to "Acquired flock $cleanName ($initialCount birds)",
                    "referenceId" to flockRef.id,
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { ledgerMap["mpesaCode"] = it.take(40) }
                batch.set(ledgerRef, ledgerMap)
            }
            batch.set(
                farmRef.collection("auditLogs").document(),
                buildAuditLogMap(
                    farmId = farmId,
                    actor = actor,
                    department = Department.POULTRY.wire,
                    action = "FLOCK_CREATED",
                    entityType = "Flock",
                    entityId = flockRef.id,
                    summary = "Created ${birdType.label} flock '$cleanName' ($initialCount birds) in $cleanHouse",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(flockRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, flockRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordEggProduction(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        flockId: String,
        eggsCollected: Long,
        eggsRejected: Long,
        targetEggItemId: String?,
        inventoryCreditQty: Double,
        autoTransferToRetail: Boolean = false,
        notes: String
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val flockRef = farmRef.collection("flocks").document(flockId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManagePoultry) {
                "Your role cannot record egg production."
            }
            require(eggsCollected > 0L) { "Collected eggs must be greater than zero." }
            require(eggsRejected in 0L..eggsCollected) { "Rejected eggs cannot exceed collected eggs." }
            val usableEggs = eggsCollected - eggsRejected
            if (targetEggItemId != null && usableEggs > 0L) {
                require(inventoryCreditQty > 0.0) { "Inventory credit quantity must be positive." }
            }

            db.runTransaction { tx ->
                val flockSnap = tx.get(flockRef)
                val flock = flockSnap.toObject(Flock::class.java)
                    ?: throw IllegalStateException("Flock not found.")
                val itemSnap = if (targetEggItemId != null && usableEggs > 0L) {
                    tx.get(farmRef.collection("inventoryItems").document(targetEggItemId))
                } else null
                val didAutoTransfer = autoTransferToRetail && itemSnap != null && targetEggItemId != null && usableEggs > 0L

                val logRef = farmRef.collection("poultryLogs").document()
                val logMap = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "flockId" to flockId,
                    "flockName" to flock.name,
                    "logType" to "egg_collection",
                    "eggsCollected" to eggsCollected,
                    "eggsRejected" to eggsRejected,
                    "usableEggs" to usableEggs,
                    "autoTransferredToRetail" to didAutoTransfer,
                    "feedQty" to 0.0,
                    "mortalityCount" to 0L,
                    "costKes" to 0.0,
                    "notes" to notes.trim().take(300),
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (targetEggItemId != null && usableEggs > 0L) {
                    logMap["produceInventoryItemId"] = targetEggItemId
                    logMap["inventoryCreditQty"] = inventoryCreditQty
                }

                val flockUpdates = mutableMapOf<String, Any>(
                    "totalEggsUsable" to (flock.totalEggsUsable + usableEggs),
                    "totalEggsRejected" to (flock.totalEggsRejected + eggsRejected),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (flock.defaultProduceItemId.isNullOrBlank() && !targetEggItemId.isNullOrBlank()) {
                    flockUpdates["defaultProduceItemId"] = targetEggItemId
                }
                tx.update(flockRef, flockUpdates)
                tx.set(logRef, logMap)

                if (itemSnap != null && targetEggItemId != null && usableEggs > 0L) {
                    val item = itemSnap.toObject(InventoryItem::class.java)
                        ?: throw IllegalStateException("Target egg inventory item not found.")
                    val newTotalQty = item.totalQty + inventoryCreditQty
                    val itemUpdates = mutableMapOf<String, Any>(
                        "totalQty" to newTotalQty,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (didAutoTransfer) {
                        itemUpdates["retailQty"] = item.retailQty + inventoryCreditQty
                    } else {
                        itemUpdates["poultryQty"] = item.poultryQty + inventoryCreditQty
                    }
                    if (item.sourceDepartment == Department.GENERAL_FARM.wire || item.sourceDepartment == Department.RETAIL_SHOP.wire) {
                        itemUpdates["sourceDepartment"] = Department.POULTRY.wire
                    }
                    if (item.originBatchId.isNullOrBlank()) {
                        itemUpdates["originBatchId"] = flock.id
                        itemUpdates["originLabel"] = flock.name.take(80)
                    }
                    tx.update(itemSnap.reference, itemUpdates)

                    tx.set(
                        farmRef.collection("stockMovements").document(),
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to targetEggItemId,
                            "itemName" to item.name,
                            "movementType" to "egg_production",
                            "department" to StockLocation.POULTRY.wire,
                            "quantityDelta" to inventoryCreditQty,
                            "unitCostKes" to item.avgUnitCostKes,
                            "referenceId" to logRef.id,
                            "notes" to "Usable eggs from ${flock.name}: $usableEggs pcs ($eggsRejected rejected)",
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (didAutoTransfer) {
                        val transferRef = farmRef.collection("stockTransfers").document()
                        tx.set(
                            transferRef,
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to targetEggItemId,
                                "itemName" to item.name,
                                "sourceDepartment" to StockLocation.POULTRY.wire,
                                "destinationDepartment" to StockLocation.RETAIL_SHOP.wire,
                                "transferReason" to TransferReason.AUTO_HARVEST_TO_RETAIL.wire,
                                "referenceId" to logRef.id,
                                "quantity" to inventoryCreditQty,
                                "unitCostKes" to item.avgUnitCostKes,
                                "notes" to "Auto-transfer usable eggs from ${flock.name}".take(300),
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            farmRef.collection("stockMovements").document(),
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to targetEggItemId,
                                "itemName" to item.name,
                                "movementType" to "transfer",
                                "department" to StockLocation.POULTRY.wire,
                                "quantityDelta" to -inventoryCreditQty,
                                "unitCostKes" to item.avgUnitCostKes,
                                "referenceId" to transferRef.id,
                                "notes" to "Auto-transfer out to ${StockLocation.RETAIL_SHOP.label}",
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            farmRef.collection("stockMovements").document(),
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to targetEggItemId,
                                "itemName" to item.name,
                                "movementType" to "transfer",
                                "department" to StockLocation.RETAIL_SHOP.wire,
                                "quantityDelta" to inventoryCreditQty,
                                "unitCostKes" to item.avgUnitCostKes,
                                "referenceId" to transferRef.id,
                                "notes" to "Auto-transfer in from ${StockLocation.POULTRY.label}",
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.POULTRY.wire,
                        action = "EGG_PRODUCTION_LOGGED",
                        entityType = "Flock",
                        entityId = flockId,
                        summary = "Logged $usableEggs usable / $eggsRejected rejected eggs for ${flock.name}" +
                            if (didAutoTransfer) " (auto-transferred to Retail Shop)" else "",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, flockRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordBirdHarvest(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        flockId: String,
        birdsHarvested: Long,
        dressedWeightKg: Double,
        targetMeatItemId: String?,
        inventoryCreditQty: Double,
        autoTransferToRetail: Boolean = false,
        notes: String
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val flockRef = farmRef.collection("flocks").document(flockId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManagePoultry) {
                "Your role cannot record poultry bird harvests."
            }
            require(birdsHarvested > 0L) { "Harvested birds must be at least 1." }
            require(dressedWeightKg >= 0.0) { "Dressed weight cannot be negative." }
            if (targetMeatItemId != null) {
                require(inventoryCreditQty > 0.0) { "Inventory credit quantity must be positive." }
            }

            db.runTransaction { tx ->
                val flock = tx.get(flockRef).toObject(Flock::class.java)
                    ?: throw IllegalStateException("Flock not found.")
                require(flock.status == "active") { "Flock is already depleted." }
                require(birdsHarvested <= flock.currentCount) {
                    "Harvested birds ($birdsHarvested) exceed live flock count (${flock.currentCount})."
                }
                require(flock.totalBirdsHarvested + birdsHarvested + flock.totalMortality <= flock.initialCount) {
                    "Harvest plus mortality exceeds initial flock count."
                }
                val itemSnap = targetMeatItemId?.let {
                    tx.get(farmRef.collection("inventoryItems").document(it))
                }
                val didAutoTransfer = autoTransferToRetail && itemSnap != null && targetMeatItemId != null

                val allocatedCostKes = BusinessCalculations.allocatedFlockHarvestCostKes(flock, birdsHarvested)
                val newCurrent = flock.currentCount - birdsHarvested
                val newStatus = if (newCurrent == 0L) "depleted" else flock.status

                val flockUpdates = mutableMapOf<String, Any>(
                    "currentCount" to newCurrent,
                    "totalBirdsHarvested" to (flock.totalBirdsHarvested + birdsHarvested),
                    "totalMeatYieldKg" to BusinessCalculations.roundCurrency(flock.totalMeatYieldKg + dressedWeightKg),
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (flock.defaultProduceItemId.isNullOrBlank() && !targetMeatItemId.isNullOrBlank()) {
                    flockUpdates["defaultProduceItemId"] = targetMeatItemId
                }
                tx.update(flockRef, flockUpdates)

                val logRef = farmRef.collection("poultryLogs").document()
                val logMap = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "flockId" to flockId,
                    "flockName" to flock.name,
                    "logType" to "bird_harvest",
                    "eggsCollected" to 0L,
                    "eggsRejected" to 0L,
                    "usableEggs" to 0L,
                    "birdsHarvested" to birdsHarvested,
                    "dressedWeightKg" to dressedWeightKg,
                    "autoTransferredToRetail" to didAutoTransfer,
                    "feedQty" to 0.0,
                    "mortalityCount" to 0L,
                    "costKes" to allocatedCostKes,
                    "notes" to notes.trim().take(300),
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (targetMeatItemId != null) {
                    logMap["produceInventoryItemId"] = targetMeatItemId
                    logMap["inventoryCreditQty"] = inventoryCreditQty
                }
                tx.set(logRef, logMap)

                if (itemSnap != null && targetMeatItemId != null) {
                    val item = itemSnap.toObject(InventoryItem::class.java)
                        ?: throw IllegalStateException("Target poultry meat SKU not found.")
                    val unitVal = if (allocatedCostKes > 0.0 && inventoryCreditQty > 0.0) {
                        BusinessCalculations.roundCurrency(allocatedCostKes / inventoryCreditQty)
                    } else {
                        item.avgUnitCostKes
                    }
                    val newAvgCost = BusinessCalculations.calculateWeightedAverageUnitCost(
                        existingQty = item.totalQty,
                        existingAvgCostKes = item.avgUnitCostKes,
                        addedQty = inventoryCreditQty,
                        addedUnitCostKes = unitVal
                    )
                    val itemUpdates = mutableMapOf<String, Any>(
                        "totalQty" to (item.totalQty + inventoryCreditQty),
                        "avgUnitCostKes" to newAvgCost,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (didAutoTransfer) {
                        itemUpdates["retailQty"] = item.retailQty + inventoryCreditQty
                    } else {
                        itemUpdates["poultryQty"] = item.poultryQty + inventoryCreditQty
                    }
                    if (item.sourceDepartment == Department.GENERAL_FARM.wire || item.sourceDepartment == Department.RETAIL_SHOP.wire) {
                        itemUpdates["sourceDepartment"] = Department.POULTRY.wire
                    }
                    if (item.originBatchId.isNullOrBlank()) {
                        itemUpdates["originBatchId"] = flock.id
                        itemUpdates["originLabel"] = flock.name.take(80)
                    }
                    tx.update(itemSnap.reference, itemUpdates)

                    tx.set(
                        farmRef.collection("stockMovements").document(),
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to targetMeatItemId,
                            "itemName" to item.name,
                            "movementType" to "bird_harvest",
                            "department" to StockLocation.POULTRY.wire,
                            "quantityDelta" to inventoryCreditQty,
                            "unitCostKes" to unitVal,
                            "referenceId" to logRef.id,
                            "notes" to "Harvested $birdsHarvested bird(s) (${dressedWeightKg} kg) from ${flock.name}".take(300),
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )

                    if (didAutoTransfer) {
                        val transferRef = farmRef.collection("stockTransfers").document()
                        tx.set(
                            transferRef,
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to targetMeatItemId,
                                "itemName" to item.name,
                                "sourceDepartment" to StockLocation.POULTRY.wire,
                                "destinationDepartment" to StockLocation.RETAIL_SHOP.wire,
                                "transferReason" to TransferReason.AUTO_HARVEST_TO_RETAIL.wire,
                                "referenceId" to logRef.id,
                                "quantity" to inventoryCreditQty,
                                "unitCostKes" to newAvgCost,
                                "notes" to "Auto-transfer harvested meat from ${flock.name}".take(300),
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            farmRef.collection("stockMovements").document(),
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to targetMeatItemId,
                                "itemName" to item.name,
                                "movementType" to "transfer",
                                "department" to StockLocation.POULTRY.wire,
                                "quantityDelta" to -inventoryCreditQty,
                                "unitCostKes" to newAvgCost,
                                "referenceId" to transferRef.id,
                                "notes" to "Auto-transfer out to ${StockLocation.RETAIL_SHOP.label}",
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            farmRef.collection("stockMovements").document(),
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to targetMeatItemId,
                                "itemName" to item.name,
                                "movementType" to "transfer",
                                "department" to StockLocation.RETAIL_SHOP.wire,
                                "quantityDelta" to inventoryCreditQty,
                                "unitCostKes" to newAvgCost,
                                "referenceId" to transferRef.id,
                                "notes" to "Auto-transfer in from ${StockLocation.POULTRY.label}",
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.POULTRY.wire,
                        action = "BIRD_HARVEST_LOGGED",
                        entityType = "Flock",
                        entityId = flockId,
                        summary = "Harvested $birdsHarvested bird(s) (${dressedWeightKg} kg, alloc KES $allocatedCostKes) from ${flock.name}" +
                            if (didAutoTransfer) " -> Retail Shop" else "",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, flockRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordFeedIssue(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        flockId: String,
        feedItemId: String,
        sourceLocation: StockLocation,
        feedQty: Double,
        notes: String
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val flockRef = farmRef.collection("flocks").document(flockId)
        val itemRef = farmRef.collection("inventoryItems").document(feedItemId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManagePoultry) {
                "Your role cannot issue poultry feed."
            }
            require(feedQty > 0.0) { "Feed quantity must be greater than zero." }
            require(
                sourceLocation == StockLocation.POULTRY ||
                    sourceLocation == StockLocation.CENTRAL_STORE ||
                    sourceLocation == StockLocation.CROPS
            ) {
                "Issue feed from Poultry Unit, Central Store, or Crop Store."
            }

            db.runTransaction { tx ->
                val flock = tx.get(flockRef).toObject(Flock::class.java)
                    ?: throw IllegalStateException("Flock not found.")
                val item = tx.get(itemRef).toObject(InventoryItem::class.java)
                    ?: throw IllegalStateException("Feed inventory item not found.")

                val available = item.qtyIn(sourceLocation)
                require(available >= feedQty) {
                    "Insufficient ${item.name} in ${sourceLocation.label} (${available} ${item.unit} available)."
                }

                val feedCost = BusinessCalculations.roundCurrency(feedQty * item.avgUnitCostKes)
                val newCentral = if (sourceLocation == StockLocation.CENTRAL_STORE) item.centralStoreQty - feedQty else item.centralStoreQty
                val newPoultry = if (sourceLocation == StockLocation.POULTRY) item.poultryQty - feedQty else item.poultryQty
                val newCrop = if (sourceLocation == StockLocation.CROPS) item.cropQty - feedQty else item.cropQty
                val newTotal = (item.totalQty - feedQty).coerceAtLeast(0.0)

                val logRef = farmRef.collection("poultryLogs").document()
                tx.update(
                    itemRef,
                    mapOf(
                        "centralStoreQty" to newCentral,
                        "poultryQty" to newPoultry,
                        "cropQty" to newCrop,
                        "totalQty" to newTotal,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    flockRef,
                    mapOf(
                        "totalFeedCostKes" to BusinessCalculations.roundCurrency(flock.totalFeedCostKes + feedCost),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    logRef,
                    mapOf(
                        "farmId" to farmId,
                        "flockId" to flockId,
                        "flockName" to flock.name,
                        "logType" to "feed_issue",
                        "eggsCollected" to 0L,
                        "eggsRejected" to 0L,
                        "usableEggs" to 0L,
                        "feedItemId" to feedItemId,
                        "feedSourceLocation" to sourceLocation.wire,
                        "feedQty" to feedQty,
                        "mortalityCount" to 0L,
                        "costKes" to feedCost,
                        "notes" to notes.trim().take(300),
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (sourceLocation == StockLocation.CROPS) {
                    val transferRef = farmRef.collection("stockTransfers").document()
                    tx.set(
                        transferRef,
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to feedItemId,
                            "itemName" to item.name,
                            "sourceDepartment" to StockLocation.CROPS.wire,
                            "destinationDepartment" to StockLocation.POULTRY.wire,
                            "transferReason" to TransferReason.CROP_TO_POULTRY_FEED.wire,
                            "referenceId" to logRef.id,
                            "quantity" to feedQty,
                            "unitCostKes" to item.avgUnitCostKes,
                            "notes" to "Internal crop feed issued to ${flock.name}".take(300),
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(
                        farmRef.collection("stockMovements").document(),
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to feedItemId,
                            "itemName" to item.name,
                            "movementType" to "transfer",
                            "department" to StockLocation.CROPS.wire,
                            "quantityDelta" to -feedQty,
                            "unitCostKes" to item.avgUnitCostKes,
                            "referenceId" to transferRef.id,
                            "notes" to "Internal feed transfer to Poultry (${flock.name})".take(300),
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(
                        farmRef.collection("stockMovements").document(),
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to feedItemId,
                            "itemName" to item.name,
                            "movementType" to "transfer",
                            "department" to StockLocation.POULTRY.wire,
                            "quantityDelta" to feedQty,
                            "unitCostKes" to item.avgUnitCostKes,
                            "referenceId" to transferRef.id,
                            "notes" to "Received internal feed from Crop Store".take(300),
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(
                        farmRef.collection("stockMovements").document(),
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to feedItemId,
                            "itemName" to item.name,
                            "movementType" to "internal_consumption",
                            "department" to StockLocation.POULTRY.wire,
                            "quantityDelta" to -feedQty,
                            "unitCostKes" to item.avgUnitCostKes,
                            "referenceId" to logRef.id,
                            "notes" to "Consumed homegrown ${item.name} by ${flock.name}".take(300),
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        farmRef.collection("stockMovements").document(),
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to feedItemId,
                            "itemName" to item.name,
                            "movementType" to "feed_issue",
                            "department" to sourceLocation.wire,
                            "quantityDelta" to -feedQty,
                            "unitCostKes" to item.avgUnitCostKes,
                            "referenceId" to logRef.id,
                            "notes" to "Issued $feedQty ${item.unit} to ${flock.name}",
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (feedCost > 0.0) {
                        tx.set(
                            farmRef.collection("ledgerEntries").document(),
                            mapOf(
                                "farmId" to farmId,
                                "entryType" to "expense",
                                "department" to Department.POULTRY.wire,
                                "category" to "Poultry Feed Usage",
                                "amountKes" to feedCost,
                                "channel" to "inventory_cost",
                                "description" to "Feed consumed: $feedQty ${item.unit} ${item.name} (${flock.name})",
                                "referenceId" to logRef.id,
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.POULTRY.wire,
                        action = "FEED_ISSUED",
                        entityType = "Flock",
                        entityId = flockId,
                        summary = "Issued $feedQty ${item.unit} of ${item.name} from ${sourceLocation.label} to ${flock.name} (KES $feedCost)",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, flockRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordMortalityOrHealth(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        flockId: String,
        isMortality: Boolean,
        mortalityCount: Long,
        treatmentCostKes: Double,
        paymentMethod: PaymentMethod,
        mpesaCode: String?,
        notes: String
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val flockRef = farmRef.collection("flocks").document(flockId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManagePoultry) {
                "Your role cannot log poultry mortality or health."
            }
            if (isMortality) {
                require(mortalityCount > 0L) { "Mortality count must be greater than zero." }
            } else {
                require(treatmentCostKes >= 0.0) { "Cost cannot be negative." }
            }

            db.runTransaction { tx ->
                val flock = tx.get(flockRef).toObject(Flock::class.java)
                    ?: throw IllegalStateException("Flock not found.")
                val logRef = farmRef.collection("poultryLogs").document()

                if (isMortality) {
                    require(mortalityCount <= flock.currentCount) {
                        "Mortality ($mortalityCount) exceeds live flock count (${flock.currentCount})."
                    }
                    val newCurrent = flock.currentCount - mortalityCount
                    val newStatus = if (newCurrent == 0L) "depleted" else flock.status
                    tx.update(
                        flockRef,
                        mapOf(
                            "currentCount" to newCurrent,
                            "totalMortality" to (flock.totalMortality + mortalityCount),
                            "status" to newStatus,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else if (treatmentCostKes > 0.0) {
                    val ledgerMap = mutableMapOf<String, Any>(
                        "farmId" to farmId,
                        "entryType" to "expense",
                        "department" to Department.POULTRY.wire,
                        "category" to "Veterinary & Health",
                        "amountKes" to BusinessCalculations.roundCurrency(treatmentCostKes),
                        "channel" to paymentMethod.wire,
                        "description" to "Health treatment (${flock.name}): ${notes.trim().ifBlank { "Routine care" }}",
                        "referenceId" to logRef.id,
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { ledgerMap["mpesaCode"] = it.take(40) }
                    tx.set(farmRef.collection("ledgerEntries").document(), ledgerMap)
                }

                tx.set(
                    logRef,
                    mapOf(
                        "farmId" to farmId,
                        "flockId" to flockId,
                        "flockName" to flock.name,
                        "logType" to if (isMortality) "mortality" else "health_treatment",
                        "eggsCollected" to 0L,
                        "eggsRejected" to 0L,
                        "usableEggs" to 0L,
                        "feedQty" to 0.0,
                        "mortalityCount" to if (isMortality) mortalityCount else 0L,
                        "costKes" to if (isMortality) 0.0 else BusinessCalculations.roundCurrency(treatmentCostKes),
                        "notes" to notes.trim().take(300),
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.POULTRY.wire,
                        action = if (isMortality) "MORTALITY_LOGGED" else "HEALTH_TREATMENT_LOGGED",
                        entityType = "Flock",
                        entityId = flockId,
                        summary = if (isMortality) {
                            "Recorded mortality of $mortalityCount birds in ${flock.name}"
                        } else {
                            "Logged health treatment for ${flock.name} (KES $treatmentCostKes)"
                        },
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, flockRef.path)
            Result.failure(e)
        }
    }

    suspend fun createPlot(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        name: String,
        acreage: Double,
        soilType: String,
        irrigationSource: String
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val plotRef = farmRef.collection("plots").document()
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageCropsAndPlots) {
                "Your role cannot create plots."
            }
            val cleanName = name.trim()
            require(cleanName.length in 1..80) { "Plot name must be 1 to 80 characters." }
            require(acreage > 0.0) { "Acreage must be greater than zero." }

            val batch = db.batch()
            batch.set(
                plotRef,
                mapOf(
                    "farmId" to farmId,
                    "name" to cleanName,
                    "acreage" to acreage,
                    "soilType" to soilType.trim().take(60),
                    "irrigationSource" to irrigationSource.trim().take(60),
                    "status" to "available",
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
                    department = Department.CROPS.wire,
                    action = "PLOT_CREATED",
                    entityType = "Plot",
                    entityId = plotRef.id,
                    summary = "Registered plot '$cleanName' ($acreage acres)",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(plotRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, plotRef.path)
            Result.failure(e)
        }
    }

    suspend fun createSeason(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        name: String,
        startDateLabel: String,
        endDateLabel: String
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val seasonRef = farmRef.collection("seasons").document()
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageCropsAndPlots) {
                "Your role cannot create farming seasons."
            }
            val cleanName = name.trim()
            require(cleanName.length in 1..80) { "Season name is required." }

            val batch = db.batch()
            batch.set(
                seasonRef,
                mapOf(
                    "farmId" to farmId,
                    "name" to cleanName,
                    "startDateLabel" to startDateLabel.trim().ifBlank { "Start" }.take(40),
                    "endDateLabel" to endDateLabel.trim().ifBlank { "End" }.take(40),
                    "status" to "active",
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
                    department = Department.CROPS.wire,
                    action = "SEASON_CREATED",
                    entityType = "FarmingSeason",
                    entityId = seasonRef.id,
                    summary = "Created farming season '$cleanName'",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(seasonRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, seasonRef.path)
            Result.failure(e)
        }
    }

    suspend fun plantCrop(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        cropName: String,
        variety: String,
        plotId: String,
        plotName: String,
        seasonId: String,
        seasonName: String,
        plantedDateLabel: String,
        expectedHarvestLabel: String,
        produceInventoryItemId: String? = null
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val cropRef = farmRef.collection("crops").document()
        val plotRef = farmRef.collection("plots").document(plotId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageCropsAndPlots) {
                "Your role cannot plant crop cycles."
            }
            val cleanCrop = cropName.trim()
            require(cleanCrop.length in 1..80) { "Crop name is required." }

            val cropMap = mutableMapOf<String, Any>(
                "farmId" to farmId,
                "cropName" to cleanCrop,
                "variety" to variety.trim().take(60),
                "plotId" to plotId,
                "plotName" to plotName,
                "seasonId" to seasonId,
                "seasonName" to seasonName,
                "plantedDateLabel" to plantedDateLabel.trim().ifBlank { "Today" }.take(40),
                "expectedHarvestLabel" to expectedHarvestLabel.trim().ifBlank { "TBD" }.take(40),
                "accumulatedCostKes" to 0.0,
                "harvestedGrossQty" to 0.0,
                "harvestedLossQty" to 0.0,
                "usableYieldQty" to 0.0,
                "status" to "planted",
                "memberUids" to memberUids,
                "createdByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            produceInventoryItemId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                cropMap["produceInventoryItemId"] = it
            }

            val batch = db.batch()
            batch.set(cropRef, cropMap)
            batch.update(
                plotRef,
                mapOf(
                    "status" to "planted",
                    "activeCropId" to cropRef.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                farmRef.collection("auditLogs").document(),
                buildAuditLogMap(
                    farmId = farmId,
                    actor = actor,
                    department = Department.CROPS.wire,
                    action = "CROP_PLANTED",
                    entityType = "CropCycle",
                    entityId = cropRef.id,
                    summary = "Planted $cleanCrop on $plotName ($seasonName)",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(cropRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, cropRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateCropGrowthStage(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        cropId: String,
        targetStage: com.example.domain.model.CropStage
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val cropRef = farmRef.collection("crops").document(cropId)
        return try {
            requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageCropsAndPlots) {
                "Your role cannot update crop growth stages."
            }

            db.runTransaction { tx ->
                val crop = tx.get(cropRef).toObject(CropCycle::class.java)
                    ?: throw IllegalStateException("Crop cycle not found.")
                require(crop.status != com.example.domain.model.CropStage.CLOSED.wire) {
                    "Closed crop cycles cannot change stage."
                }
                val plotRef = crop.plotId.takeIf { it.isNotBlank() }?.let {
                    farmRef.collection("plots").document(it)
                }
                val plotSnap = plotRef?.let { tx.get(it) }

                tx.update(
                    cropRef,
                    mapOf(
                        "status" to targetStage.wire,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (targetStage == com.example.domain.model.CropStage.CLOSED && plotRef != null && plotSnap?.exists() == true) {
                    tx.update(
                        plotRef,
                        mapOf(
                            "status" to "available",
                            "activeCropId" to FieldValue.delete(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.CROPS.wire,
                        action = "CROP_STAGE_UPDATED",
                        entityType = "CropCycle",
                        entityId = cropId,
                        summary = "Updated ${crop.cropName} stage to ${targetStage.label}",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, cropRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordCropInputOrLabor(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        cropId: String,
        inventoryItemId: String?,
        sourceLocation: StockLocation,
        quantityUsed: Double,
        directLaborCostKes: Double,
        paymentMethod: PaymentMethod,
        mpesaCode: String?,
        notes: String
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val cropRef = farmRef.collection("crops").document(cropId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageCropsAndPlots) {
                "Your role cannot log crop inputs or labor."
            }
            if (inventoryItemId != null) {
                require(quantityUsed > 0.0) { "Input quantity must be positive." }
                require(sourceLocation == StockLocation.CROPS || sourceLocation == StockLocation.CENTRAL_STORE) {
                    "Apply crop inputs from Crop Store or Central Store."
                }
            } else {
                require(directLaborCostKes > 0.0) { "Labor cost must be greater than zero." }
            }

            db.runTransaction { tx ->
                val crop = tx.get(cropRef).toObject(CropCycle::class.java)
                    ?: throw IllegalStateException("Crop cycle not found.")
                val itemSnap = if (inventoryItemId != null) {
                    tx.get(farmRef.collection("inventoryItems").document(inventoryItemId))
                } else null

                val activityRef = farmRef.collection("cropActivities").document()
                val costKes: Double
                val activityMap = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "cropId" to cropId,
                    "cropName" to crop.cropName,
                    "harvestGrossQty" to 0.0,
                    "harvestLossQty" to 0.0,
                    "usableYieldQty" to 0.0,
                    "qualityGrade" to "",
                    "notes" to notes.trim().take(300),
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )

                if (itemSnap != null && inventoryItemId != null) {
                    val item = itemSnap.toObject(InventoryItem::class.java)
                        ?: throw IllegalStateException("Inventory item not found.")
                    val available = item.qtyIn(sourceLocation)
                    require(available >= quantityUsed) {
                        "Insufficient ${item.name} in ${sourceLocation.label} ($available ${item.unit} available)."
                    }
                    costKes = BusinessCalculations.roundCurrency(quantityUsed * item.avgUnitCostKes)
                    val newCentral = if (sourceLocation == StockLocation.CENTRAL_STORE) item.centralStoreQty - quantityUsed else item.centralStoreQty
                    val newCrop = if (sourceLocation == StockLocation.CROPS) item.cropQty - quantityUsed else item.cropQty
                    val newTotal = (item.totalQty - quantityUsed).coerceAtLeast(0.0)

                    tx.update(
                        itemSnap.reference,
                        mapOf(
                            "centralStoreQty" to newCentral,
                            "cropQty" to newCrop,
                            "totalQty" to newTotal,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(
                        farmRef.collection("stockMovements").document(),
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to inventoryItemId,
                            "itemName" to item.name,
                            "movementType" to "crop_input",
                            "department" to sourceLocation.wire,
                            "quantityDelta" to -quantityUsed,
                            "unitCostKes" to item.avgUnitCostKes,
                            "referenceId" to activityRef.id,
                            "notes" to "Applied $quantityUsed ${item.unit} to ${crop.cropName}",
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (costKes > 0.0) {
                        tx.set(
                            farmRef.collection("ledgerEntries").document(),
                            mapOf(
                                "farmId" to farmId,
                                "entryType" to "expense",
                                "department" to Department.CROPS.wire,
                                "category" to "Crop Inputs Usage",
                                "amountKes" to costKes,
                                "channel" to "inventory_cost",
                                "description" to "Crop input: $quantityUsed ${item.unit} ${item.name} (${crop.cropName})",
                                "referenceId" to activityRef.id,
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    activityMap["activityType"] = "input_usage"
                    activityMap["inventoryItemId"] = inventoryItemId
                    activityMap["sourceLocation"] = sourceLocation.wire
                    activityMap["quantityUsed"] = quantityUsed
                    activityMap["costKes"] = costKes
                } else {
                    costKes = BusinessCalculations.roundCurrency(directLaborCostKes)
                    val ledgerMap = mutableMapOf<String, Any>(
                        "farmId" to farmId,
                        "entryType" to "expense",
                        "department" to Department.CROPS.wire,
                        "category" to "Crop Field Labor",
                        "amountKes" to costKes,
                        "channel" to paymentMethod.wire,
                        "description" to "Field labor (${crop.cropName}): ${notes.trim().ifBlank { "Cultivation" }}",
                        "referenceId" to activityRef.id,
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    mpesaCode?.trim()?.takeIf { it.isNotEmpty() }?.let { ledgerMap["mpesaCode"] = it.take(40) }
                    tx.set(farmRef.collection("ledgerEntries").document(), ledgerMap)
                    activityMap["activityType"] = "field_labor"
                    activityMap["quantityUsed"] = 0.0
                    activityMap["costKes"] = costKes
                }

                tx.update(
                    cropRef,
                    mapOf(
                        "accumulatedCostKes" to BusinessCalculations.roundCurrency(crop.accumulatedCostKes + costKes),
                        "status" to if (crop.status == "planted") "growing" else crop.status,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(activityRef, activityMap)
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.CROPS.wire,
                        action = if (inventoryItemId != null) "CROP_INPUT_APPLIED" else "CROP_LABOR_LOGGED",
                        entityType = "CropCycle",
                        entityId = cropId,
                        summary = "Logged ${if (inventoryItemId != null) "input" else "labor"} for ${crop.cropName} (KES $costKes)",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, cropRef.path)
            Result.failure(e)
        }
    }

    suspend fun recordCropHarvest(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        cropId: String,
        targetProduceItemId: String,
        harvestGrossQty: Double,
        harvestLossQty: Double,
        qualityGrade: String,
        releasePlot: Boolean,
        autoTransferToRetail: Boolean = false,
        notes: String
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val cropRef = farmRef.collection("crops").document(cropId)
        val itemRef = farmRef.collection("inventoryItems").document(targetProduceItemId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageCropsAndPlots) {
                "Your role cannot record crop harvests."
            }
            require(harvestGrossQty > 0.0) { "Harvested gross quantity must be positive." }
            require(harvestLossQty in 0.0..harvestGrossQty) { "Loss cannot exceed gross harvest." }
            val usableYield = harvestGrossQty - harvestLossQty

            db.runTransaction { tx ->
                val crop = tx.get(cropRef).toObject(CropCycle::class.java)
                    ?: throw IllegalStateException("Crop cycle not found.")
                val item = tx.get(itemRef).toObject(InventoryItem::class.java)
                    ?: throw IllegalStateException("Produce inventory item not found.")
                val plotRef = farmRef.collection("plots").document(crop.plotId)
                val plotSnap = tx.get(plotRef)
                val didAutoTransfer = autoTransferToRetail && usableYield > 0.0

                val unitVal = if (usableYield > 0.0 && crop.accumulatedCostKes > 0.0) {
                    BusinessCalculations.roundCurrency(crop.accumulatedCostKes / usableYield)
                } else {
                    item.avgUnitCostKes
                }
                val newAvgCost = if (usableYield > 0.0) {
                    BusinessCalculations.calculateWeightedAverageUnitCost(
                        existingQty = item.totalQty,
                        existingAvgCostKes = item.avgUnitCostKes,
                        addedQty = usableYield,
                        addedUnitCostKes = unitVal
                    )
                } else {
                    item.avgUnitCostKes
                }

                val activityRef = farmRef.collection("cropActivities").document()
                tx.update(
                    cropRef,
                    mapOf(
                        "produceInventoryItemId" to targetProduceItemId,
                        "harvestedGrossQty" to (crop.harvestedGrossQty + harvestGrossQty),
                        "harvestedLossQty" to (crop.harvestedLossQty + harvestLossQty),
                        "usableYieldQty" to (crop.usableYieldQty + usableYield),
                        "status" to if (releasePlot) "closed" else "harvested",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (releasePlot && plotSnap.exists()) {
                    tx.update(
                        plotRef,
                        mapOf(
                            "status" to "available",
                            "activeCropId" to FieldValue.delete(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                if (usableYield > 0.0) {
                    val itemUpdates = mutableMapOf<String, Any>(
                        "totalQty" to (item.totalQty + usableYield),
                        "avgUnitCostKes" to newAvgCost,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (didAutoTransfer) {
                        itemUpdates["retailQty"] = item.retailQty + usableYield
                    } else {
                        itemUpdates["cropQty"] = item.cropQty + usableYield
                    }
                    if (item.sourceDepartment == Department.GENERAL_FARM.wire || item.sourceDepartment == Department.RETAIL_SHOP.wire) {
                        itemUpdates["sourceDepartment"] = Department.CROPS.wire
                    }
                    if (item.originBatchId.isNullOrBlank()) {
                        itemUpdates["originBatchId"] = crop.id
                        itemUpdates["originLabel"] = "${crop.cropName} (${crop.plotName})".take(80)
                    }
                    tx.update(itemRef, itemUpdates)

                    tx.set(
                        farmRef.collection("stockMovements").document(),
                        mapOf(
                            "farmId" to farmId,
                            "itemId" to targetProduceItemId,
                            "itemName" to item.name,
                            "movementType" to "crop_harvest",
                            "department" to StockLocation.CROPS.wire,
                            "quantityDelta" to usableYield,
                            "unitCostKes" to unitVal,
                            "referenceId" to activityRef.id,
                            "notes" to "Harvested from ${crop.cropName} (${crop.plotName}), Grade: ${qualityGrade.ifBlank { "A" }}".take(300),
                            "memberUids" to memberUids,
                            "createdByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (didAutoTransfer) {
                        val transferRef = farmRef.collection("stockTransfers").document()
                        tx.set(
                            transferRef,
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to targetProduceItemId,
                                "itemName" to item.name,
                                "sourceDepartment" to StockLocation.CROPS.wire,
                                "destinationDepartment" to StockLocation.RETAIL_SHOP.wire,
                                "transferReason" to TransferReason.AUTO_HARVEST_TO_RETAIL.wire,
                                "referenceId" to activityRef.id,
                                "quantity" to usableYield,
                                "unitCostKes" to newAvgCost,
                                "notes" to "Auto-transfer harvest from ${crop.cropName} (${crop.plotName})".take(300),
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            farmRef.collection("stockMovements").document(),
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to targetProduceItemId,
                                "itemName" to item.name,
                                "movementType" to "transfer",
                                "department" to StockLocation.CROPS.wire,
                                "quantityDelta" to -usableYield,
                                "unitCostKes" to newAvgCost,
                                "referenceId" to transferRef.id,
                                "notes" to "Auto-transfer out to ${StockLocation.RETAIL_SHOP.label}",
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            farmRef.collection("stockMovements").document(),
                            mapOf(
                                "farmId" to farmId,
                                "itemId" to targetProduceItemId,
                                "itemName" to item.name,
                                "movementType" to "transfer",
                                "department" to StockLocation.RETAIL_SHOP.wire,
                                "quantityDelta" to usableYield,
                                "unitCostKes" to newAvgCost,
                                "referenceId" to transferRef.id,
                                "notes" to "Auto-transfer in from ${StockLocation.CROPS.label}",
                                "memberUids" to memberUids,
                                "createdByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
                tx.set(
                    activityRef,
                    mapOf(
                        "farmId" to farmId,
                        "cropId" to cropId,
                        "cropName" to crop.cropName,
                        "activityType" to "harvest",
                        "inventoryItemId" to targetProduceItemId,
                        "quantityUsed" to 0.0,
                        "costKes" to 0.0,
                        "harvestGrossQty" to harvestGrossQty,
                        "harvestLossQty" to harvestLossQty,
                        "usableYieldQty" to usableYield,
                        "qualityGrade" to qualityGrade.trim().take(40),
                        "autoTransferredToRetail" to didAutoTransfer,
                        "notes" to notes.trim().take(300),
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.CROPS.wire,
                        action = "CROP_HARVESTED",
                        entityType = "CropCycle",
                        entityId = cropId,
                        summary = "Harvested $usableYield ${item.unit} usable (${harvestLossQty} loss) from ${crop.cropName}" +
                            if (didAutoTransfer) " -> Retail Shop" else "",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, cropRef.path)
            Result.failure(e)
        }
    }

    suspend fun createInventoryItem(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        sku: String,
        name: String,
        category: InventoryCategory,
        unit: String,
        initialLocation: StockLocation,
        initialQty: Double,
        unitCostKes: Double,
        retailPriceKes: Double,
        reorderThreshold: Double,
        sourceDepartment: Department = category.defaultSourceDepartment(),
        originBatchId: String? = null,
        originLabel: String? = null
    ): Result<String> {
        val farmRef = db.collection("farms").document(farmId)
        val itemRef = farmRef.collection("inventoryItems").document()
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canManageInventory) {
                "Your role cannot create inventory items."
            }
            val cleanSku = sku.trim().uppercase().take(40)
            val cleanName = name.trim()
            val cleanUnit = unit.trim().take(24)
            require(cleanSku.isNotEmpty()) { "SKU is required." }
            require(cleanName.length in 1..80) { "Item name must be 1 to 80 characters." }
            require(cleanUnit.isNotEmpty()) { "Unit is required." }
            require(initialQty >= 0.0 && unitCostKes >= 0.0 && retailPriceKes >= 0.0 && reorderThreshold >= 0.0) {
                "Quantities and prices cannot be negative."
            }

            val central = if (initialLocation == StockLocation.CENTRAL_STORE) initialQty else 0.0
            val poultry = if (initialLocation == StockLocation.POULTRY) initialQty else 0.0
            val crop = if (initialLocation == StockLocation.CROPS) initialQty else 0.0
            val retail = if (initialLocation == StockLocation.RETAIL_SHOP) initialQty else 0.0

            val itemMap = mutableMapOf<String, Any>(
                "farmId" to farmId,
                "sku" to cleanSku,
                "name" to cleanName,
                "category" to category.wire,
                "unit" to cleanUnit,
                "sourceDepartment" to sourceDepartment.wire,
                "centralStoreQty" to central,
                "poultryQty" to poultry,
                "cropQty" to crop,
                "retailQty" to retail,
                "totalQty" to initialQty,
                "avgUnitCostKes" to BusinessCalculations.roundCurrency(unitCostKes),
                "retailPriceKes" to BusinessCalculations.roundCurrency(retailPriceKes),
                "reorderThreshold" to reorderThreshold,
                "memberUids" to memberUids,
                "createdByUid" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            originBatchId?.trim()?.takeIf { it.isNotEmpty() }?.let { itemMap["originBatchId"] = it }
            originLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { itemMap["originLabel"] = it.take(80) }

            val batch = db.batch()
            batch.set(itemRef, itemMap)
            if (initialQty > 0.0) {
                batch.set(
                    farmRef.collection("stockMovements").document(),
                    mapOf(
                        "farmId" to farmId,
                        "itemId" to itemRef.id,
                        "itemName" to cleanName,
                        "movementType" to "adjustment",
                        "department" to initialLocation.wire,
                        "quantityDelta" to initialQty,
                        "unitCostKes" to BusinessCalculations.roundCurrency(unitCostKes),
                        "referenceId" to itemRef.id,
                        "notes" to "Opening stock balance",
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                farmRef.collection("auditLogs").document(),
                buildAuditLogMap(
                    farmId = farmId,
                    actor = actor,
                    department = Department.GENERAL_FARM.wire,
                    action = "INVENTORY_ITEM_CREATED",
                    entityType = "InventoryItem",
                    entityId = itemRef.id,
                    summary = "Created inventory SKU $cleanSku '$cleanName' ($initialQty $cleanUnit, origin: ${sourceDepartment.label})",
                    memberUids = memberUids
                )
            )
            batch.commit().await()
            Result.success(itemRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, itemRef.path)
            Result.failure(e)
        }
    }

    suspend fun transferStock(
        farmId: String,
        actor: FarmMember,
        memberUids: List<String>,
        itemId: String,
        sourceDepartment: StockLocation,
        destinationDepartment: StockLocation,
        quantity: Double,
        notes: String,
        transferReason: TransferReason = TransferReason.RESTOCK,
        referenceId: String? = null
    ): Result<Unit> {
        val farmRef = db.collection("farms").document(farmId)
        val itemRef = farmRef.collection("inventoryItems").document(itemId)
        return try {
            val uid = requireActorUid(actor)
            check(RolePolicy.capabilitiesFor(actor.staffRole()).canTransferStock) {
                "Your role cannot transfer stock between departments."
            }
            require(sourceDepartment != destinationDepartment) {
                "Source and destination departments must be different."
            }
            require(quantity > 0.0) { "Transfer quantity must be greater than zero." }

            db.runTransaction { tx ->
                val item = tx.get(itemRef).toObject(InventoryItem::class.java)
                    ?: throw IllegalStateException("Inventory item not found.")
                val available = item.qtyIn(sourceDepartment)
                require(available >= quantity) {
                    "Insufficient stock in ${sourceDepartment.label}: $available ${item.unit} available."
                }

                var central = item.centralStoreQty
                var poultry = item.poultryQty
                var crops = item.cropQty
                var retail = item.retailQty

                when (sourceDepartment) {
                    StockLocation.CENTRAL_STORE -> central -= quantity
                    StockLocation.POULTRY -> poultry -= quantity
                    StockLocation.CROPS -> crops -= quantity
                    StockLocation.RETAIL_SHOP -> retail -= quantity
                }
                when (destinationDepartment) {
                    StockLocation.CENTRAL_STORE -> central += quantity
                    StockLocation.POULTRY -> poultry += quantity
                    StockLocation.CROPS -> crops += quantity
                    StockLocation.RETAIL_SHOP -> retail += quantity
                }

                val transferRef = farmRef.collection("stockTransfers").document()
                val transferMap = mutableMapOf<String, Any>(
                    "farmId" to farmId,
                    "itemId" to itemId,
                    "itemName" to item.name,
                    "sourceDepartment" to sourceDepartment.wire,
                    "destinationDepartment" to destinationDepartment.wire,
                    "transferReason" to transferReason.wire,
                    "quantity" to quantity,
                    "unitCostKes" to item.avgUnitCostKes,
                    "notes" to notes.trim().take(300),
                    "memberUids" to memberUids,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                referenceId?.trim()?.takeIf { it.isNotEmpty() }?.let { transferMap["referenceId"] = it.take(128) }

                tx.update(
                    itemRef,
                    mapOf(
                        "centralStoreQty" to central,
                        "poultryQty" to poultry,
                        "cropQty" to crops,
                        "retailQty" to retail,
                        "totalQty" to (central + poultry + crops + retail),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(transferRef, transferMap)
                tx.set(
                    farmRef.collection("stockMovements").document(),
                    mapOf(
                        "farmId" to farmId,
                        "itemId" to itemId,
                        "itemName" to item.name,
                        "movementType" to "transfer",
                        "department" to sourceDepartment.wire,
                        "quantityDelta" to -quantity,
                        "unitCostKes" to item.avgUnitCostKes,
                        "referenceId" to transferRef.id,
                        "notes" to "Transfer out to ${destinationDepartment.label}",
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    farmRef.collection("stockMovements").document(),
                    mapOf(
                        "farmId" to farmId,
                        "itemId" to itemId,
                        "itemName" to item.name,
                        "movementType" to "transfer",
                        "department" to destinationDepartment.wire,
                        "quantityDelta" to quantity,
                        "unitCostKes" to item.avgUnitCostKes,
                        "referenceId" to transferRef.id,
                        "notes" to "Transfer in from ${sourceDepartment.label}",
                        "memberUids" to memberUids,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    farmRef.collection("auditLogs").document(),
                    buildAuditLogMap(
                        farmId = farmId,
                        actor = actor,
                        department = Department.GENERAL_FARM.wire,
                        action = "STOCK_TRANSFERRED",
                        entityType = "StockTransfer",
                        entityId = transferRef.id,
                        summary = "Transferred $quantity ${item.unit} of ${item.name} from ${sourceDepartment.label} to ${destinationDepartment.label}",
                        memberUids = memberUids
                    )
                )
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, itemRef.path)
            Result.failure(e)
        }
    }
}
