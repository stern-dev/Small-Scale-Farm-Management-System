package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.WorkspaceRepository
import com.example.data.firebase.unwrapFirestoreFailure
import com.example.domain.model.Farm
import com.example.domain.model.FarmInvite
import com.example.domain.model.FarmMember
import com.example.domain.model.StaffRole
import com.example.domain.model.UserProfile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface WorkspaceState {
    data object Loading : WorkspaceState
    data class Ready(
        val profile: UserProfile?,
        val farms: List<Farm>,
        val activeFarm: Farm?,
        val members: List<FarmMember>,
        val currentMember: FarmMember?,
        val incomingInvites: List<FarmInvite>,
        val farmInvites: List<FarmInvite>
    ) : WorkspaceState
    data class Error(val message: String) : WorkspaceState
}

@OptIn(ExperimentalCoroutinesApi::class)
class WorkspaceViewModel(
    private val workspaceRepo: WorkspaceRepository,
    private val currentUserId: String,
    private val userEmail: String,
    private val userDisplayName: String
) : ViewModel() {

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val autoClaimedInviteIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            workspaceRepo.ensureUserProfile(currentUserId, userEmail, userDisplayName)
        }
    }

    val state: StateFlow<WorkspaceState> = combine(
        workspaceRepo.observeUserProfile(currentUserId),
        workspaceRepo.observeMyFarms(currentUserId),
        workspaceRepo.observeIncomingInvites(userEmail)
    ) { profile, farms, incomingInvites ->
        Triple(profile, farms, incomingInvites)
    }.flatMapLatest { (profile, farms, incomingInvites) ->
        if (profile != null && farms.isEmpty() && incomingInvites.size == 1) {
            val singleInvite = incomingInvites.first()
            if (autoClaimedInviteIds.add(singleInvite.id)) {
                viewModelScope.launch {
                    acceptInvite(singleInvite, autoOnboarded = true)
                }
            }
        }
        val activeFarm = farms.firstOrNull { it.id == profile?.activeFarmId } ?: farms.firstOrNull()
        if (activeFarm == null) {
            flowOf(
                WorkspaceState.Ready(
                    profile = profile,
                    farms = farms,
                    activeFarm = null,
                    members = emptyList(),
                    currentMember = null,
                    incomingInvites = incomingInvites,
                    farmInvites = emptyList()
                ) as WorkspaceState
            )
        } else {
            val invitesFlow = if (activeFarm.ownerUid == currentUserId) {
                workspaceRepo.observeFarmInvites(activeFarm.ownerUid, activeFarm.id)
            } else {
                workspaceRepo.observeInvitesCreatedBy(currentUserId, activeFarm.id)
            }
            combine(
                workspaceRepo.observeFarmMembers(activeFarm.id, currentUserId),
                invitesFlow
            ) { members, farmInvites ->
                val me = members.firstOrNull { it.uid == currentUserId }
                WorkspaceState.Ready(
                    profile = profile,
                    farms = farms,
                    activeFarm = activeFarm,
                    members = members,
                    currentMember = me,
                    incomingInvites = incomingInvites,
                    farmInvites = farmInvites
                ) as WorkspaceState
            }
        }
    }.catch { error ->
        val root = unwrapFirestoreFailure(error)
        emit(WorkspaceState.Error(root.message ?: "Failed to load workspace"))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = WorkspaceState.Loading
    )

    fun clearMessage() {
        _actionMessage.value = null
    }

    fun createFarm(name: String, location: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = workspaceRepo.createFarmWorkspace(name, location, userEmail, userDisplayName)
            _isBusy.value = false
            _actionMessage.value = res.fold(
                onSuccess = { "Created farm workspace '$name'." },
                onFailure = { it.localizedMessage ?: "Failed to create farm workspace." }
            )
        }
    }

    fun switchFarm(farmId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = workspaceRepo.switchActiveFarm(farmId)
            _isBusy.value = false
            res.onFailure { _actionMessage.value = it.localizedMessage ?: "Failed to switch farm." }
        }
    }

    fun acceptInvite(invite: FarmInvite, autoOnboarded: Boolean = false) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = workspaceRepo.acceptInvite(invite, userEmail, userDisplayName)
            _isBusy.value = false
            val roleLabel = StaffRole.fromWire(invite.role).label
            _actionMessage.value = res.fold(
                onSuccess = {
                    if (autoOnboarded) {
                        "Welcome! Pre-registered access linked to ${invite.farmName} as $roleLabel."
                    } else {
                        "Joined ${invite.farmName} as $roleLabel."
                    }
                },
                onFailure = { it.localizedMessage ?: "Failed to accept invite." }
            )
        }
    }

    fun inviteStaff(
        farm: Farm,
        email: String,
        invitedName: String,
        role: StaffRole,
        actor: FarmMember
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = workspaceRepo.inviteStaffMember(farm, email, invitedName, role, actor)
            _isBusy.value = false
            _actionMessage.value = res.fold(
                onSuccess = {
                    val label = invitedName.trim().ifBlank { email.trim() }
                    "Pre-registered $label as ${role.label}."
                },
                onFailure = { it.localizedMessage ?: "Failed to pre-register staff member." }
            )
        }
    }

    fun revokeInvite(inviteId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = workspaceRepo.revokeInvite(inviteId)
            _isBusy.value = false
            _actionMessage.value = res.fold(
                onSuccess = { "Invitation revoked." },
                onFailure = { it.localizedMessage ?: "Failed to revoke invite." }
            )
        }
    }

    fun syncTeamAccess(farm: Farm) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = workspaceRepo.syncMemberUidsAcrossFarm(farm.id, farm.memberUids)
            _isBusy.value = false
            _actionMessage.value = res.fold(
                onSuccess = { "Synced workspace records to all active staff." },
                onFailure = { it.localizedMessage ?: "Failed to sync team access." }
            )
        }
    }

    fun updateMemberRole(
        farm: Farm,
        targetMember: FarmMember,
        newRole: StaffRole,
        active: Boolean,
        actor: FarmMember
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = workspaceRepo.updateStaffMember(
                farmId = farm.id,
                targetUid = targetMember.uid,
                newRole = newRole,
                active = active,
                actor = actor,
                memberUids = farm.memberUids
            )
            _isBusy.value = false
            _actionMessage.value = res.fold(
                onSuccess = { "Updated ${targetMember.displayName} to ${newRole.label}." },
                onFailure = { it.localizedMessage ?: "Failed to update staff member." }
            )
        }
    }

    fun updateManagerPolicyLimits(
        farm: Farm,
        actor: FarmMember,
        directExpenseLimitKes: Double,
        maxDiscountPercent: Double
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = workspaceRepo.updateManagerPolicyLimits(
                farm = farm,
                actor = actor,
                directExpenseLimitKes = directExpenseLimitKes,
                maxDiscountPercent = maxDiscountPercent
            )
            _isBusy.value = false
            _actionMessage.value = res.fold(
                onSuccess = { "Updated Farm Manager policy limits." },
                onFailure = { it.localizedMessage ?: "Failed to update Manager limits." }
            )
        }
    }
}
