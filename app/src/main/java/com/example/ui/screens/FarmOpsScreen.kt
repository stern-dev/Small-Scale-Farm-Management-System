package com.example.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.ui.components.EmptyStateCard
import com.example.ui.viewmodel.FarmDataViewModel
import com.example.ui.viewmodel.FarmOperationalSnapshot

@Composable
fun FarmOpsScreen(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    initialTab: Int = 0,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    val canViewFarmOps = capabilities.canManagePoultry || capabilities.canManageCropsAndPlots || capabilities.canViewFinancials
    if (!canViewFarmOps) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            EmptyStateCard(
                icon = Icons.Default.Agriculture,
                title = "Farm Operations Restricted",
                description = "Poultry flocks, crop cycles, and land plots are accessible to Field Supervisors, Farm Managers, Accountants, and Owners."
            )
        }
        return
    }

    var activeTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    LaunchedEffect(initialTab) { activeTab = initialTab.coerceIn(0, 1) }

    val tabs = listOf("Poultry", "Crops")

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(title) },
                    modifier = Modifier.testTag("farmops_tab_$idx")
                )
            }
        }

        when (activeTab) {
            0 -> PoultryTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
            else -> CropsTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
        }
    }
}
