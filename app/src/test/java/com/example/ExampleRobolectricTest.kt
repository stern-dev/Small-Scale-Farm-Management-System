package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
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
import com.example.domain.model.BirdType
import com.example.domain.model.CropCycle
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.FarmInvite
import com.example.domain.model.FarmMember
import com.example.domain.model.Flock
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.LedgerEntry
import com.example.domain.model.PaymentMethod
import com.example.domain.model.StaffRole
import com.example.domain.model.StockLocation
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.performTextReplacement
import com.example.ui.MamaFarmModuleScaffold
import com.example.ui.screens.ActiveRbacSummaryCard
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BirdHarvestDialog
import com.example.ui.screens.CropHarvestDialog
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EditManagerLimitsDialog
import com.example.ui.screens.EggCollectionDialog
import com.example.ui.screens.FeedIssueDialog
import com.example.ui.screens.ManagerLimitsPolicyCard
import com.example.ui.screens.PreRegisterStaffDialog
import com.example.ui.screens.WorkspaceSetupScreen
import com.example.ui.theme.MamaFarmTheme
import com.example.ui.viewmodel.FarmDataUiState
import com.example.ui.viewmodel.FarmOperationalSnapshot
import org.junit.Assert.assertEquals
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
        var capturedAuto = false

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
        composeRule.onNodeWithTag("crop_autotransfer_checkbox").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crop_harvest_submit_button").assertIsEnabled().performClick()
        assertEquals(200.0, capturedGross, 0.01)
        assertTrue(capturedAuto)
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

        // Switch to Cashier -> sees Retail POS & Retail Shop Stock, NOT Poultry/Crops
        activeMember = cashier
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dash_quick_pos").assertIsDisplayed()
        composeRule.onNodeWithText("Retail Sales").assertIsDisplayed()
        composeRule.onNodeWithText("Retail Shop Stock").assertIsDisplayed()
        composeRule.onNodeWithText("Poultry Flocks").assertDoesNotExist()
        composeRule.onNodeWithText("Active Crops").assertDoesNotExist()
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

        // Cashier opens More Hub -> Finance Contacts link opens Contacts, Reports card hidden
        composeRule.onNodeWithTag("nav_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hub_finance_card").assertIsDisplayed()
        composeRule.onNodeWithTag("hub_reports_card").assertDoesNotExist()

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
}
