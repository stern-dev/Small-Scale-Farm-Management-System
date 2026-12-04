package com.example.data.firebase

import com.example.domain.logic.BusinessCalculations
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmInvite
import com.example.domain.model.FarmMember
import com.example.domain.model.StaffRole
import com.example.domain.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class WorkspaceRepository(private val db: FirebaseFirestore) {

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    suspend fun ensureUserProfile(uid: String, email: String, displayName: String): Result<Unit> {
        val path = "users/$uid"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Authenticated user mismatch" }
            val ref = db.collection("users").document(uid)
            val snap = ref.get().await()
            val safeName = displayName.trim().ifBlank { email.substringBefore("@") }.take(80)
            val safeEmail = email.trim().lowercase().take(160)
            if (!snap.exists()) {
                val payload = mapOf(
                    "uid" to uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            } else {
                ref.update(
                    mapOf(
                        "email" to safeEmail,
                        "displayName" to safeName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(uid: String): Flow<UserProfile?> =
        db.collection("users").document(uid)
            .snapshots()
            .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val root = unwrapFirestoreFailure(error)
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(root, OperationType.GET, "users/$uid")
                }
                throw error
            }

    fun observeMyFarms(uid: String): Flow<List<Farm>> =
        db.collection("farms")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snap -> snap.toObjects(Farm::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val root = unwrapFirestoreFailure(error)
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(root, OperationType.LIST, "farms")
                }
                throw error
            }

    fun observeIncomingInvites(email: String): Flow<List<FarmInvite>> =
        db.collection("farmInvites")
            .whereEqualTo("invitedEmail", email.trim().lowercase())
            .snapshots()
            .map { snap ->
                snap.toObjects(FarmInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.status == "pending" }
            }
            .catch { error ->
                val root = unwrapFirestoreFailure(error)
                if (auth.currentUser != null) {
                    handleFirestoreError(root, OperationType.LIST, "farmInvites")
                }
                throw error
            }

    fun observeFarmInvites(farmOwnerUid: String, farmId: String): Flow<List<FarmInvite>> =
        db.collection("farmInvites")
            .whereEqualTo("farmOwnerUid", farmOwnerUid)
            .snapshots()
            .map { snap ->
                snap.toObjects(FarmInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.farmId == farmId }
            }
            .catch { error ->
                val root = unwrapFirestoreFailure(error)
                if (auth.currentUser != null) {
                    handleFirestoreError(root, OperationType.LIST, "farmInvites")
                }
                throw error
            }

    fun observeInvitesCreatedBy(creatorUid: String, farmId: String): Flow<List<FarmInvite>> =
        db.collection("farmInvites")
            .whereEqualTo("invitedByUid", creatorUid)
            .snapshots()
            .map { snap ->
                snap.toObjects(FarmInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.farmId == farmId }
            }
            .catch { error ->
                val root = unwrapFirestoreFailure(error)
                if (auth.currentUser != null) {
                    handleFirestoreError(root, OperationType.LIST, "farmInvites")
                }
                throw error
            }

    fun observeFarmMembers(farmId: String, uid: String): Flow<List<FarmMember>> =
        db.collection("farms").document(farmId).collection("members")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snap -> snap.toObjects(FarmMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val root = unwrapFirestoreFailure(error)
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(root, OperationType.LIST, "farms/$farmId/members")
                }
                throw error
            }

    suspend fun createFarmWorkspace(
        name: String,
        location: String,
        ownerEmail: String,
        ownerDisplayName: String
    ): Result<String> {
        val uid = requireUserId()
        val cleanName = name.trim()
        val cleanLocation = location.trim()
        require(cleanName.length in 2..80) { "Farm name must be 2 to 80 characters." }
        require(cleanLocation.length <= 120) { "Location must be 120 characters or fewer." }
        val farmRef = db.collection("farms").document()
        val farmId = farmRef.id
        return try {
            val safeName = ownerDisplayName.trim().ifBlank { ownerEmail.substringBefore("@") }.take(80)
            val safeEmail = ownerEmail.trim().lowercase().take(160)
            val batch = db.batch()
            batch.set(
                farmRef,
                mapOf(
                    "name" to cleanName,
                    "location" to cleanLocation,
                    "currency" to "KES",
                    "ownerUid" to uid,
                    "memberUids" to listOf(uid),
                    "managerDirectExpenseLimitKes" to 25_000.0,
                    "managerMaxDiscountPercent" to 25.0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                farmRef.collection("members").document(uid),
                mapOf(
                    "farmId" to farmId,
                    "uid" to uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "role" to StaffRole.OWNER.wire,
                    "active" to true,
                    "memberUids" to listOf(uid),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "activeFarmId" to farmId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(farmId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "farms/$farmId")
            Result.failure(e)
        }
    }

    suspend fun switchActiveFarm(farmId: String): Result<Unit> {
        val uid = requireUserId()
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "activeFarmId" to farmId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun inviteStaffMember(
        farm: Farm,
        invitedEmail: String,
        invitedName: String?,
        role: StaffRole,
        actor: FarmMember
    ): Result<Unit> {
        val uid = requireUserId()
        check(actor.uid == uid && actor.active) { "Active staff session required." }
        val emailLower = invitedEmail.trim().lowercase()
        require(emailLower.contains("@") && emailLower.length in 3..160) { "Enter a valid staff Google email." }
        require(role != StaffRole.OWNER) { "Invites cannot grant Owner role." }
        val inviteRef = db.collection("farmInvites").document()
        val auditRef = db.collection("farms").document(farm.id).collection("auditLogs").document()
        return try {
            val cleanInvitedName = invitedName?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
            val inviteMap = mutableMapOf<String, Any>(
                "farmId" to farm.id,
                "farmName" to farm.name,
                "farmOwnerUid" to farm.ownerUid,
                "invitedEmail" to emailLower,
                "role" to role.wire,
                "status" to "pending",
                "invitedByUid" to uid,
                "invitedByName" to actor.displayName.trim().ifBlank { "Farm Admin" }.take(80),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            cleanInvitedName?.let { inviteMap["invitedName"] = it }

            val batch = db.batch()
            batch.set(inviteRef, inviteMap)
            batch.set(
                auditRef,
                mapOf(
                    "farmId" to farm.id,
                    "actorUid" to uid,
                    "actorName" to actor.displayName.trim().ifBlank { "Farm Admin" }.take(80),
                    "actorRole" to actor.role,
                    "department" to Department.GENERAL_FARM.wire,
                    "action" to "STAFF_PREREGISTERED",
                    "entityType" to "FarmInvite",
                    "entityId" to inviteRef.id,
                    "summary" to "Pre-registered ${cleanInvitedName ?: emailLower} ($emailLower) as ${role.label}",
                    "memberUids" to farm.memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, inviteRef.path)
            Result.failure(e)
        }
    }

    suspend fun revokeInvite(inviteId: String): Result<Unit> {
        requireUserId()
        val ref = db.collection("farmInvites").document(inviteId)
        return try {
            ref.update(
                mapOf(
                    "status" to "revoked",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun acceptInvite(
        invite: FarmInvite,
        userEmail: String,
        userDisplayName: String
    ): Result<Unit> {
        val uid = requireUserId()
        val farmRef = db.collection("farms").document(invite.farmId)
        val inviteRef = db.collection("farmInvites").document(invite.id)
        return try {
            val farmSnap = farmRef.get().await()
            val existingMembers = (farmSnap.get("memberUids") as? List<*>)
                ?.filterIsInstance<String>()
                ?: emptyList()
            val updatedMemberUids = (existingMembers + uid).distinct()
            val safeName = userDisplayName.trim()
                .ifBlank { invite.invitedName?.trim().orEmpty() }
                .ifBlank { userEmail.substringBefore("@") }
                .take(80)

            val batch = db.batch()
            batch.update(
                inviteRef,
                mapOf(
                    "status" to "accepted",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                farmRef.collection("members").document(uid),
                mapOf(
                    "farmId" to invite.farmId,
                    "uid" to uid,
                    "email" to userEmail.trim().lowercase(),
                    "displayName" to safeName,
                    "role" to invite.role,
                    "active" to true,
                    "inviteId" to invite.id,
                    "memberUids" to updatedMemberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                farmRef,
                mapOf(
                    "memberUids" to updatedMemberUids,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "activeFarmId" to invite.farmId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "farms/${invite.farmId}/members/$uid")
            Result.failure(e)
        }
    }

    suspend fun syncMemberUidsAcrossFarm(farmId: String, memberUids: List<String>): Result<Unit> {
        val uid = requireUserId()
        return try {
            val collections = listOf(
                "members", "flocks", "poultryLogs", "plots", "seasons", "crops",
                "cropActivities", "inventoryItems", "stockMovements", "stockTransfers",
                "customers", "suppliers", "sales", "purchases", "ledgerEntries",
                "approvals", "tasks", "auditLogs"
            )
            val farmRef = db.collection("farms").document(farmId)
            var batch = db.batch()
            var ops = 0
            suspend fun commitIfNeeded() {
                if (ops >= 400) {
                    batch.commit().await()
                    batch = db.batch()
                    ops = 0
                }
            }
            for (col in collections) {
                val docs = farmRef.collection(col)
                    .whereArrayContains("memberUids", uid)
                    .get()
                    .await()
                for (doc in docs.documents) {
                    val payload = if (col == "auditLogs") {
                        mapOf("memberUids" to memberUids)
                    } else {
                        mapOf(
                            "memberUids" to memberUids,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    }
                    batch.update(doc.reference, payload)
                    ops++
                    commitIfNeeded()
                }
            }
            if (ops > 0) batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "farms/$farmId")
            Result.failure(e)
        }
    }

    suspend fun updateStaffMember(
        farmId: String,
        targetUid: String,
        newRole: StaffRole,
        active: Boolean,
        actor: FarmMember,
        memberUids: List<String>
    ): Result<Unit> {
        val uid = requireUserId()
        require(targetUid != uid) { "Cannot modify your own role or activation state." }
        require(newRole != StaffRole.OWNER) { "Cannot assign Owner role via member update." }
        val memberRef = db.collection("farms").document(farmId).collection("members").document(targetUid)
        val auditRef = db.collection("farms").document(farmId).collection("auditLogs").document()
        return try {
            val batch = db.batch()
            batch.update(
                memberRef,
                mapOf(
                    "role" to newRole.wire,
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                auditRef,
                mapOf(
                    "farmId" to farmId,
                    "actorUid" to uid,
                    "actorName" to actor.displayName,
                    "actorRole" to actor.role,
                    "department" to "general_farm",
                    "action" to "STAFF_ROLE_UPDATED",
                    "entityType" to "FarmMember",
                    "entityId" to targetUid,
                    "summary" to "Updated staff role to ${newRole.label} (active=$active)",
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, memberRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateManagerPolicyLimits(
        farm: Farm,
        actor: FarmMember,
        directExpenseLimitKes: Double,
        maxDiscountPercent: Double
    ): Result<Unit> {
        val uid = requireUserId()
        check(farm.ownerUid == uid && actor.uid == uid && actor.active) {
            "Only the Farm Owner can update Farm Manager limits."
        }
        require(directExpenseLimitKes in 0.0..10_000_000.0) {
            "Direct expense limit must be between KES 0 and KES 10,000,000."
        }
        require(maxDiscountPercent in 0.0..100.0) {
            "POS discount limit must be between 0% and 100%."
        }
        val farmRef = db.collection("farms").document(farm.id)
        val auditRef = farmRef.collection("auditLogs").document()
        val cleanExpense = BusinessCalculations.roundCurrency(directExpenseLimitKes)
        val cleanDiscount = BusinessCalculations.roundCurrency(maxDiscountPercent)
        return try {
            val batch = db.batch()
            batch.update(
                farmRef,
                mapOf(
                    "managerDirectExpenseLimitKes" to cleanExpense,
                    "managerMaxDiscountPercent" to cleanDiscount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                auditRef,
                mapOf(
                    "farmId" to farm.id,
                    "actorUid" to uid,
                    "actorName" to actor.displayName.trim().ifBlank { "Owner" }.take(80),
                    "actorRole" to actor.role,
                    "department" to Department.GENERAL_FARM.wire,
                    "action" to "MANAGER_LIMITS_UPDATED",
                    "entityType" to "Farm",
                    "entityId" to farm.id,
                    "summary" to "Updated Manager limits: Direct Expense KES $cleanExpense, Max POS Discount $cleanDiscount%",
                    "memberUids" to farm.memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, farmRef.path)
            Result.failure(e)
        }
    }
}
