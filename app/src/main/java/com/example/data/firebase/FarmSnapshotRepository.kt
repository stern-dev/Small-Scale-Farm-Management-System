package com.example.data.firebase

import com.example.domain.model.ApprovalRequest
import com.example.domain.model.AuditLog
import com.example.domain.model.CropActivity
import com.example.domain.model.CropCycle
import com.example.domain.model.Customer
import com.example.domain.model.FarmMember
import com.example.domain.model.FarmTask
import com.example.domain.model.FarmingSeason
import com.example.domain.model.Flock
import com.example.domain.model.InventoryItem
import com.example.domain.model.LedgerEntry
import com.example.domain.model.Plot
import com.example.domain.model.PoultryLog
import com.example.domain.model.Purchase
import com.example.domain.model.Sale
import com.example.domain.model.SaleLineItem
import com.example.domain.model.StockMovement
import com.example.domain.model.StockTransfer
import com.example.domain.model.Supplier
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FarmSnapshotRepository(private val db: FirebaseFirestore) {

    private val auth = Firebase.auth

    private inline fun <reified T> observeFarmCollection(
        farmId: String,
        uid: String,
        collectionName: String,
        crossinline sortSelector: (T) -> Timestamp?
    ): Flow<List<T>> =
        db.collection("farms").document(farmId).collection(collectionName)
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { sortSelector(it) ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val root = unwrapFirestoreFailure(error)
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(root, OperationType.LIST, "farms/$farmId/$collectionName")
                }
                throw error
            }

    fun observeFlocks(farmId: String, uid: String): Flow<List<Flock>> =
        observeFarmCollection(farmId, uid, "flocks") { it.createdAt }

    fun observePoultryLogs(farmId: String, uid: String): Flow<List<PoultryLog>> =
        observeFarmCollection(farmId, uid, "poultryLogs") { it.createdAt }

    fun observePlots(farmId: String, uid: String): Flow<List<Plot>> =
        observeFarmCollection(farmId, uid, "plots") { it.createdAt }

    fun observeSeasons(farmId: String, uid: String): Flow<List<FarmingSeason>> =
        observeFarmCollection(farmId, uid, "seasons") { it.createdAt }

    fun observeCrops(farmId: String, uid: String): Flow<List<CropCycle>> =
        observeFarmCollection(farmId, uid, "crops") { it.createdAt }

    fun observeCropActivities(farmId: String, uid: String): Flow<List<CropActivity>> =
        observeFarmCollection(farmId, uid, "cropActivities") { it.createdAt }

    fun observeInventory(farmId: String, uid: String): Flow<List<InventoryItem>> =
        observeFarmCollection(farmId, uid, "inventoryItems") { it.updatedAt ?: it.createdAt }

    fun observeStockMovements(farmId: String, uid: String): Flow<List<StockMovement>> =
        observeFarmCollection(farmId, uid, "stockMovements") { it.createdAt }

    fun observeStockTransfers(farmId: String, uid: String): Flow<List<StockTransfer>> =
        observeFarmCollection(farmId, uid, "stockTransfers") { it.createdAt }

    fun observeCustomers(farmId: String, uid: String): Flow<List<Customer>> =
        observeFarmCollection(farmId, uid, "customers") { it.createdAt }

    fun observeSuppliers(farmId: String, uid: String): Flow<List<Supplier>> =
        observeFarmCollection(farmId, uid, "suppliers") { it.createdAt }

    fun observeSales(farmId: String, uid: String): Flow<List<Sale>> =
        observeFarmCollection(farmId, uid, "sales") { it.createdAt }

    fun observePurchases(farmId: String, uid: String): Flow<List<Purchase>> =
        observeFarmCollection(farmId, uid, "purchases") { it.createdAt }

    fun observeLedgerEntries(farmId: String, uid: String): Flow<List<LedgerEntry>> =
        observeFarmCollection(farmId, uid, "ledgerEntries") { it.createdAt }

    fun observeApprovals(farmId: String, uid: String): Flow<List<ApprovalRequest>> =
        observeFarmCollection(farmId, uid, "approvals") { it.createdAt }

    fun observeTasks(farmId: String, uid: String): Flow<List<FarmTask>> =
        observeFarmCollection(farmId, uid, "tasks") { it.createdAt }

    fun observeAuditLogs(farmId: String, uid: String): Flow<List<AuditLog>> =
        observeFarmCollection(farmId, uid, "auditLogs") { it.createdAt }

    suspend fun getSaleLineItems(farmId: String, saleId: String, uid: String): Result<List<SaleLineItem>> {
        val path = "farms/$farmId/sales/$saleId/items"
        return try {
            val snap = db.collection("farms").document(farmId)
                .collection("sales").document(saleId)
                .collection("items")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val items = snap.toObjects(SaleLineItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            Result.success(items)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }
}

internal fun buildAuditLogMap(
    farmId: String,
    actor: FarmMember,
    department: String,
    action: String,
    entityType: String,
    entityId: String,
    summary: String,
    memberUids: List<String>
): Map<String, Any> = mapOf(
    "farmId" to farmId,
    "actorUid" to actor.uid,
    "actorName" to actor.displayName.take(80).ifBlank { "Staff" },
    "actorRole" to actor.role,
    "department" to department,
    "action" to action.take(60),
    "entityType" to entityType.take(60),
    "entityId" to entityId.take(128),
    "summary" to summary.take(400),
    "memberUids" to memberUids,
    "createdAt" to FieldValue.serverTimestamp()
)
