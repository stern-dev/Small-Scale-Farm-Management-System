package com.example

import android.content.Context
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
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.WorkspaceSetupScreen
import com.example.ui.theme.MamaFarmTheme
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
}
