package com.example.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Approval
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.data.firebase.CommerceFinanceRepository
import com.example.data.firebase.FarmSnapshotRepository
import com.example.data.firebase.ProductionRepository
import com.example.data.firebase.WorkspaceRepository
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.signOut
import com.example.domain.logic.NavigationPolicy
import com.example.domain.logic.RoleCapabilities
import com.example.domain.logic.RolePolicy
import com.example.domain.logic.RootSessionRoute
import com.example.domain.logic.ShellRoutes
import com.example.domain.logic.TopSection
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.ui.components.EmptyStateCard
import com.example.ui.navigation.AccountWorkspaceMenu
import com.example.ui.navigation.MoreHubScreen
import com.example.ui.screens.ActivityLogScreen
import com.example.ui.screens.ApprovalsTasksScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FarmOpsScreen
import com.example.ui.screens.FinanceContactsScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.PosShopScreen
import com.example.ui.screens.ReportsAuditTeamScreen
import com.example.ui.screens.WorkspaceSetupScreen
import com.example.ui.viewmodel.FarmDataUiState
import com.example.ui.viewmodel.FarmDataViewModel
import com.example.ui.viewmodel.FarmOperationalSnapshot
import com.example.ui.viewmodel.WorkspaceState
import com.example.ui.viewmodel.WorkspaceViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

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
    val userEmail = user?.email.orEmpty()
    val userDisplayName = user?.displayName.orEmpty().ifBlank {
        userEmail.substringBefore("@").ifBlank { "Staff" }
    }

    val workspaceVm: WorkspaceViewModel? = user?.let { signedInUser ->
        key(signedInUser.uid) {
            val workspaceRepo = remember(db) { WorkspaceRepository(db) }
            viewModel(
                key = "ws_${signedInUser.uid}",
                factory = viewModelFactory {
                    initializer {
                        WorkspaceViewModel(
                            workspaceRepo = workspaceRepo,
                            currentUserId = signedInUser.uid,
                            userEmail = userEmail,
                            userDisplayName = userDisplayName
                        )
                    }
                }
            )
        }
    }

    val workspaceState: WorkspaceState = workspaceVm?.state?.collectAsStateWithLifecycle()?.value
        ?: WorkspaceState.Loading
    val isWsBusy = workspaceVm?.isBusy?.collectAsStateWithLifecycle()?.value ?: false
    val wsMessage = workspaceVm?.actionMessage?.collectAsStateWithLifecycle()?.value

    val targetRootRoute = NavigationPolicy.resolveRootSessionRoute(
        isSignedIn = user != null,
        workspaceState = workspaceState
    )
    val rootNavController = rememberNavController()
    val initialRootRoute = remember { targetRootRoute.route }

    LaunchedEffect(targetRootRoute) {
        val currentRoute = rootNavController.currentBackStackEntry?.destination?.route
        if (currentRoute != targetRootRoute.route) {
            rootNavController.navigate(targetRootRoute.route) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = rootNavController,
        startDestination = initialRootRoute,
        enterTransition = { fadeIn(animationSpec = tween(220)) },
        exitTransition = { fadeOut(animationSpec = tween(180)) }
    ) {
        composable(RootSessionRoute.AUTH.route) {
            AuthScreen(onAuthSuccess = {})
        }

        composable(RootSessionRoute.LOADING.route) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.testTag("root_loading_indicator"))
            }
        }

        composable(RootSessionRoute.ERROR.route) {
            val errMsg = (workspaceState as? WorkspaceState.Error)?.message
                ?: "Unable to load your farm workspace."
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateCard(
                    icon = Icons.Default.Group,
                    title = "Workspace Error",
                    description = errMsg,
                    actionLabel = "Sign Out",
                    onAction = { signOut(credentialManager, scope) }
                )
            }
        }

        composable(RootSessionRoute.WORKSPACE_SETUP.route) {
            val readyWs = workspaceState as? WorkspaceState.Ready
            val vm = workspaceVm
            if (readyWs == null || vm == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                WorkspaceSetupScreen(
                    userEmail = userEmail,
                    userDisplayName = userDisplayName,
                    incomingInvites = readyWs.incomingInvites,
                    isBusy = isWsBusy,
                    actionMessage = wsMessage,
                    onCreateFarm = { name, loc -> vm.createFarm(name, loc) },
                    onAcceptInvite = { invite -> vm.acceptInvite(invite) },
                    onSignOut = { signOut(credentialManager, scope) }
                )
            }
        }

        composable(RootSessionRoute.ACCESS_DISABLED.route) {
            val readyWs = workspaceState as? WorkspaceState.Ready
            val activeFarm = readyWs?.activeFarm
            val disabledMember = readyWs?.currentMember
            val vm = workspaceVm
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
                    .testTag("account_disabled_card"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EmptyStateCard(
                        icon = Icons.Default.Group,
                        title = "Staff Access Disabled",
                        description = if (activeFarm != null && disabledMember != null) {
                            "Access for ${disabledMember.email} (${disabledMember.staffRole().label}) in ${activeFarm.name} has been paused by the Owner."
                        } else {
                            "Your workspace access has been paused by the Owner."
                        },
                        actionLabel = "Sign Out",
                        onAction = { signOut(credentialManager, scope) }
                    )
                    val alternateFarms = readyWs?.farms?.filter { it.id != activeFarm?.id }.orEmpty()
                    if (vm != null && alternateFarms.isNotEmpty()) {
                        alternateFarms.forEach { otherFarm ->
                            OutlinedButton(
                                onClick = { vm.switchFarm(otherFarm.id) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Switch to ${otherFarm.name}")
                            }
                        }
                    }
                }
            }
        }

        composable(RootSessionRoute.SHELL.route) {
            val signedInUser = user
            val readyWs = workspaceState as? WorkspaceState.Ready
            val activeFarm = readyWs?.activeFarm
            val activeMember = readyWs?.currentMember
            val vm = workspaceVm
            if (signedInUser == null || readyWs == null || activeFarm == null || activeMember == null || !activeMember.active || vm == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                key(signedInUser.uid, activeFarm.id) {
                    val farmDataVm: FarmDataViewModel = key(signedInUser.uid, activeFarm.id, activeMember.role) {
                        val snapshotRepo = remember(db) { FarmSnapshotRepository(db) }
                        val productionRepo = remember(db) { ProductionRepository(db) }
                        val commerceRepo = remember(db) { CommerceFinanceRepository(db) }
                        viewModel(
                            key = "farm_${signedInUser.uid}_${activeFarm.id}_${activeMember.role}",
                            factory = viewModelFactory {
                                initializer {
                                    FarmDataViewModel(
                                        snapshotRepo = snapshotRepo,
                                        productionRepo = productionRepo,
                                        commerceRepo = commerceRepo,
                                        farmId = activeFarm.id,
                                        currentUserId = signedInUser.uid,
                                        staffRole = activeMember.staffRole()
                                    )
                                }
                            }
                        )
                    }
                    MamaFarmShell(
                        ws = readyWs,
                        farm = activeFarm,
                        member = activeMember,
                        isWsBusy = isWsBusy,
                        wsMessage = wsMessage,
                        workspaceVm = vm,
                        farmDataVm = farmDataVm,
                        onSignOut = { signOut(credentialManager, scope) }
                    )
                }
            }
        }
    }
}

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

    MamaFarmModuleScaffold(
        farm = farm,
        farms = ws.farms,
        member = member,
        capabilities = capabilities,
        farmUiState = farmUiState,
        cartCount = cartQuantities.size,
        snackbarHostState = snackbarHostState,
        onSwitchFarm = { farmId -> workspaceVm.switchFarm(farmId) },
        onSignOut = onSignOut,
        overviewScreen = { snapshot, nav ->
            DashboardScreen(
                farm = farm,
                member = member,
                capabilities = capabilities,
                snapshot = snapshot,
                onNavigateToPos = { nav(ShellRoutes.POS) },
                onNavigateToPoultry = { nav(ShellRoutes.farmOps(0)) },
                onNavigateToCrops = { nav(ShellRoutes.farmOps(1)) },
                onNavigateToInventory = { nav(ShellRoutes.INVENTORY) },
                onNavigateToApprovals = { nav(ShellRoutes.moreApprovals(0)) },
                onNavigateToTasks = { nav(ShellRoutes.moreApprovals(1)) },
                onNavigateToFinance = { nav(ShellRoutes.moreFinance(NavigationPolicy.defaultFinanceTab(capabilities))) }
            )
        },
        posScreen = { snapshot, nav ->
            PosShopScreen(
                farm = farm,
                member = member,
                capabilities = capabilities,
                snapshot = snapshot,
                cartQuantities = cartQuantities,
                selectedReceipt = selectedReceipt,
                isSubmitting = isSubmitting,
                viewModel = farmDataVm,
                onNavigateToInventory = { nav(ShellRoutes.INVENTORY) }
            )
        },
        farmOpsScreen = { snapshot, initialTab ->
            FarmOpsScreen(
                farm = farm,
                member = member,
                capabilities = capabilities,
                snapshot = snapshot,
                initialTab = initialTab,
                isSubmitting = isSubmitting,
                viewModel = farmDataVm
            )
        },
        inventoryScreen = { snapshot ->
            InventoryScreen(
                farm = farm,
                member = member,
                capabilities = capabilities,
                snapshot = snapshot,
                isSubmitting = isSubmitting,
                viewModel = farmDataVm
            )
        },
        financeScreen = { snapshot, initialTab ->
            FinanceContactsScreen(
                farm = farm,
                member = member,
                capabilities = capabilities,
                snapshot = snapshot,
                initialTab = initialTab,
                isSubmitting = isSubmitting,
                viewModel = farmDataVm
            )
        },
        approvalsScreen = { snapshot, initialTab ->
            ApprovalsTasksScreen(
                farm = farm,
                member = member,
                members = ws.members,
                capabilities = capabilities,
                snapshot = snapshot,
                initialTab = initialTab,
                isSubmitting = isSubmitting,
                viewModel = farmDataVm
            )
        },
        adminScreen = { snapshot, initialTab ->
            ReportsAuditTeamScreen(
                farm = farm,
                farms = ws.farms,
                member = member,
                members = ws.members,
                farmInvites = ws.farmInvites,
                incomingInvites = ws.incomingInvites,
                capabilities = capabilities,
                snapshot = snapshot,
                initialTab = initialTab,
                isWorkspaceBusy = isWsBusy,
                workspaceViewModel = workspaceVm,
                onExportMessage = { msg ->
                    shellScope.launch { snackbarHostState.showSnackbar(msg) }
                },
                onSignOut = onSignOut
            )
        },
        activityLogScreen = { snapshot ->
            ActivityLogScreen(
                farm = farm,
                capabilities = capabilities,
                snapshot = snapshot,
                onExportMessage = { msg ->
                    shellScope.launch { snackbarHostState.showSnackbar(msg) }
                }
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MamaFarmModuleScaffold(
    farm: Farm,
    farms: List<Farm>,
    member: FarmMember,
    capabilities: RoleCapabilities,
    farmUiState: FarmDataUiState,
    cartCount: Int,
    snackbarHostState: SnackbarHostState,
    onSwitchFarm: (String) -> Unit,
    onSignOut: () -> Unit,
    overviewScreen: @Composable (FarmOperationalSnapshot, navigateToRoute: (String) -> Unit) -> Unit,
    posScreen: @Composable (FarmOperationalSnapshot, navigateToRoute: (String) -> Unit) -> Unit,
    farmOpsScreen: @Composable (FarmOperationalSnapshot, initialTab: Int) -> Unit,
    inventoryScreen: @Composable (FarmOperationalSnapshot) -> Unit,
    financeScreen: @Composable (FarmOperationalSnapshot, initialTab: Int) -> Unit,
    approvalsScreen: @Composable (FarmOperationalSnapshot, initialTab: Int) -> Unit,
    adminScreen: @Composable (FarmOperationalSnapshot, initialTab: Int) -> Unit,
    activityLogScreen: @Composable (FarmOperationalSnapshot) -> Unit = {}
) {
    val shellNavController = rememberNavController()
    val navBackStackEntry by shellNavController.currentBackStackEntryAsState()
    val currentRoutePattern = navBackStackEntry?.destination?.route
    val currentTabArg = navBackStackEntry?.arguments?.getInt("tab") ?: 0
    val currentSection = NavigationPolicy.sectionForRoute(currentRoutePattern)
    val visibleSections = remember(capabilities) {
        NavigationPolicy.visibleTopSections(capabilities)
    }

    val navigateToRoute: (String) -> Unit = { rawRoute ->
        val tabParam = rawRoute.substringAfter("tab=", "0").toIntOrNull() ?: 0
        if (NavigationPolicy.isShellRouteAllowed(rawRoute, tabParam, capabilities)) {
            shellNavController.navigate(rawRoute) {
                popUpTo(ShellRoutes.OVERVIEW) { saveState = false }
                launchSingleTop = true
            }
        }
    }

    val navigateFromHub: (String) -> Unit = { rawRoute ->
        val tabParam = rawRoute.substringAfter("tab=", "0").toIntOrNull() ?: 0
        if (NavigationPolicy.isShellRouteAllowed(rawRoute, tabParam, capabilities)) {
            shellNavController.navigate(rawRoute) {
                launchSingleTop = true
            }
        }
    }

    val navigateToTopSection: (TopSection) -> Unit = { section ->
        val target = when (section) {
            TopSection.OVERVIEW -> ShellRoutes.OVERVIEW
            TopSection.POS -> ShellRoutes.POS
            TopSection.FARM_OPS -> ShellRoutes.farmOps(0)
            TopSection.INVENTORY -> ShellRoutes.INVENTORY
            TopSection.MORE -> ShellRoutes.MORE_HUB
        }
        navigateToRoute(target)
    }

    LaunchedEffect(capabilities, currentRoutePattern, currentTabArg) {
        if (currentRoutePattern != null &&
            !NavigationPolicy.isShellRouteAllowed(currentRoutePattern, currentTabArg, capabilities)
        ) {
            shellNavController.navigate(ShellRoutes.OVERVIEW) {
                popUpTo(ShellRoutes.OVERVIEW) { inclusive = true }
                launchSingleTop = true
            }
            snackbarHostState.showSnackbar(
                "Role updated to ${member.staffRole().label}. Returned to Overview."
            )
        }
    }

    val snapshot: FarmOperationalSnapshot? = (farmUiState as? FarmDataUiState.Success)?.data
    val pendingBadge = (snapshot?.pendingApprovalsCount ?: 0) + (snapshot?.overdueTasksCount ?: 0)
    val isMoreDetail = currentRoutePattern?.startsWith("more_") == true &&
        currentRoutePattern != ShellRoutes.MORE_HUB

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
                    if (isMoreDetail) {
                        IconButton(
                            onClick = { shellNavController.popBackStack() },
                            modifier = Modifier.testTag("top_back_to_more")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to More menu"
                            )
                        }
                    }
                },
                title = {
                    Column {
                        Text(
                            text = NavigationPolicy.titleForRoute(
                                routePattern = currentRoutePattern,
                                tabArg = currentTabArg,
                                capabilities = capabilities
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${farm.name} • ${member.staffRole().label}",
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
                            onClick = { navigateToRoute(ShellRoutes.moreApprovals(0)) },
                            modifier = Modifier.testTag("top_pending_badge_button")
                        ) {
                            BadgedBox(badge = { Badge { Text("$pendingBadge") } }) {
                                Icon(
                                    imageVector = Icons.Default.Approval,
                                    contentDescription = "Pending approvals and tasks"
                                )
                            }
                        }
                    }
                    AccountWorkspaceMenu(
                        farm = farm,
                        farms = farms,
                        member = member,
                        onSwitchFarm = onSwitchFarm,
                        onOpenTeamWorkspace = { navigateToRoute(ShellRoutes.moreAdmin(2)) },
                        onSignOut = onSignOut
                    )
                }
            )
        },
        bottomBar = {
            BoxWithConstraints {
                if (maxWidth < 680.dp) {
                    NavigationBar {
                        visibleSections.forEach { section ->
                            val badgeCount = when (section) {
                                TopSection.POS -> cartCount
                                TopSection.INVENTORY -> snapshot?.lowStockItems?.size ?: 0
                                TopSection.MORE -> pendingBadge
                                else -> 0
                            }
                            NavigationBarItem(
                                selected = currentSection == section,
                                onClick = { navigateToTopSection(section) },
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
                        visibleSections.forEach { section ->
                            val badgeCount = when (section) {
                                TopSection.POS -> cartCount
                                TopSection.INVENTORY -> snapshot?.lowStockItems?.size ?: 0
                                TopSection.MORE -> pendingBadge
                                else -> 0
                            }
                            NavigationRailItem(
                                selected = currentSection == section,
                                onClick = { navigateToTopSection(section) },
                                icon = {
                                    if (badgeCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$badgeCount") } }) {
                                            Icon(section.icon, contentDescription = section.label)
                                        }
                                    } else {
                                        Icon(section.icon, contentDescription = section.label)
                                    }
                                },
                                label = { Text(section.label) },
                                modifier = Modifier.testTag("rail_${section.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    when (farmUiState) {
                        is FarmDataUiState.Loading -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }

                        is FarmDataUiState.Error -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                EmptyStateCard(
                                    icon = Icons.Default.Agriculture,
                                    title = "Sync Error",
                                    description = farmUiState.message
                                )
                            }
                        }

                        is FarmDataUiState.Success -> {
                            val data = farmUiState.data
                            NavHost(
                                navController = shellNavController,
                                startDestination = ShellRoutes.OVERVIEW,
                                enterTransition = { fadeIn(animationSpec = tween(220)) },
                                exitTransition = { fadeOut(animationSpec = tween(180)) }
                            ) {
                                composable(ShellRoutes.OVERVIEW) {
                                    overviewScreen(data, navigateToRoute)
                                }
                                composable(ShellRoutes.POS) {
                                    posScreen(data, navigateToRoute)
                                }
                                composable(
                                    route = ShellRoutes.FARM_OPS_PATTERN,
                                    arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                                ) { entry ->
                                    val tab = entry.arguments?.getInt("tab") ?: 0
                                    farmOpsScreen(data, tab)
                                }
                                composable(ShellRoutes.INVENTORY) {
                                    inventoryScreen(data)
                                }
                                composable(ShellRoutes.MORE_HUB) {
                                    MoreHubScreen(
                                        capabilities = capabilities,
                                        snapshot = data,
                                        onOpenFinance = { tab -> navigateFromHub(ShellRoutes.moreFinance(tab)) },
                                        onOpenApprovalsTasks = { tab -> navigateFromHub(ShellRoutes.moreApprovals(tab)) },
                                        onOpenReportsAdmin = { tab -> navigateFromHub(ShellRoutes.moreAdmin(tab)) },
                                        onOpenActivityLog = { navigateFromHub(ShellRoutes.MORE_ACTIVITY_LOG) }
                                    )
                                }
                                composable(ShellRoutes.MORE_ACTIVITY_LOG) {
                                    activityLogScreen(data)
                                }
                                composable(
                                    route = ShellRoutes.MORE_FINANCE_PATTERN,
                                    arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                                ) { entry ->
                                    val tab = entry.arguments?.getInt("tab") ?: 0
                                    financeScreen(data, tab)
                                }
                                composable(
                                    route = ShellRoutes.MORE_APPROVALS_PATTERN,
                                    arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                                ) { entry ->
                                    val tab = entry.arguments?.getInt("tab") ?: 0
                                    approvalsScreen(data, tab)
                                }
                                composable(
                                    route = ShellRoutes.MORE_ADMIN_PATTERN,
                                    arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
                                ) { entry ->
                                    val tab = entry.arguments?.getInt("tab") ?: 0
                                    adminScreen(data, tab)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
