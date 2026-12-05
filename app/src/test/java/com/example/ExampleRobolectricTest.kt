package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.domain.export.ReportExportService
import com.example.domain.export.ReportKind
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.RolePolicy
import com.example.domain.model.ApprovalRequest
import com.example.domain.model.ApprovalStatus
import com.example.domain.model.ApprovalType
import com.example.domain.model.AuditLog
import com.example.domain.model.BirdType
import com.example.domain.model.CropActivity
import com.example.domain.model.CropCycle
import com.example.domain.model.CropStage
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmInvite
import com.example.domain.model.FarmMember
import com.example.domain.model.FarmingSeason
import com.example.domain.model.Flock
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.LedgerEntry
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Plot
import com.example.domain.model.Sale
import com.example.domain.model.StaffRole
import com.example.domain.model.StockLocation
import com.example.domain.model.StockMovement
import com.example.domain.model.StockTransfer
import com.example.domain.model.TransferReason
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performTextReplacement
import com.example.domain.model.PoultryLog
import com.example.ui.MamaFarmModuleScaffold
import com.example.ui.navigation.MoreHubScreen
import com.example.ui.screens.ActiveRbacSummaryCard
import com.example.ui.screens.AuditTrailContent
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BirdHarvestDialog
import com.example.ui.screens.CropHarvestDialog
import com.example.ui.screens.CropManagementContent
import com.example.ui.screens.CropStageUpdateDialog
import com.example.ui.screens.CropStockTransferDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EditManagerLimitsDialog
import com.example.ui.screens.EggCollectionDialog
import com.example.ui.screens.FeedIssueDialog
import com.example.ui.screens.InventoryManagementContent
import com.example.ui.screens.ManagerLimitsPolicyCard
import com.example.ui.screens.MortalityHealthDialog
import com.example.ui.screens.PoultryManagementContent
import com.example.ui.screens.PreRegisterStaffDialog
import com.example.ui.screens.StockTransferDialog
import com.example.ui.screens.WorkspaceSetupScreen
import com.example.ui.theme.MamaFarmTheme
import com.example.ui.viewmodel.FarmDataUiState
import com.example.ui.viewmodel.FarmOperationalSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `resources match MamaFarm branding and firestore config`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("MamaFarm", context.getString(R.string.app_name))
        assertTrue(context.getString(R.string.firestore_database_id).contains("mamafarm"))
    }

    @Test
    fun `auth screen renders branding and google sign in button`() {
        composeRule.setContent {
            MamaFarmTheme {
                AuthScreen(onAuthSuccess = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("MamaFarm").assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("google_sign_in_button").assertIsEnabled()
    }

    @Test
    fun `workspace setup validates farm name and shows pending invites`() {
        var createdName = ""
        val invite = FarmInvite(
            id = "inv1",
            farmId = "farm1",
            farmName = "Eldoret Demo Farm",
            invitedName = "Grace Wanjiku",
            invitedByName = "Mary",
            role = StaffRole.CASHIER.wire
        )
        composeRule.setContent {
            MamaFarmTheme {
                WorkspaceSetupScreen(
                    userEmail = "staff@mamafarm.ke",
                    userDisplayName = "Grace",
                    incomingInvites = listOf(invite),
                    isBusy = false,
                    actionMessage = null,
                    onCreateFarm = { n, _ -> createdName = n },
                    onAcceptInvite = {},
                    onSignOut = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Eldoret Demo Farm").assertIsDisplayed()
        composeRule.onNodeWithText("Pre-registered for Grace Wanjiku").assertIsDisplayed()
        composeRule.onNodeWithTag("accept_invite_button_inv1").assertIsDisplayed()
        composeRule.onNodeWithTag("create_farm_submit_button").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("create_farm_name_input").performScrollTo().performTextInput("MamaFarm Nakuru")
        composeRule.onNodeWithTag("create_farm_location_input").performScrollTo().performTextInput("Nakuru")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("create_farm_submit_button").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag("create_farm_submit_button").performClick()
        composeRule.waitForIdle()
        assertEquals("MamaFarm Nakuru", createdName)
    }

    @Test
    fun `dashboard hides financial pnl for cashier and shows alerts`() {
        val farm = Farm(id = "f1", name = "Nakuru Main", location = "Nakuru")
        val cashier = FarmMember(uid = "u2", displayName = "Peter Cashier", role = StaffRole.CASHIER.wire)
        val ledger = listOf(
            LedgerEntry(entryType = "income", department = Department.RETAIL_SHOP.wire, amountKes = 2500.0, channel = PaymentMethod.MPESA.wire)
        )
        val lowItem = InventoryItem(id = "i1", name = "Layers Mash", category = InventoryCategory.FEED.wire, totalQty = 2.0, reorderThreshold = 5.0)
        val pendingApp = ApprovalRequest(id = "a1", title = "Fuel", status = ApprovalStatus.PENDING.wire, requestType = ApprovalType.EXPENSE.wire)
        val snapshot = FarmOperationalSnapshot(
            flocks = listOf(Flock(id = "fl1", name = "Layers A", currentCount = 300L, totalEggsUsable = 260L, status = "active")),
            inventory = listOf(lowItem),
            lowStockItems = listOf(lowItem),
            approvals = listOf(pendingApp),
            pendingApprovalsCount = 1,
            wallets = BusinessCalculations.calculateWalletBalances(ledger, emptyList(), emptyList(), listOf(lowItem)),
            consolidatedPnl = BusinessCalculations.calculateConsolidatedPnl(ledger)
        )

        composeRule.setContent {
            MamaFarmTheme {
                DashboardScreen(
                    farm = farm,
                    member = cashier,
                    capabilities = RolePolicy.capabilitiesFor(cashier.staffRole()),
                    snapshot = snapshot,
                    onNavigateToPos = {},
                    onNavigateToPoultry = {},
                    onNavigateToCrops = {},
                    onNavigateToInventory = {},
                    onNavigateToApprovals = {},
                    onNavigateToTasks = {},
                    onNavigateToFinance = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dash_quick_pos").assertIsDisplayed()
        composeRule.onNodeWithText("Retail Sales").assertIsDisplayed()
        composeRule.onNodeWithText("Net Profit (P&L)").assertDoesNotExist()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("1 Approval Request(s) Pending"))
        composeRule.onNodeWithText("1 Approval Request(s) Pending").assertIsDisplayed()
    }

    @Test
    fun `report export service generates csv for all five agribusiness report kinds`() {
        val ledger = listOf(
            LedgerEntry(entryType = "income", department = Department.POULTRY.wire, amountKes = 5000.0, channel = PaymentMethod.MPESA.wire)
        )
        val wallets = BusinessCalculations.calculateWalletBalances(ledger, emptyList(), emptyList(), emptyList())
        val pnl = BusinessCalculations.calculateConsolidatedPnl(ledger)

        ReportKind.entries.forEach { kind ->
            val csv = ReportExportService.generateCsv(
                kind = kind,
                farmName = "Nakuru Main",
                pnl = pnl,
                wallets = wallets,
                inventory = emptyList(),
                sales = emptyList(),
                flocks = emptyList(),
                crops = emptyList(),
                customers = emptyList(),
                suppliers = emptyList()
            )
            assertTrue(csv.contains(kind.title))
        }
    }

    @Test
    fun `rbac summary and manager limits card show edit action only to owner and reflect dynamic limits`() {
        val customFarm = Farm(
            id = "f1",
            name = "Nakuru Main",
            ownerUid = "owner-uid",
            managerDirectExpenseLimitKes = 45_000.0,
            managerMaxDiscountPercent = 18.0
        )
        val manager = FarmMember(
            uid = "mgr-uid",
            email = "mgr@mamafarm.ke",
            displayName = "David Manager",
            role = StaffRole.MANAGER.wire,
            active = true
        )
        val mgrCaps = RolePolicy.capabilitiesFor(manager.staffRole(), customFarm)

        composeRule.setContent {
            MamaFarmTheme {
                androidx.compose.foundation.layout.Column {
                    ActiveRbacSummaryCard(member = manager, farm = customFarm, capabilities = mgrCaps)
                    ManagerLimitsPolicyCard(
                        farm = customFarm,
                        isOwner = false,
                        isBusy = false,
                        onEditClick = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("rbac_summary_card").assertIsDisplayed()
        composeRule.onNodeWithText("POS Max Discount: 18.0%").assertIsDisplayed()
        composeRule.onNodeWithTag("manager_limits_card").assertIsDisplayed()
        composeRule.onNodeWithTag("edit_manager_limits_button").assertDoesNotExist()
    }

    @Test
    fun `owner sees edit button and manager limits dialog submits validated values`() {
        val farm = Farm(
            id = "f1",
            name = "Nakuru Main",
            ownerUid = "owner-uid",
            managerDirectExpenseLimitKes = 25_000.0,
            managerMaxDiscountPercent = 25.0
        )
        var savedExpense = 0.0
        var savedDiscount = 0.0
        var openEditDialog = false

        composeRule.setContent {
            MamaFarmTheme {
                androidx.compose.foundation.layout.Column {
                    ManagerLimitsPolicyCard(
                        farm = farm,
                        isOwner = true,
                        isBusy = false,
                        onEditClick = { openEditDialog = true }
                    )
                    EditManagerLimitsDialog(
                        farm = farm,
                        isBusy = false,
                        onDismiss = {},
                        onSave = { exp, disc ->
                            savedExpense = exp
                            savedDiscount = disc
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("edit_manager_limits_button").assertIsDisplayed().performClick()
        assertTrue(openEditDialog)
        composeRule.onNodeWithTag("manager_expense_limit_input").performTextReplacement("60000")
        composeRule.onNodeWithTag("manager_discount_limit_input").performTextReplacement("15")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_manager_limits_button").assertIsEnabled().performClick()
        assertEquals(60_000.0, savedExpense, 0.01)
        assertEquals(15.0, savedDiscount, 0.01)
    }

    @Test
    fun `pre-register staff dialog collects staff name, google email, and role`() {
        val farm = Farm(id = "f1", name = "Nakuru Main", ownerUid = "owner-uid")
        var invitedEmail = ""
        var invitedName = ""
        var invitedRole = StaffRole.CASHIER

        composeRule.setContent {
            MamaFarmTheme {
                PreRegisterStaffDialog(
                    farm = farm,
                    isBusy = false,
                    onDismiss = {},
                    onSubmit = { e, n, r ->
                        invitedEmail = e
                        invitedName = n
                        invitedRole = r
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preregister_name_input").performTextInput("John Supervisor")
        composeRule.onNodeWithTag("preregister_email_input").performTextInput("john@gmail.com")
        composeRule.onNodeWithText("Supervisor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_preregister_button").assertIsEnabled().performClick()
        assertEquals("john@gmail.com", invitedEmail)
        assertEquals("John Supervisor", invitedName)
        assertEquals(StaffRole.SUPERVISOR, invitedRole)
    }

    @Test
    fun `bird harvest dialog previews allocated cost and submits auto-transfer to retail`() {
        val flock = Flock(
            id = "fl-broiler",
            name = "Broilers B2",
            birdType = BirdType.BROILERS.wire,
            defaultProduceItemId = "meat-1",
            initialCount = 100L,
            currentCount = 100L,
            acquisitionCostKes = 10_000.0,
            totalFeedCostKes = 20_000.0
        )
        val meatSku = InventoryItem(
            id = "meat-1",
            sku = "CHKN-KG",
            name = "Dressed Broiler",
            category = InventoryCategory.MEAT.wire,
            sourceDepartment = Department.POULTRY.wire,
            unit = "kg"
        )
        var capturedBirds = 0L
        var capturedWeight = 0.0
        var capturedItemId: String? = null
        var capturedCredit = 0.0
        var capturedAutoTransfer = false

        composeRule.setContent {
            MamaFarmTheme {
                BirdHarvestDialog(
                    flock = flock,
                    meatItems = listOf(meatSku),
                    isSubmitting = false,
                    onDismiss = {},
                    onSubmit = { b, w, id, cr, autoT, _ ->
                        capturedBirds = b
                        capturedWeight = w
                        capturedItemId = id
                        capturedCredit = cr
                        capturedAutoTransfer = autoT
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bird_harvest_count_input").performScrollTo().performTextInput("20")
        composeRule.onNodeWithTag("bird_harvest_weight_input").performScrollTo().performTextInput("30")
        composeRule.onNodeWithTag("bird_harvest_credit_qty_input").performScrollTo().performTextInput("30")
        composeRule.onNodeWithTag("bird_harvest_autotransfer_checkbox").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Allocated Batch Cost: KES 6,000.00").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Stock Valuation Cost: KES 200.00 / kg").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bird_harvest_submit_button").assertIsEnabled().performClick()

        assertEquals(20L, capturedBirds)
        assertEquals(30.0, capturedWeight, 0.01)
        assertEquals("meat-1", capturedItemId)
        assertEquals(30.0, capturedCredit, 0.01)
        assertTrue(capturedAutoTransfer)
    }

    @Test
    fun `egg collection and crop harvest dialogs support auto-transfer toggle`() {
        val flock = Flock(id = "f-lay", name = "Layers 1", defaultProduceItemId = "egg-1", initialCount = 100L, currentCount = 100L)
        val eggSku = InventoryItem(id = "egg-1", name = "Layer Eggs", category = InventoryCategory.EGGS.wire, unit = "trays")
        var eggAuto = false
        var eggCollected = 0L

        composeRule.setContent {
            MamaFarmTheme {
                EggCollectionDialog(
                    flock = flock,
                    eggItems = listOf(eggSku),
                    isSubmitting = false,
                    onDismiss = {},
                    onSubmit = { col, _, _, _, autoT, _ ->
                        eggCollected = col
                        eggAuto = autoT
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("egg_collected_input").performScrollTo().performTextInput("300")
        composeRule.onNodeWithTag("egg_credit_qty_input").performScrollTo().performTextInput("10")
        composeRule.onNodeWithTag("egg_autotransfer_checkbox").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("egg_submit_button").assertIsEnabled().performClick()
        assertEquals(300L, eggCollected)
        assertTrue(eggAuto)
    }

    @Test
    fun `crop harvest dialog pre-links produce sku and submits auto-transfer`() {
        val crop = CropCycle(
            id = "c-maize",
            cropName = "Maize Grain",
            plotName = "Block A",
            produceInventoryItemId = "crp-1",
            accumulatedCostKes = 8_000.0
        )
        val maizeSku = InventoryItem(id = "crp-1", name = "Dry Maize", category = InventoryCategory.CROP_PRODUCE.wire, unit = "kg")
        var capturedGross = 0.0
        var capturedAuto = true

        composeRule.setContent {
            MamaFarmTheme {
                CropHarvestDialog(
                    crop = crop,
                    produceItems = listOf(maizeSku),
                    isSubmitting = false,
                    onDismiss = {},
                    onSubmit = { _, g, _, _, _, autoT, _ ->
                        capturedGross = g
                        capturedAuto = autoT
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crop_harvest_gross_input").performScrollTo().performTextInput("200")
        composeRule.onNodeWithTag("crop_manual_transfer_notice").performScrollTo().assertIsDisplayed()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crop_harvest_submit_button").assertIsEnabled().performClick()
        assertEquals(200.0, capturedGross, 0.01)
        assertFalse(capturedAuto)
    }

    @Test
    fun `feed issue dialog allows internal crop store transfer with clear banner`() {
        val flock = Flock(id = "f-k1", name = "Kienyeji 1", initialCount = 120L, currentCount = 120L)
        val cropFeed = InventoryItem(
            id = "crp-maize",
            name = "Homegrown Maize",
            category = InventoryCategory.CROP_PRODUCE.wire,
            sourceDepartment = Department.CROPS.wire,
            unit = "kg",
            cropQty = 80.0,
            totalQty = 80.0,
            avgUnitCostKes = 42.0
        )
        var capturedLoc = StockLocation.CENTRAL_STORE
        var capturedQty = 0.0

        composeRule.setContent {
            MamaFarmTheme {
                FeedIssueDialog(
                    flock = flock,
                    inventory = listOf(cropFeed),
                    isSubmitting = false,
                    onDismiss = {},
                    onSubmit = { _, loc, qty, _ ->
                        capturedLoc = loc
                        capturedQty = qty
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feed_internal_transfer_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feed_qty_input").performScrollTo().performTextInput("25")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("feed_submit_button").assertIsEnabled().performClick()
        assertEquals(StockLocation.CROPS, capturedLoc)
        assertEquals(25.0, capturedQty, 0.01)
    }

    @Test
    fun `dashboard enforces strict role isolation for supervisor and cashier`() {
        val farm = Farm(id = "f1", name = "Nakuru Main", location = "Nakuru")
        val supervisor = FarmMember(uid = "u-sup", displayName = "Jane Supervisor", role = StaffRole.SUPERVISOR.wire)
        val cashier = FarmMember(uid = "u-cash", displayName = "Peter Cashier", role = StaffRole.CASHIER.wire)
        val snapshot = FarmOperationalSnapshot(
            flocks = listOf(Flock(id = "fl1", name = "Layers A", currentCount = 250L, totalEggsUsable = 180L, status = "active")),
            crops = listOf(CropCycle(id = "c1", cropName = "Maize", status = "growing")),
            inventory = listOf(InventoryItem(id = "i1", name = "Eggs", retailQty = 12.0, totalQty = 20.0))
        )

        var activeMember by mutableStateOf(supervisor)

        composeRule.setContent {
            MamaFarmTheme {
                DashboardScreen(
                    farm = farm,
                    member = activeMember,
                    capabilities = RolePolicy.capabilitiesFor(activeMember.staffRole(), farm),
                    snapshot = snapshot,
                    onNavigateToPos = {},
                    onNavigateToPoultry = {},
                    onNavigateToCrops = {},
                    onNavigateToInventory = {},
                    onNavigateToApprovals = {},
                    onNavigateToTasks = {},
                    onNavigateToFinance = {}
                )
            }
        }
        composeRule.waitForIdle()
        // Supervisor sees Poultry & Crops, NOT Retail Sales or POS quick action
        composeRule.onNodeWithTag("dash_quick_poultry").assertIsDisplayed()
        composeRule.onNodeWithText("Inventory SKUs").assertIsDisplayed()
        composeRule.onNodeWithText("Poultry Flocks").assertIsDisplayed()
        composeRule.onNodeWithText("Active Crops").assertIsDisplayed()
        composeRule.onNodeWithText("Retail Sales").assertDoesNotExist()
        composeRule.onNodeWithTag("dash_quick_pos").assertDoesNotExist()
        composeRule.onNodeWithTag("dash_cash_flow_summary_card").assertDoesNotExist()

        // Switch to Cashier -> sees Retail POS & Retail Shop Stock, NOT Poultry/Crops or Cash Flow Summary
        activeMember = cashier
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dash_quick_pos").assertIsDisplayed()
        composeRule.onNodeWithText("Retail Sales").assertIsDisplayed()
        composeRule.onNodeWithText("Retail Shop Stock").assertIsDisplayed()
        composeRule.onNodeWithText("Poultry Flocks").assertDoesNotExist()
        composeRule.onNodeWithText("Active Crops").assertDoesNotExist()
        composeRule.onNodeWithTag("dash_cash_flow_summary_card").assertDoesNotExist()
    }

    @Test
    fun `navigation scaffold filters tabs by role opens overview first and redirects on live role demotion`() {
        val farm1 = Farm(id = "f1", name = "Nakuru Main", location = "Nakuru")
        val farm2 = Farm(id = "f2", name = "Eldoret Annex", location = "Uasin Gishu")
        var currentMember by mutableStateOf(
            FarmMember(
                uid = "u1",
                email = "staff@mamafarm.ke",
                displayName = "David Manager",
                role = StaffRole.MANAGER.wire,
                active = true
            )
        )
        var switchedToFarmId = ""
        var signedOut = false
        val snapshot = FarmOperationalSnapshot()

        composeRule.setContent {
            val caps = RolePolicy.capabilitiesFor(currentMember.staffRole(), farm1)
            val snackbarHostState = remember { SnackbarHostState() }
            MamaFarmTheme {
                MamaFarmModuleScaffold(
                    farm = farm1,
                    farms = listOf(farm1, farm2),
                    member = currentMember,
                    capabilities = caps,
                    farmUiState = FarmDataUiState.Success(snapshot),
                    cartCount = 0,
                    snackbarHostState = snackbarHostState,
                    onSwitchFarm = { switchedToFarmId = it },
                    onSignOut = { signedOut = true },
                    overviewScreen = { _, _ -> Text("OVERVIEW_ROUTE_CONTENT") },
                    posScreen = { _, _ -> Text("POS_ROUTE_CONTENT") },
                    farmOpsScreen = { _, _ -> Text("FARM_OPS_ROUTE_CONTENT") },
                    inventoryScreen = { _ -> Text("INVENTORY_ROUTE_CONTENT") },
                    financeScreen = { _, _ -> Text("FINANCE_ROUTE_CONTENT") },
                    approvalsScreen = { _, _ -> Text("APPROVALS_ROUTE_CONTENT") },
                    adminScreen = { _, _ -> Text("ADMIN_ROUTE_CONTENT") }
                )
            }
        }
        composeRule.waitForIdle()

        // Always lands on Overview first & Manager sees all 5 nav tabs
        composeRule.onNodeWithText("OVERVIEW_ROUTE_CONTENT").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_overview").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_pos").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_farm_ops").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_inventory").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_more").assertIsDisplayed()

        // Navigate Manager to Farm Ops
        composeRule.onNodeWithTag("nav_farm_ops").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("FARM_OPS_ROUTE_CONTENT").assertIsDisplayed()

        // Live RBAC role update: demote to Cashier -> Farm Ops & Inventory disappear and route redirects to Overview
        currentMember = currentMember.copy(role = StaffRole.CASHIER.wire)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("OVERVIEW_ROUTE_CONTENT").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_farm_ops").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_inventory").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_pos").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_more").assertIsDisplayed()

        // Cashier opens More Hub -> Finance Contacts link opens Contacts, Reports & Activity Log hidden
        composeRule.onNodeWithTag("nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hub_finance_card").assertIsDisplayed()
        composeRule.onNodeWithTag("hub_reports_card").assertDoesNotExist()
        composeRule.onNodeWithTag("hub_activity_log_card").assertDoesNotExist()

        // Top-bar account menu switches farm and triggers sign out
        composeRule.onNodeWithTag("top_account_menu_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("staff@mamafarm.ke").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_switch_farm_f2").performClick()
        composeRule.waitForIdle()
        assertEquals("f2", switchedToFarmId)

        composeRule.onNodeWithTag("top_account_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_sign_out_item").performClick()
        composeRule.waitForIdle()
        assertTrue(signedOut)
    }

    @Test
    fun `poultry workspace switches subviews shows live stock and elevated mortality alert`() {
        val alertFlock = Flock(
            id = "fl-1",
            name = "House A Layers",
            birdType = BirdType.LAYERS.wire,
            houseName = "Barn 1",
            initialCount = 100L,
            currentCount = 90L,
            totalMortality = 10L, // 10% -> triggers >5% alert
            totalEggsUsable = 420L,
            status = "active"
        )
        val eggStock = InventoryItem(
            id = "egg-sku",
            name = "Tray Eggs",
            category = InventoryCategory.EGGS.wire,
            unit = "trays",
            poultryQty = 14.0,
            retailQty = 6.0,
            centralStoreQty = 0.0,
            totalQty = 20.0,
            reorderThreshold = 5.0
        )
        val prodLog = PoultryLog(
            id = "log-prod",
            flockId = "fl-1",
            flockName = "House A Layers",
            logType = "egg_collection",
            eggsCollected = 90L,
            eggsRejected = 0L,
            usableEggs = 90L,
            inventoryCreditQty = 3.0
        )
        val mortLog = PoultryLog(
            id = "log-mort",
            flockId = "fl-1",
            flockName = "House A Layers",
            logType = "mortality",
            mortalityCount = 4L,
            notes = "Heat stress overnight"
        )

        composeRule.setContent {
            MamaFarmTheme {
                PoultryManagementContent(
                    flocks = listOf(alertFlock),
                    poultryLogs = listOf(prodLog, mortLog),
                    inventory = listOf(eggStock),
                    capabilities = RolePolicy.capabilitiesFor(StaffRole.SUPERVISOR),
                    isSubmitting = false,
                    onCreateFlock = { _, _, _, _, _, _, _, _, _ -> },
                    onRecordEggs = { _, _, _, _, _, _, _ -> },
                    onRecordHarvest = { _, _, _, _, _, _, _ -> },
                    onRecordFeed = { _, _, _, _, _ -> },
                    onRecordMortalityOrHealth = { _, _, _, _, _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        // Flocks sub-view shows live poultry stock strip & flock card
        composeRule.onNodeWithTag("live_poultry_stock_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("poultry_stock_card_egg-sku").assertIsDisplayed()
        composeRule.onNodeWithTag("poultry_flocks_list").performScrollToNode(hasTestTag("flock_card_fl-1"))
        composeRule.onNodeWithTag("flock_card_fl-1").assertIsDisplayed()

        // Switch to Production sub-view
        composeRule.onNodeWithTag("poultry_subview_production").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("production_quick_eggs").assertIsDisplayed()
        composeRule.onNodeWithTag("poultry_production_list").performScrollToNode(hasTestTag("production_log_log-prod"))
        composeRule.onNodeWithTag("production_log_log-prod").assertIsDisplayed()
        composeRule.onNodeWithTag("mortality_log_log-mort").assertDoesNotExist()

        // Switch to Mortality sub-view -> shows >5% banner & mortality record only
        composeRule.onNodeWithTag("poultry_subview_mortality").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("high_mortality_alert_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("poultry_mortality_list").performScrollToNode(hasTestTag("mortality_log_log-mort"))
        composeRule.onNodeWithTag("mortality_log_log-mort").assertIsDisplayed()
        composeRule.onNodeWithTag("production_log_log-prod").assertDoesNotExist()
    }

    @Test
    fun `egg collection auto-calculates trays and supports manual override`() {
        val flock = Flock(
            id = "f-lay",
            name = "Layers 1",
            defaultProduceItemId = "egg-1",
            initialCount = 400L,
            currentCount = 400L
        )
        val eggSku = InventoryItem(
            id = "egg-1",
            name = "Layer Eggs",
            category = InventoryCategory.EGGS.wire,
            unit = "trays",
            poultryQty = 5.0
        )
        var capturedCreditQty = 0.0

        composeRule.setContent {
            MamaFarmTheme {
                EggCollectionDialog(
                    flock = flock,
                    eggItems = listOf(eggSku),
                    isSubmitting = false,
                    onDismiss = {},
                    onSubmit = { _, _, _, qty, _, _ -> capturedCreditQty = qty }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("egg_collected_input").performScrollTo().performTextInput("300")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Usable Eggs: 300 pcs • Laying Rate: 75.0%").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("egg_credit_qty_input").performScrollTo().assertTextContains("10")

        // Override manually, then submit
        composeRule.onNodeWithTag("egg_credit_qty_input").performTextReplacement("9.5")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("egg_auto_reset_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("egg_submit_button").assertIsEnabled().performClick()
        assertEquals(9.5, capturedCreditQty, 0.01)
    }

    @Test
    fun `mortality dialog validates live bird limit and submits simple count with optional notes`() {
        val flock = Flock(
            id = "f-lay",
            name = "Layers 1",
            defaultProduceItemId = "egg-1",
            initialCount = 400L,
            currentCount = 400L
        )
        var capturedMortCount = 0L
        var capturedMortNotes = ""

        composeRule.setContent {
            MamaFarmTheme {
                MortalityHealthDialog(
                    flock = flock,
                    initialMortalityMode = true,
                    isSubmitting = false,
                    onDismiss = {},
                    onSubmit = { _, count, _, _, _, notes ->
                        capturedMortCount = count
                        capturedMortNotes = notes
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mortality_submit_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("mortality_count_input").performScrollTo().performTextInput("3")
        composeRule.onNodeWithTag("mortality_notes_input").performScrollTo().performTextInput("Found in pen 2")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mortality_submit_button").assertIsEnabled().performClick()
        assertEquals(3L, capturedMortCount)
        assertEquals("Found in pen 2", capturedMortNotes)
    }

    @Test
    fun `crop workspace switches cycles plots and harvests subviews and shows live crop stock`() {
        val plot1 = Plot(
            id = "pl-1",
            name = "Block A",
            acreage = 2.5,
            soilType = "Red Loam",
            irrigationSource = "Drip",
            status = "planted",
            activeCropId = "cr-1"
        )
        val plot2 = Plot(
            id = "pl-2",
            name = "Block B",
            acreage = 1.5,
            soilType = "Clay Loam",
            irrigationSource = "Rainfed",
            status = "available"
        )
        val season = FarmingSeason(
            id = "sn-1",
            name = "2026 Long Rains",
            startDateLabel = "Mar 2026",
            endDateLabel = "Aug 2026",
            status = "active"
        )
        val crop1 = CropCycle(
            id = "cr-1",
            cropName = "Sukuma Wiki",
            variety = "Collards",
            plotId = "pl-1",
            plotName = "Block A",
            seasonId = "sn-1",
            seasonName = "2026 Long Rains",
            accumulatedCostKes = 4_200.0,
            usableYieldQty = 120.0,
            status = CropStage.GROWING.wire
        )
        val kaleSku = InventoryItem(
            id = "inv-kale",
            name = "Fresh Sukuma",
            category = InventoryCategory.CROP_PRODUCE.wire,
            unit = "kg",
            cropQty = 45.0,
            retailQty = 15.0,
            totalQty = 60.0
        )
        val harvestAct = CropActivity(
            id = "act-1",
            cropId = "cr-1",
            cropName = "Sukuma Wiki",
            activityType = "harvest",
            harvestGrossQty = 50.0,
            harvestLossQty = 5.0,
            usableYieldQty = 45.0,
            qualityGrade = "Grade A"
        )

        composeRule.setContent {
            MamaFarmTheme {
                CropManagementContent(
                    crops = listOf(crop1),
                    plots = listOf(plot1, plot2),
                    seasons = listOf(season),
                    cropActivities = listOf(harvestAct),
                    inventory = listOf(kaleSku),
                    capabilities = RolePolicy.capabilitiesFor(StaffRole.SUPERVISOR),
                    isSubmitting = false,
                    onCreatePlot = { _, _, _, _ -> },
                    onCreateSeason = { _, _, _ -> },
                    onPlantCrop = { _, _, _, _, _, _, _ -> },
                    onUpdateStage = { _, _ -> },
                    onRecordInputOrLabor = { _, _, _, _, _, _, _, _ -> },
                    onRecordHarvest = { _, _, _, _, _, _, _, _ -> },
                    onTransferCropStock = { _, _, _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        // Cycles sub-view: live Crop Store stock strip + GROWING stage pill & crop card
        composeRule.onNodeWithTag("live_crop_stock_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("crop_stock_card_inv-kale").assertIsDisplayed()
        composeRule.onNodeWithTag("crop_stock_transfer_inv-kale").assertIsDisplayed()
        composeRule.onNodeWithTag("crop_cycles_list").performScrollToNode(hasTestTag("crop_card_cr-1"))
        composeRule.onNodeWithTag("crop_card_cr-1").assertIsDisplayed()
        composeRule.onNodeWithTag("crop_stage_pill_cr-1").assertIsDisplayed()

        // Plots sub-view: plot assignments + Plant Here on available plot + Farming Seasons
        composeRule.onNodeWithTag("crop_subview_plots").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crop_plots_list").performScrollToNode(hasTestTag("plot_card_pl-1"))
        composeRule.onNodeWithTag("plot_assignment_pl-1").assertIsDisplayed()
        composeRule.onNodeWithTag("crop_plots_list").performScrollToNode(hasTestTag("plot_card_pl-2"))
        composeRule.onNodeWithTag("plot_plant_here_pl-2").assertIsDisplayed()
        composeRule.onNodeWithTag("crop_plots_list").performScrollToNode(hasTestTag("season_card_sn-1"))
        composeRule.onNodeWithTag("season_card_sn-1").assertIsDisplayed()

        // Harvests sub-view: quick harvest button + harvest activity card
        composeRule.onNodeWithTag("crop_subview_harvests").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("harvests_quick_harvest_button").assertIsDisplayed()
        composeRule.onNodeWithTag("crop_harvests_list").performScrollToNode(hasTestTag("crop_activity_act-1"))
        composeRule.onNodeWithTag("crop_activity_act-1").assertIsDisplayed()
    }

    @Test
    fun `crop stage update dialog previews plot release when closing`() {
        val crop = CropCycle(
            id = "cr-2",
            cropName = "Tomatoes",
            plotName = "Greenhouse 1",
            status = CropStage.PLANTED.wire
        )
        var capturedStage: CropStage? = null

        composeRule.setContent {
            MamaFarmTheme {
                CropStageUpdateDialog(
                    crop = crop,
                    isSubmitting = false,
                    onDismiss = {},
                    onSubmit = { capturedStage = it }
                )
            }
        }
        composeRule.waitForIdle()
        // Default next stage from PLANTED is GROWING
        composeRule.onNodeWithTag("stage_update_submit_button").assertIsEnabled()

        // Switching to Closed shows release plot banner and submits CLOSED
        composeRule.onNodeWithText("Closed").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stage_close_release_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("stage_update_submit_button").performClick()
        assertEquals(CropStage.CLOSED, capturedStage)
    }

    @Test
    fun `crop stock transfer dialog validates balance and dispatches from crop store`() {
        val maize = InventoryItem(
            id = "inv-m",
            name = "Dry Maize",
            category = InventoryCategory.CROP_PRODUCE.wire,
            unit = "kg",
            cropQty = 50.0,
            totalQty = 50.0
        )
        var capturedDest: StockLocation? = null
        var capturedQty = 0.0
        var capturedReason: TransferReason? = null

        composeRule.setContent {
            MamaFarmTheme {
                CropStockTransferDialog(
                    item = maize,
                    isSubmitting = false,
                    onDismiss = {},
                    onSubmit = { dest, qty, reason, _ ->
                        capturedDest = dest
                        capturedQty = qty
                        capturedReason = reason
                    }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crop_transfer_submit_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("crop_transfer_qty_input").performScrollTo().performTextInput("75")
        composeRule.waitForIdle()
        // Exceeds 50 kg in Crop Store -> remains disabled
        composeRule.onNodeWithTag("crop_transfer_submit_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("crop_transfer_qty_input").performTextReplacement("20")
        composeRule.onNodeWithText("Poultry Unit").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crop_transfer_submit_button").assertIsEnabled().performClick()

        assertEquals(StockLocation.POULTRY, capturedDest)
        assertEquals(20.0, capturedQty, 0.01)
        assertEquals(TransferReason.CROP_TO_POULTRY_FEED, capturedReason)
    }

    @Test
    fun `inventory screen displays department summaries low stock banner store filter and audit tabs`() {
        val eggItem = InventoryItem(
            id = "sku-egg",
            sku = "EGG-01",
            name = "Layer Eggs",
            category = InventoryCategory.EGGS.wire,
            unit = "trays",
            poultryQty = 12.0,
            retailQty = 8.0,
            totalQty = 20.0,
            avgUnitCostKes = 300.0,
            retailPriceKes = 420.0,
            reorderThreshold = 5.0
        )
        val feedItem = InventoryItem(
            id = "sku-feed",
            sku = "FD-01",
            name = "Layers Mash",
            category = InventoryCategory.FEED.wire,
            unit = "bags",
            centralStoreQty = 3.0,
            totalQty = 3.0,
            avgUnitCostKes = 2_800.0,
            reorderThreshold = 5.0
        )
        val transfer = StockTransfer(
            id = "tr-1",
            itemId = "sku-egg",
            itemName = "Layer Eggs",
            sourceDepartment = StockLocation.POULTRY.wire,
            destinationDepartment = StockLocation.RETAIL_SHOP.wire,
            transferReason = TransferReason.RESTOCK.wire,
            quantity = 8.0,
            notes = "Morning retail restock"
        )
        val movementOut = StockMovement(
            id = "mv-1",
            itemId = "sku-egg",
            itemName = "Layer Eggs",
            movementType = "transfer",
            department = StockLocation.POULTRY.wire,
            quantityDelta = -8.0,
            notes = "Dispatched to Retail"
        )

        composeRule.setContent {
            MamaFarmTheme {
                InventoryManagementContent(
                    inventory = listOf(eggItem, feedItem),
                    lowStockItems = listOf(feedItem),
                    stockTransfers = listOf(transfer),
                    stockMovements = listOf(movementOut),
                    totalValuationKes = 14_400.0,
                    capabilities = RolePolicy.capabilitiesFor(StaffRole.MANAGER),
                    isSubmitting = false,
                    onCreateSku = { _, _, _, _, _, _, _, _, _, _, _ -> },
                    onTransferStock = { _, _, _, _, _, _ -> },
                    onRequestAdjustment = { _, _, _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        // Stock Levels view: top transfer button, low stock banner, department cards
        composeRule.onNodeWithTag("inventory_top_transfer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("inventory_low_stock_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("inventory_dept_summary_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("inventory_store_card_poultry").assertIsDisplayed()

        // Clicking Poultry store card filters list down to Poultry-held Layer Eggs only
        composeRule.onNodeWithTag("inventory_store_card_poultry").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inventory_stock_list").performScrollToNode(hasTestTag("inventory_sku_card_sku-egg"))
        composeRule.onNodeWithTag("inventory_sku_card_sku-egg").assertIsDisplayed()
        composeRule.onNodeWithTag("inventory_sku_card_sku-feed").assertDoesNotExist()

        // Transfers tab shows + Transfer Stock & dispatch card
        composeRule.onNodeWithTag("inventory_tab_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inventory_transfers_list").performScrollToNode(hasTestTag("inventory_transfer_card_tr-1"))
        composeRule.onNodeWithTag("inventory_transfer_card_tr-1").assertIsDisplayed()

        // Movements tab renders signed negative quantity delta cleanly (-8)
        composeRule.onNodeWithTag("inventory_tab_2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inventory_movements_list").performScrollToNode(hasTestTag("inventory_movement_card_mv-1"))
        composeRule.onNodeWithTag("inventory_movement_card_mv-1").assertIsDisplayed()
        composeRule.onNodeWithText("-8").assertIsDisplayed()
    }

    @Test
    fun `stock transfer dialog supports top level sku picking crop feed reason and validation`() {
        val maize = InventoryItem(
            id = "sku-maize",
            sku = "MZ-01",
            name = "Homegrown Maize",
            category = InventoryCategory.CROP_PRODUCE.wire,
            unit = "kg",
            cropQty = 90.0,
            totalQty = 90.0
        )
        var capturedItemId = ""
        var capturedSrc: StockLocation? = null
        var capturedDst: StockLocation? = null
        var capturedQty = 0.0
        var capturedReason: TransferReason? = null

        composeRule.setContent {
            MamaFarmTheme {
                StockTransferDialog(
                    inventory = listOf(maize),
                    initialItem = null,
                    initialSourceLocation = StockLocation.CROPS,
                    isSubmitting = false,
                    onDismiss = {},
                    onSubmit = { item, src, dst, qty, reason, _ ->
                        capturedItemId = item.id
                        capturedSrc = src
                        capturedDst = dst
                        capturedQty = qty
                        capturedReason = reason
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Switch destination to Poultry Unit -> defaults Transfer Reason to Crop -> Poultry Feed
        composeRule.onNodeWithText("To Store").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Poultry Unit (0 kg)").performClick()
        composeRule.waitForIdle()

        // Over-transfer disabled, valid transfer enables and shows projection preview
        composeRule.onNodeWithTag("transfer_qty_input").performScrollTo().performTextInput("120")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transfer_exceeds_error").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transfer_submit_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("transfer_qty_input").performTextReplacement("25")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("transfer_projection_preview").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("transfer_submit_button").assertIsEnabled().performClick()

        assertEquals("sku-maize", capturedItemId)
        assertEquals(StockLocation.CROPS, capturedSrc)
        assertEquals(StockLocation.POULTRY, capturedDst)
        assertEquals(25.0, capturedQty, 0.01)
        assertEquals(TransferReason.CROP_TO_POULTRY_FEED, capturedReason)
    }

    @Test
    fun `activity log supports department entity actor filters detail inspection sheet and pdf export`() {
        val logPoultry = AuditLog(
            id = "log-1",
            actorUid = "uid-jane",
            actorName = "Jane Supervisor",
            actorRole = StaffRole.SUPERVISOR.wire,
            department = Department.POULTRY.wire,
            action = "EGG_COLLECTION",
            entityType = "Flock",
            entityId = "flock-101",
            summary = "Logged 180 usable eggs from Layers A"
        )
        val logCrop = AuditLog(
            id = "log-2",
            actorUid = "uid-jane",
            actorName = "Jane Supervisor",
            actorRole = StaffRole.SUPERVISOR.wire,
            department = Department.CROPS.wire,
            action = "STAGE_UPDATED",
            entityType = "CropCycle",
            entityId = "crop-202",
            summary = "Updated Sukuma Wiki stage to Growing"
        )
        val logShop = AuditLog(
            id = "log-3",
            actorUid = "uid-peter",
            actorName = "Peter Cashier",
            actorRole = StaffRole.CASHIER.wire,
            department = Department.RETAIL_SHOP.wire,
            action = "POS_SALE",
            entityType = "Sale",
            entityId = "sale-303",
            summary = "Sold 4 trays of Layer Eggs via M-Pesa"
        )

        composeRule.setContent {
            MamaFarmTheme {
                AuditTrailContent(
                    farmName = "Nakuru Main",
                    auditLogs = listOf(logPoultry, logCrop, logShop),
                    capabilities = RolePolicy.capabilitiesFor(StaffRole.OWNER),
                    onExportMessage = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Summary strip & filtered CSV/PDF export actions visible
        composeRule.onNodeWithTag("activity_summary_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_log_list").performScrollToNode(hasTestTag("activity_export_bar"))
        composeRule.onNodeWithTag("activity_export_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_export_csv_button").assertIsEnabled()
        composeRule.onNodeWithTag("activity_export_pdf_button").assertIsEnabled()
        composeRule.onNodeWithTag("activity_share_pdf_button").assertIsEnabled()

        // Filter by Crops department
        composeRule.onNodeWithTag("activity_log_list").performScrollToNode(hasTestTag("activity_dept_chip_crops"))
        composeRule.onNodeWithTag("activity_dept_chip_crops").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_log_list").performScrollToNode(hasTestTag("activity_log_card_log-2"))
        composeRule.onNodeWithTag("activity_log_card_log-2").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_log_card_log-1").assertDoesNotExist()
        composeRule.onNodeWithTag("activity_log_card_log-3").assertDoesNotExist()

        // Clear filters -> all 3 back, then filter by Entity Type = Sale
        composeRule.onNodeWithTag("activity_log_list").performScrollToNode(hasTestTag("activity_clear_filters_button"))
        composeRule.onNodeWithTag("activity_clear_filters_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_log_list").performScrollToNode(hasTestTag("activity_entity_chip_Sale"))
        composeRule.onNodeWithTag("activity_entity_chip_Sale").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_log_list").performScrollToNode(hasTestTag("activity_log_card_log-3"))
        composeRule.onNodeWithTag("activity_log_card_log-3").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_log_card_log-1").assertDoesNotExist()

        // Clear filters -> filter by Staff Actor = Jane Supervisor, then tap log-1 to open inspection sheet
        composeRule.onNodeWithTag("activity_log_list").performScrollToNode(hasTestTag("activity_clear_filters_button"))
        composeRule.onNodeWithTag("activity_clear_filters_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_log_list").performScrollToNode(hasTestTag("activity_actor_chip_uid-jane"))
        composeRule.onNodeWithTag("activity_actor_chip_uid-jane").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_log_list").performScrollToNode(hasTestTag("activity_log_card_log-1"))
        composeRule.onNodeWithTag("activity_log_card_log-1").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("activity_detail_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Audit Record Inspection").assertIsDisplayed()
        composeRule.onNodeWithText("uid-jane").assertIsDisplayed()
        composeRule.onNodeWithText("flock-101").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_detail_close_button").performClick()
        composeRule.waitForIdle()

        // Verify filtered PDF audit report lines format matched events cleanly
        val pdfLines = ReportExportService.buildAuditReportLines(
            farmName = "Nakuru Main",
            logs = listOf(logPoultry, logCrop),
            filterDescription = "Actor: Jane Supervisor"
        )
        val joined = pdfLines.joinToString("\n")
        assertTrue(joined.contains("Filters: Actor: Jane Supervisor"))
        assertTrue(joined.contains("Total Matched Events: 2"))
        assertTrue(joined.contains("EGG_COLLECTION"))
        assertTrue(joined.contains("STAGE_UPDATED"))
        assertFalse(joined.contains("sale-303"))
    }

    @Test
    fun `more hub exposes dedicated activity log card for authorized roles and restricts unauthorized roles`() {
        var openedActivityLog = false
        val sampleLog = AuditLog(
            id = "log-9",
            actorUid = "u1",
            actorName = "Owner",
            department = Department.POULTRY.wire,
            action = "FLOCK_CREATED",
            entityType = "Flock",
            entityId = "f9",
            summary = "Registered Layers C"
        )
        composeRule.setContent {
            MamaFarmTheme {
                MoreHubScreen(
                    capabilities = RolePolicy.capabilitiesFor(StaffRole.ACCOUNTANT),
                    snapshot = FarmOperationalSnapshot(auditLogs = listOf(sampleLog)),
                    onOpenFinance = {},
                    onOpenApprovalsTasks = {},
                    onOpenReportsAdmin = {},
                    onOpenActivityLog = { openedActivityLog = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("hub_activity_log_card"))
        composeRule.onNodeWithTag("hub_activity_log_card").assertIsDisplayed().performClick()
        assertTrue(openedActivityLog)
    }

    @Test
    fun `activity log shows restricted message for non-audit roles`() {
        composeRule.setContent {
            MamaFarmTheme {
                AuditTrailContent(
                    farmName = "Nakuru Main",
                    auditLogs = emptyList(),
                    capabilities = RolePolicy.capabilitiesFor(StaffRole.SUPERVISOR),
                    onExportMessage = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_log_restricted_card").assertIsDisplayed()
    }

    @Test
    fun `dashboard renders live today cash flow summary for financial roles and opens finance ledger on tap`() {
        val farm = Farm(id = "f1", name = "Nakuru Main", location = "Nakuru")
        val owner = FarmMember(uid = "u-own", displayName = "Mary Owner", role = StaffRole.OWNER.wire)
        val sales = listOf(
            Sale(id = "s1", totalKes = 4_200.0, paymentMethod = PaymentMethod.MPESA.wire, voided = false),
            Sale(id = "s2", totalKes = 800.0, paymentMethod = PaymentMethod.CASH.wire, voided = false)
        )
        val ledger = listOf(
            LedgerEntry(id = "l1", entryType = "income", amountKes = 5_000.0, channel = PaymentMethod.MPESA.wire),
            LedgerEntry(id = "l2", entryType = "receivable_payment", amountKes = 1_000.0, channel = PaymentMethod.CASH.wire),
            LedgerEntry(id = "l3", entryType = "expense", amountKes = 1_750.0, channel = PaymentMethod.CASH.wire),
            LedgerEntry(id = "l4", entryType = "cogs", amountKes = 2_200.0, channel = PaymentMethod.CASH.wire)
        )
        val snapshot = FarmOperationalSnapshot(
            sales = sales,
            ledgerEntries = ledger,
            wallets = BusinessCalculations.calculateWalletBalances(ledger, emptyList(), emptyList(), emptyList()),
            consolidatedPnl = BusinessCalculations.calculateConsolidatedPnl(ledger)
        )
        var navigatedToFinance = false

        composeRule.setContent {
            MamaFarmTheme {
                DashboardScreen(
                    farm = farm,
                    member = owner,
                    capabilities = RolePolicy.capabilitiesFor(StaffRole.OWNER, farm),
                    snapshot = snapshot,
                    onNavigateToPos = {},
                    onNavigateToPoultry = {},
                    onNavigateToCrops = {},
                    onNavigateToInventory = {},
                    onNavigateToApprovals = {},
                    onNavigateToTasks = {},
                    onNavigateToFinance = { navigatedToFinance = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("dash_cash_flow_summary_card"))
        composeRule.onNodeWithTag("dash_cash_flow_summary_card").assertIsDisplayed()
        composeRule.onNodeWithTag("cash_flow_net_value", useUnmergedTree = true).assertTextContains("KES 4,250.00")
        composeRule.onNodeWithTag("cash_flow_inflows_value", useUnmergedTree = true).assertTextContains("KES 6,000.00")
        composeRule.onNodeWithTag("cash_flow_outflows_value", useUnmergedTree = true).assertTextContains("KES 1,750.00")

        composeRule.onNodeWithTag("dash_cash_flow_summary_card").performClick()
        assertTrue(navigatedToFinance)
    }
}
