package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Approval
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import kotlinx.coroutines.launch
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.firebase.CommerceFinanceRepository
import com.example.data.firebase.FarmSnapshotRepository
import com.example.data.firebase.ProductionRepository
import com.example.data.firebase.WorkspaceRepository
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.signOut
import com.example.domain.logic.RoleCapabilities
import com.example.domain.logic.RolePolicy
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.screens.ApprovalsTasksScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FarmOpsScreen
import com.example.ui.screens.FinanceContactsScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.PosShopScreen
import com.example.ui.screens.ReportsAuditTeamScreen
import com.example.ui.screens.WorkspaceSetupScreen
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.viewmodel.FarmDataUiState
import com.example.ui.viewmodel.FarmDataViewModel
import com.example.ui.viewmodel.FarmOperationalSnapshot
import com.example.ui.viewmodel.WorkspaceState
import com.example.ui.viewmodel.WorkspaceViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class TopSection(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Default.Dashboard),
    POS("POS Shop", Icons.Default.PointOfSale),
    FARM_OPS("Farm Ops", Icons.Default.Agriculture),
    INVENTORY("Inventory", Icons.Default.Inventory2),
    MORE("More", Icons.Default.Menu)
}

private enum class MoreSubRoute {
    HUB,
    FINANCE_CONTACTS,
    APPROVALS_TASKS,
    REPORTS_AUDIT_TEAM
}

@Composable
fun MamaFarmRootApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val db = remember(context) {
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
        return
    }

    val userEmail = user.email.orEmpty()
    val userDisplayName = user.displayName.orEmpty().ifBlank { userEmail.substringBefore("@").ifBlank { "Staff" } }

    key(user.uid) {
        val workspaceRepo = remember(db) { WorkspaceRepository(db) }
        val workspaceVm: WorkspaceViewModel = viewModel(
            key = "ws_${user.uid}",
            factory = viewModelFactory {
                initializer {
                    WorkspaceViewModel(
                        workspaceRepo = workspaceRepo,
                        currentUserId = user.uid,
                        userEmail = userEmail,
                        userDisplayName = userDisplayName
                    )
                }
            }
        )

        val workspaceState by workspaceVm.state.collectAsStateWithLifecycle()
        val isWsBusy by workspaceVm.isBusy.collectAsStateWithLifecycle()
        val wsMessage by workspaceVm.actionMessage.collectAsStateWithLifecycle()

        when (val ws = workspaceState) {
            is WorkspaceState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is WorkspaceState.Error -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    EmptyStateCard(
                        icon = Icons.Default.Group,
                        title = "Workspace Error",
                        description = ws.message,
                        actionLabel = "Sign Out",
                        onAction = { signOut(credentialManager, scope) }
                    )
                }
            }
            is WorkspaceState.Ready -> {
                val activeFarm = ws.activeFarm
                val currentMember = ws.currentMember
                if (activeFarm == null || currentMember == null) {
                    WorkspaceSetupScreen(
                        userEmail = userEmail,
                        userDisplayName = userDisplayName,
                        incomingInvites = ws.incomingInvites,
                        isBusy = isWsBusy,
                        actionMessage = wsMessage,
                        onCreateFarm = { name, loc -> workspaceVm.createFarm(name, loc) },
                        onAcceptInvite = { invite -> workspaceVm.acceptInvite(invite) },
                        onSignOut = { signOut(credentialManager, scope) }
                    )
                } else if (!currentMember.active) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .testTag("account_disabled_card"),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyStateCard(
                            icon = Icons.Default.Group,
                            title = "Staff Access Disabled",
                            description = "Access for ${currentMember.email} (${currentMember.staffRole().label}) in ${activeFarm.name} has been paused by the Owner.",
                            actionLabel = "Sign Out",
                            onAction = { signOut(credentialManager, scope) }
                        )
                    }
                } else {
                    key(user.uid, activeFarm.id, currentMember.role) {
                        val snapshotRepo = remember(db) { FarmSnapshotRepository(db) }
                        val productionRepo = remember(db) { ProductionRepository(db) }
                        val commerceRepo = remember(db) { CommerceFinanceRepository(db) }
                        val farmDataVm: FarmDataViewModel = viewModel(
                            key = "farm_${user.uid}_${activeFarm.id}_${currentMember.role}",
                            factory = viewModelFactory {
                                initializer {
                                    FarmDataViewModel(
                                        snapshotRepo = snapshotRepo,
                                        productionRepo = productionRepo,
                                        commerceRepo = commerceRepo,
                                        farmId = activeFarm.id,
                                        currentUserId = user.uid,
                                        staffRole = currentMember.staffRole()
                                    )
                                }
                            }
                        )
                        MamaFarmShell(
                            ws = ws,
                            farm = activeFarm,
                            member = currentMember,
                            isWsBusy = isWsBusy,
                            wsMessage = wsMessage,
                            workspaceVm = workspaceVm,
                            farmDataVm = farmDataVm,
                            onSignOut = { signOut(credentialManager, scope) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MamaFarmShell(
    ws: WorkspaceState.Ready,
    farm: Farm,
    member: FarmMember,
    isWsBusy: Boolean,
    wsMessage: String?,
    workspaceVm: WorkspaceViewModel,
    farmDataVm: FarmDataViewModel,
    onSignOut: () -> Unit
) {
    val capabilities = remember(
        member.role,
        farm.managerDirectExpenseLimitKes,
        farm.managerMaxDiscountPercent
    ) {
        RolePolicy.capabilitiesFor(member.staffRole(), farm)
    }
    val farmUiState by farmDataVm.uiState.collectAsStateWithLifecycle()
    val cartQuantities by farmDataVm.cartQuantities.collectAsStateWithLifecycle()
    val selectedReceipt by farmDataVm.selectedSaleReceipt.collectAsStateWithLifecycle()
    val isSubmitting by farmDataVm.isSubmitting.collectAsStateWithLifecycle()
    val feedbackMsg by farmDataVm.feedbackMessage.collectAsStateWithLifecycle()
    val shellScope = rememberCoroutineScope()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedbackMsg) {
        feedbackMsg?.let {
            snackbarHostState.showSnackbar(it)
            farmDataVm.clearFeedback()
        }
    }
    LaunchedEffect(wsMessage) {
        wsMessage?.let {
            snackbarHostState.showSnackbar(it)
            workspaceVm.clearMessage()
        }
    }

    var currentSection by remember { mutableStateOf(TopSection.OVERVIEW) }
    var farmOpsInitialTab by remember { mutableIntStateOf(0) }
    var moreSubRoute by remember { mutableStateOf(MoreSubRoute.HUB) }
    var financeInitialTab by remember { mutableIntStateOf(0) }
    var govInitialTab by remember { mutableIntStateOf(0) }
    var adminInitialTab by remember { mutableIntStateOf(0) }

    BackHandler(enabled = currentSection != TopSection.OVERVIEW || moreSubRoute != MoreSubRoute.HUB) {
        if (currentSection == TopSection.MORE && moreSubRoute != MoreSubRoute.HUB) {
            moreSubRoute = MoreSubRoute.HUB
        } else {
            currentSection = TopSection.OVERVIEW
            moreSubRoute = MoreSubRoute.HUB
        }
    }

    val snapshot: FarmOperationalSnapshot? = (farmUiState as? FarmDataUiState.Success)?.data
    val pendingBadge = (snapshot?.pendingApprovalsCount ?: 0) + (snapshot?.overdueTasksCount ?: 0)

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    if (currentSection == TopSection.MORE && moreSubRoute != MoreSubRoute.HUB) {
                        IconButton(onClick = { moreSubRoute = MoreSubRoute.HUB }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to More menu")
                        }
                    }
                },
                title = {
                    Column {
                        Text(
                            text = when {
                                currentSection == TopSection.MORE && moreSubRoute == MoreSubRoute.FINANCE_CONTACTS -> "Finance & Contacts"
                                currentSection == TopSection.MORE && moreSubRoute == MoreSubRoute.APPROVALS_TASKS -> "Approvals & Tasks"
                                currentSection == TopSection.MORE && moreSubRoute == MoreSubRoute.REPORTS_AUDIT_TEAM -> "Reports, Audit & Team"
                                else -> currentSection.label
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${farm.name} • ${member.staffRole().label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (pendingBadge > 0) {
                        IconButton(
                            onClick = {
                                currentSection = TopSection.MORE
                                govInitialTab = 0
                                moreSubRoute = MoreSubRoute.APPROVALS_TASKS
                            }
                        ) {
                            BadgedBox(badge = { Badge { Text("$pendingBadge") } }) {
                                Icon(Icons.Default.Approval, contentDescription = "Pending approvals and tasks")
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            BoxWithConstraints {
                if (maxWidth < 680.dp) {
                    NavigationBar {
                        TopSection.entries.forEach { section ->
                            val badgeCount = when (section) {
                                TopSection.POS -> cartQuantities.size
                                TopSection.INVENTORY -> snapshot?.lowStockItems?.size ?: 0
                                TopSection.MORE -> pendingBadge
                                else -> 0
                            }
                            NavigationBarItem(
                                selected = currentSection == section,
                                onClick = {
                                    currentSection = section
                                    if (section == TopSection.MORE) moreSubRoute = MoreSubRoute.HUB
                                },
                                icon = {
                                    if (badgeCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$badgeCount") } }) {
                                            Icon(section.icon, contentDescription = section.label)
                                        }
                                    } else {
                                        Icon(section.icon, contentDescription = section.label)
                                    }
                                },
                                label = { Text(section.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${section.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val useRail = maxWidth >= 680.dp
            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail) {
                    NavigationRail {
                        Spacer(Modifier.height(8.dp))
                        TopSection.entries.forEach { section ->
                            NavigationRailItem(
                                selected = currentSection == section,
                                onClick = {
                                    currentSection = section
                                    if (section == TopSection.MORE) moreSubRoute = MoreSubRoute.HUB
                                },
                                icon = { Icon(section.icon, contentDescription = section.label) },
                                label = { Text(section.label) },
                                modifier = Modifier.testTag("rail_${section.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (val ui = farmUiState) {
                        is FarmDataUiState.Loading -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        is FarmDataUiState.Error -> {
                            Box(modifier = Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                                EmptyStateCard(
                                    icon = Icons.Default.Agriculture,
                                    title = "Sync Error",
                                    description = ui.message
                                )
                            }
                        }
                        is FarmDataUiState.Success -> {
                            val data = ui.data
                            when (currentSection) {
                                TopSection.OVERVIEW -> DashboardScreen(
                                    farm = farm,
                                    member = member,
                                    capabilities = capabilities,
                                    snapshot = data,
                                    onNavigateToPos = { currentSection = TopSection.POS },
                                    onNavigateToPoultry = {
                                        farmOpsInitialTab = 0
                                        currentSection = TopSection.FARM_OPS
                                    },
                                    onNavigateToCrops = {
                                        farmOpsInitialTab = 1
                                        currentSection = TopSection.FARM_OPS
                                    },
                                    onNavigateToInventory = { currentSection = TopSection.INVENTORY },
                                    onNavigateToApprovals = {
                                        currentSection = TopSection.MORE
                                        govInitialTab = 0
                                        moreSubRoute = MoreSubRoute.APPROVALS_TASKS
                                    },
                                    onNavigateToTasks = {
                                        currentSection = TopSection.MORE
                                        govInitialTab = 1
                                        moreSubRoute = MoreSubRoute.APPROVALS_TASKS
                                    },
                                    onNavigateToFinance = {
                                        currentSection = TopSection.MORE
                                        financeInitialTab = 0
                                        moreSubRoute = MoreSubRoute.FINANCE_CONTACTS
                                    }
                                )
                                TopSection.POS -> PosShopScreen(
                                    farm = farm,
                                    member = member,
                                    capabilities = capabilities,
                                    snapshot = data,
                                    cartQuantities = cartQuantities,
                                    selectedReceipt = selectedReceipt,
                                    isSubmitting = isSubmitting,
                                    viewModel = farmDataVm,
                                    onNavigateToInventory = { currentSection = TopSection.INVENTORY }
                                )
                                TopSection.FARM_OPS -> FarmOpsScreen(
                                    farm = farm,
                                    member = member,
                                    capabilities = capabilities,
                                    snapshot = data,
                                    initialTab = farmOpsInitialTab,
                                    isSubmitting = isSubmitting,
                                    viewModel = farmDataVm
                                )
                                TopSection.INVENTORY -> InventoryScreen(
                                    farm = farm,
                                    member = member,
                                    capabilities = capabilities,
                                    snapshot = data,
                                    isSubmitting = isSubmitting,
                                    viewModel = farmDataVm
                                )
                                TopSection.MORE -> when (moreSubRoute) {
                                    MoreSubRoute.HUB -> MoreHubScreen(
                                        capabilities = capabilities,
                                        snapshot = data,
                                        onOpenFinance = { tab ->
                                            financeInitialTab = tab
                                            moreSubRoute = MoreSubRoute.FINANCE_CONTACTS
                                        },
                                        onOpenApprovalsTasks = { tab ->
                                            govInitialTab = tab
                                            moreSubRoute = MoreSubRoute.APPROVALS_TASKS
                                        },
                                        onOpenReportsAdmin = { tab ->
                                            adminInitialTab = tab
                                            moreSubRoute = MoreSubRoute.REPORTS_AUDIT_TEAM
                                        }
                                    )
                                    MoreSubRoute.FINANCE_CONTACTS -> FinanceContactsScreen(
                                        farm = farm,
                                        member = member,
                                        capabilities = capabilities,
                                        snapshot = data,
                                        initialTab = financeInitialTab,
                                        isSubmitting = isSubmitting,
                                        viewModel = farmDataVm
                                    )
                                    MoreSubRoute.APPROVALS_TASKS -> ApprovalsTasksScreen(
                                        farm = farm,
                                        member = member,
                                        members = ws.members,
                                        capabilities = capabilities,
                                        snapshot = data,
                                        initialTab = govInitialTab,
                                        isSubmitting = isSubmitting,
                                        viewModel = farmDataVm
                                    )
                                    MoreSubRoute.REPORTS_AUDIT_TEAM -> ReportsAuditTeamScreen(
                                        farm = farm,
                                        farms = ws.farms,
                                        member = member,
                                        members = ws.members,
                                        farmInvites = ws.farmInvites,
                                        incomingInvites = ws.incomingInvites,
                                        capabilities = capabilities,
                                        snapshot = data,
                                        initialTab = adminInitialTab,
                                        isWorkspaceBusy = isWsBusy,
                                        workspaceViewModel = workspaceVm,
                                        onExportMessage = { msg ->
                                            shellScope.launch { snackbarHostState.showSnackbar(msg) }
                                        },
                                        onSignOut = onSignOut
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreHubScreen(
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    onOpenFinance: (Int) -> Unit,
    onOpenApprovalsTasks: (Int) -> Unit,
    onOpenReportsAdmin: (Int) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Finance, Governance & Team",
                subtitle = "Select a department module"
            )
        }
        item {
            HubNavCard(
                title = "Accounting, Purchases & Contacts",
                subtitle = "Cashbook wallets, P&L, supply purchases, customer receivables & supplier payables",
                icon = Icons.Default.AccountBalanceWallet,
                badge = if (capabilities.canViewFinancials) null else "Contacts",
                badgeColor = EmeraldPrimary,
                testTag = "hub_finance_card",
                onClick = { onOpenFinance(0) }
            )
        }
        item {
            HubNavCard(
                title = "Approval Workflows",
                subtitle = "Review pending expenses, stock adjustments & wholesale retail discounts",
                icon = Icons.Default.Approval,
                badge = if (snapshot.pendingApprovalsCount > 0) "${snapshot.pendingApprovalsCount} pending" else null,
                badgeColor = AmberWarning,
                testTag = "hub_approvals_card",
                onClick = { onOpenApprovalsTasks(0) }
            )
        }
        item {
            HubNavCard(
                title = "Tasks, Calendar & Reminders",
                subtitle = "Operational assignments, due dates, priority queues & device reminders",
                icon = Icons.Default.TaskAlt,
                badge = if (snapshot.overdueTasksCount > 0) "${snapshot.overdueTasksCount} overdue" else null,
                badgeColor = CobaltAccent,
                testTag = "hub_tasks_card",
                onClick = { onOpenApprovalsTasks(1) }
            )
        }
        item {
            HubNavCard(
                title = "Reports, Exports & Audit Trail",
                subtitle = "Generate CSV/PDF reports & inspect the immutable activity ledger",
                icon = Icons.Default.Assessment,
                badge = null,
                badgeColor = CobaltAccent,
                testTag = "hub_reports_card",
                onClick = { onOpenReportsAdmin(0) }
            )
        }
        item {
            HubNavCard(
                title = "Team, Roles & Workspaces",
                subtitle = "Invite staff by Google email, assign roles, switch workspaces or sign out",
                icon = Icons.Default.Group,
                badge = null,
                badgeColor = EmeraldPrimary,
                testTag = "hub_team_card",
                onClick = { onOpenReportsAdmin(2) }
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HubNavCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badge: String?,
    badgeColor: androidx.compose.ui.graphics.Color,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (badge != null) {
                StatusPill(badge.uppercase(), badgeColor)
            }
        }
    }
}
