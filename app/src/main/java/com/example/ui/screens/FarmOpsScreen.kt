package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Egg
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.BirdType
import com.example.domain.model.CropCycle
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.FarmingSeason
import com.example.domain.model.Flock
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Plot
import com.example.domain.model.StockLocation
import com.example.ui.components.DropdownSelector
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FilterChipRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoTextStyle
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

    var activeTab by remember { mutableIntStateOf(initialTab) }
    LaunchedEffect(initialTab) { activeTab = initialTab }

    val tabs = listOf("Poultry", "Crops", "Plots & Seasons")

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
            1 -> CropsTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
            2 -> PlotsAndSeasonsTab(farm, member, capabilities, snapshot, isSubmitting, viewModel)
        }
    }
}

@Composable
private fun PoultryTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var showNewFlock by remember { mutableStateOf(false) }
    var eggFlock by remember { mutableStateOf<Flock?>(null) }
    var harvestFlock by remember { mutableStateOf<Flock?>(null) }
    var feedFlock by remember { mutableStateOf<Flock?>(null) }
    var healthFlock by remember { mutableStateOf<Flock?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Poultry Flocks",
                subtitle = "${snapshot.flocks.size} flock(s) tracked",
                actionLabel = if (capabilities.canManagePoultry) "+ New Flock" else null,
                onAction = if (capabilities.canManagePoultry) ({ showNewFlock = true }) else null
            )
        }

        if (snapshot.flocks.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Egg,
                    title = "No Poultry Flocks Yet",
                    description = "Register a flock (Layers, Broilers, or Kienyeji) to track daily egg trays, feed issuance, mortality, and cost per egg.",
                    actionLabel = if (capabilities.canManagePoultry) "Add First Flock" else null,
                    onAction = if (capabilities.canManagePoultry) ({ showNewFlock = true }) else null
                )
            }
        } else {
            items(snapshot.flocks, key = { it.id }) { flock ->
                val mortPct = BusinessCalculations.flockMortalityRatePercent(flock)
                val costPerEgg = BusinessCalculations.feedCostPerUsableEgg(flock)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(flock.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "${BirdType.fromWire(flock.birdType).label} • House: ${flock.houseName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                flock.status.uppercase(),
                                if (flock.status == "active") EmeraldPrimary else CrimsonError
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("Live Birds", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${flock.currentCount} / ${flock.initialCount}", style = MonoTextStyle.copy(fontWeight = FontWeight.Bold))
                            }
                            Column {
                                Text("Mortality", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "${flock.totalMortality} (${FormatUtils.formatPercent(mortPct)})",
                                    style = MonoTextStyle,
                                    color = if (mortPct > 5.0) CrimsonError else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Column {
                                Text("Usable Eggs", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${flock.totalEggsUsable} (${flock.totalEggsRejected} rej.)", style = MonoTextStyle, color = EmeraldPrimary)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "Feed Cost: ${FormatUtils.formatKes(flock.totalFeedCostKes)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Feed/Egg: ${FormatUtils.formatKes(costPerEgg)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = CobaltAccent
                            )
                        }
                        if (flock.totalBirdsHarvested > 0L || flock.birdType != BirdType.LAYERS.wire) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "Harvested: ${flock.totalBirdsHarvested} birds",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EmeraldPrimary
                                )
                                Text(
                                    "Meat Yield: ${FormatUtils.formatQty(flock.totalMeatYieldKg, "kg")}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        if (capabilities.canManagePoultry && flock.status == "active") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { eggFlock = flock },
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("flock_eggs_${flock.id}")
                                    ) {
                                        Text("Eggs")
                                    }
                                    Button(
                                        onClick = { harvestFlock = flock },
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("flock_harvest_${flock.id}")
                                    ) {
                                        Text("Harvest")
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { feedFlock = flock },
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("flock_feed_${flock.id}")
                                    ) {
                                        Text("Feed")
                                    }
                                    OutlinedButton(
                                        onClick = { healthFlock = flock },
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("flock_health_${flock.id}")
                                    ) {
                                        Text("Health")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (snapshot.poultryLogs.isNotEmpty()) {
            item {
                SectionHeader(title = "Recent Poultry Activity")
            }
            items(snapshot.poultryLogs.take(15), key = { it.id }) { log ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${log.flockName} • ${log.logType.replace('_', ' ').uppercase()}", style = MaterialTheme.typography.labelMedium)
                            val detail = when (log.logType) {
                                "egg_collection" -> "Usable: ${log.usableEggs}, Rejected: ${log.eggsRejected}" +
                                    if (log.autoTransferredToRetail) " • -> Retail Shop" else ""
                                "bird_harvest" -> "Harvested ${log.birdsHarvested} bird(s) (${log.dressedWeightKg} kg) • Alloc Cost ${FormatUtils.formatKes(log.costKes)}" +
                                    if (log.autoTransferredToRetail) " • -> Retail Shop" else ""
                                "feed_issue" -> {
                                    val src = log.feedSourceLocation?.let { " from ${StockLocation.fromWire(it).label}" } ?: ""
                                    "Issued qty ${log.feedQty}$src • Cost ${FormatUtils.formatKes(log.costKes)}"
                                }
                                "mortality" -> "Mortality: ${log.mortalityCount} birds"
                                else -> "Treatment cost ${FormatUtils.formatKes(log.costKes)}"
                            }
                            Text(detail, style = MaterialTheme.typography.bodySmall)
                            if (log.notes.isNotBlank()) {
                                Text(log.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showNewFlock) {
        val produceOptions = remember(snapshot.inventory) {
            snapshot.inventory.filter {
                it.category == InventoryCategory.EGGS.wire || it.category == InventoryCategory.MEAT.wire
            }
        }
        NewFlockDialog(
            produceItems = produceOptions,
            isSubmitting = isSubmitting,
            onDismiss = { showNewFlock = false },
            onSubmit = { name, type, house, count, cost, postExp, method, code, defaultProduceId ->
                viewModel.createFlock(farm, member, name, type, house, count, cost, postExp, method, code, defaultProduceId)
                showNewFlock = false
            }
        )
    }

    eggFlock?.let { flock ->
        EggCollectionDialog(
            flock = flock,
            eggItems = snapshot.inventory.filter { it.category == InventoryCategory.EGGS.wire },
            isSubmitting = isSubmitting,
            onDismiss = { eggFlock = null },
            onSubmit = { collected, rejected, itemId, creditQty, autoTransfer, notes ->
                viewModel.recordEggProduction(farm, member, flock.id, collected, rejected, itemId, creditQty, autoTransfer, notes)
                eggFlock = null
            }
        )
    }

    harvestFlock?.let { flock ->
        BirdHarvestDialog(
            flock = flock,
            meatItems = snapshot.inventory.filter { it.category == InventoryCategory.MEAT.wire },
            isSubmitting = isSubmitting,
            onDismiss = { harvestFlock = null },
            onSubmit = { birdsHarvested, dressedWeightKg, itemId, creditQty, autoTransfer, notes ->
                viewModel.recordBirdHarvest(farm, member, flock.id, birdsHarvested, dressedWeightKg, itemId, creditQty, autoTransfer, notes)
                harvestFlock = null
            }
        )
    }

    feedFlock?.let { flock ->
        FeedIssueDialog(
            flock = flock,
            inventory = snapshot.inventory,
            isSubmitting = isSubmitting,
            onDismiss = { feedFlock = null },
            onSubmit = { itemId, loc, qty, notes ->
                viewModel.recordFeedIssue(farm, member, flock.id, itemId, loc, qty, notes)
                feedFlock = null
            }
        )
    }

    healthFlock?.let { flock ->
        MortalityHealthDialog(
            flock = flock,
            isSubmitting = isSubmitting,
            onDismiss = { healthFlock = null },
            onSubmit = { isMort, count, cost, method, code, notes ->
                viewModel.recordMortalityOrHealth(farm, member, flock.id, isMort, count, cost, method, code, notes)
                healthFlock = null
            }
        )
    }
}

@Composable
private fun CropsTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var showPlantDialog by remember { mutableStateOf(false) }
    var inputCrop by remember { mutableStateOf<CropCycle?>(null) }
    var harvestCrop by remember { mutableStateOf<CropCycle?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Crop Cycles",
                subtitle = "${snapshot.crops.size} crop cycle(s)",
                actionLabel = if (capabilities.canManageCropsAndPlots) "+ Plant Crop" else null,
                onAction = if (capabilities.canManageCropsAndPlots) ({ showPlantDialog = true }) else null
            )
        }

        if (snapshot.crops.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Agriculture,
                    title = "No Crop Cycles Active",
                    description = "Register at least one Plot & Farming Season in the next tab, then plant a crop cycle to track inputs, labor, harvests, and unit yield cost.",
                    actionLabel = if (capabilities.canManageCropsAndPlots) "Plant Crop" else null,
                    onAction = if (capabilities.canManageCropsAndPlots) ({ showPlantDialog = true }) else null
                )
            }
        } else {
            items(snapshot.crops, key = { it.id }) { crop ->
                val unitCost = BusinessCalculations.cropCostPerUsableUnit(crop)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${crop.cropName}${if (crop.variety.isNotBlank()) " (${crop.variety})" else ""}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Plot: ${crop.plotName} • Season: ${crop.seasonName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(crop.status.uppercase(), EmeraldPrimary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("Accumulated Cost", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(FormatUtils.formatKes(crop.accumulatedCostKes), style = MonoTextStyle.copy(fontWeight = FontWeight.Bold))
                            }
                            Column {
                                Text("Usable / Loss", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${crop.usableYieldQty} / ${crop.harvestedLossQty}", style = MonoTextStyle)
                            }
                            Column {
                                Text("Cost / Unit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(FormatUtils.formatKes(unitCost), style = MonoTextStyle, color = CobaltAccent)
                            }
                        }
                        if (capabilities.canManageCropsAndPlots && crop.status != "closed") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { inputCrop = crop },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                ) {
                                    Text("Input / Labor")
                                }
                                Button(
                                    onClick = { harvestCrop = crop },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                                ) {
                                    Text("Harvest")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (snapshot.cropActivities.isNotEmpty()) {
            item { SectionHeader(title = "Recent Crop Activities") }
            items(snapshot.cropActivities.take(15), key = { it.id }) { act ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${act.cropName} • ${act.activityType.replace('_', ' ').uppercase()}", style = MaterialTheme.typography.labelMedium)
                        val summary = if (act.activityType == "harvest") {
                            "Usable ${act.usableYieldQty}, Loss ${act.harvestLossQty} • Grade ${act.qualityGrade.ifBlank { "A" }}" +
                                if (act.autoTransferredToRetail) " • -> Retail Shop" else ""
                        } else {
                            val srcLabel = act.sourceLocation?.let { " from ${StockLocation.fromWire(it).label}" } ?: ""
                            "Qty ${act.quantityUsed}$srcLabel • Cost ${FormatUtils.formatKes(act.costKes)}"
                        }
                        Text(summary, style = MaterialTheme.typography.bodySmall)
                        if (act.notes.isNotBlank()) {
                            Text(act.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showPlantDialog) {
        PlantCropDialog(
            plots = snapshot.plots,
            seasons = snapshot.seasons,
            produceItems = snapshot.inventory.filter { it.category == InventoryCategory.CROP_PRODUCE.wire },
            isSubmitting = isSubmitting,
            onDismiss = { showPlantDialog = false },
            onSubmit = { name, variety, plot, season, planted, expected, produceItemId ->
                viewModel.plantCrop(farm, member, name, variety, plot, season, planted, expected, produceItemId)
                showPlantDialog = false
            }
        )
    }

    inputCrop?.let { crop ->
        CropInputLaborDialog(
            crop = crop,
            inventory = snapshot.inventory,
            isSubmitting = isSubmitting,
            onDismiss = { inputCrop = null },
            onSubmit = { itemId, loc, qty, laborKes, method, code, notes ->
                viewModel.recordCropInputOrLabor(farm, member, crop.id, itemId, loc, qty, laborKes, method, code, notes)
                inputCrop = null
            }
        )
    }

    harvestCrop?.let { crop ->
        CropHarvestDialog(
            crop = crop,
            produceItems = snapshot.inventory.filter { it.category == InventoryCategory.CROP_PRODUCE.wire },
            isSubmitting = isSubmitting,
            onDismiss = { harvestCrop = null },
            onSubmit = { itemId, gross, loss, grade, releasePlot, autoTransfer, notes ->
                viewModel.recordCropHarvest(farm, member, crop.id, itemId, gross, loss, grade, releasePlot, autoTransfer, notes)
                harvestCrop = null
            }
        )
    }
}

@Composable
private fun PlotsAndSeasonsTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    var showNewPlot by remember { mutableStateOf(false) }
    var showNewSeason by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Land & Plots",
                subtitle = "Total: ${snapshot.plots.sumOf { it.acreage }} acres across ${snapshot.plots.size} plots",
                actionLabel = if (capabilities.canManageCropsAndPlots) "+ Add Plot" else null,
                onAction = if (capabilities.canManageCropsAndPlots) ({ showNewPlot = true }) else null
            )
        }
        if (snapshot.plots.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Landscape,
                    title = "No Land Plots Registered",
                    description = "Register blocks or greenhouses with acreage, soil type, and irrigation source.",
                    actionLabel = if (capabilities.canManageCropsAndPlots) "Add Plot" else null,
                    onAction = if (capabilities.canManageCropsAndPlots) ({ showNewPlot = true }) else null
                )
            }
        } else {
            items(snapshot.plots, key = { it.id }) { plot ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(plot.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "${plot.acreage} acres • Soil: ${plot.soilType.ifBlank { "Loam" }} • Irrigation: ${plot.irrigationSource.ifBlank { "Rainfed" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            plot.status.uppercase(),
                            if (plot.status == "available") EmeraldPrimary else AmberWarning
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Farming Seasons",
                subtitle = "Long rains, short rains, or greenhouse schedules",
                actionLabel = if (capabilities.canManageCropsAndPlots) "+ Season" else null,
                onAction = if (capabilities.canManageCropsAndPlots) ({ showNewSeason = true }) else null
            )
        }
        if (snapshot.seasons.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Add,
                    title = "No Seasons Configured",
                    description = "Create a farming season (e.g., 2026 Long Rains) before planting crops.",
                    actionLabel = if (capabilities.canManageCropsAndPlots) "Create Season" else null,
                    onAction = if (capabilities.canManageCropsAndPlots) ({ showNewSeason = true }) else null
                )
            }
        } else {
            items(snapshot.seasons, key = { it.id }) { season ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(season.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${season.startDateLabel} -> ${season.endDateLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(season.status.uppercase(), EmeraldPrimary)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showNewPlot) {
        var name by remember { mutableStateOf("") }
        var acreage by remember { mutableStateOf("") }
        var soil by remember { mutableStateOf("") }
        var irrigation by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewPlot = false },
            title = { Text("Register Land Plot") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Plot Name") }, singleLine = true)
                    OutlinedTextField(
                        value = acreage, onValueChange = { acreage = it },
                        label = { Text("Acreage (acres)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(value = soil, onValueChange = { soil = it }, label = { Text("Soil Type") }, singleLine = true)
                    OutlinedTextField(value = irrigation, onValueChange = { irrigation = it }, label = { Text("Irrigation Source") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createPlot(farm, member, name, acreage.toDoubleOrNull() ?: 0.0, soil, irrigation)
                        showNewPlot = false
                    },
                    enabled = !isSubmitting && name.isNotBlank() && (acreage.toDoubleOrNull() ?: 0.0) > 0.0
                ) { Text("Save Plot") }
            },
            dismissButton = { TextButton(onClick = { showNewPlot = false }) { Text("Cancel") } }
        )
    }

    if (showNewSeason) {
        var name by remember { mutableStateOf("") }
        var start by remember { mutableStateOf("Mar 2026") }
        var end by remember { mutableStateOf("Aug 2026") }
        AlertDialog(
            onDismissRequest = { showNewSeason = false },
            title = { Text("Create Farming Season") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Season Name") }, singleLine = true)
                    OutlinedTextField(value = start, onValueChange = { start = it }, label = { Text("Start Window") }, singleLine = true)
                    OutlinedTextField(value = end, onValueChange = { end = it }, label = { Text("End Window") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createSeason(farm, member, name, start, end)
                        showNewSeason = false
                    },
                    enabled = !isSubmitting && name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewSeason = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun NewFlockDialog(
    produceItems: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, BirdType, String, Long, Double, Boolean, PaymentMethod, String?, String?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var birdType by remember { mutableStateOf(BirdType.LAYERS) }
    var house by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("0") }
    var defaultProduce by remember { mutableStateOf<InventoryItem?>(null) }
    var recordExpense by remember { mutableStateOf(false) }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var mpesaCode by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Poultry Flock") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Flock Name") }, singleLine = true)
                FilterChipRow(BirdType.entries, birdType, { it.label }, { birdType = it })
                OutlinedTextField(value = house, onValueChange = { house = it }, label = { Text("Poultry House / Pen") }, singleLine = true)
                OutlinedTextField(
                    value = count, onValueChange = { count = it },
                    label = { Text("Initial Bird Count") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = cost, onValueChange = { cost = it },
                    label = { Text("Acquisition Cost (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                if (produceItems.isNotEmpty()) {
                    DropdownSelector(
                        label = "Default Produce SKU (optional)",
                        options = listOf<InventoryItem?>(null) + produceItems,
                        selected = defaultProduce,
                        itemLabel = { it?.let { "${it.name} (${it.unit})" } ?: "Assign later at harvest" },
                        onSelected = { defaultProduce = it }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = recordExpense, onCheckedChange = { recordExpense = it })
                    Text("Post acquisition cost to Ledger")
                }
                if (recordExpense) {
                    FilterChipRow(listOf(PaymentMethod.CASH, PaymentMethod.MPESA, PaymentMethod.BANK), method, { it.label }, { method = it })
                    if (method == PaymentMethod.MPESA) {
                        OutlinedTextField(value = mpesaCode, onValueChange = { mpesaCode = it }, label = { Text("M-Pesa Code") }, singleLine = true)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        name, birdType, house,
                        count.toLongOrNull() ?: 0L,
                        cost.toDoubleOrNull() ?: 0.0,
                        recordExpense, method, mpesaCode, defaultProduce?.id
                    )
                },
                enabled = !isSubmitting && name.isNotBlank() && house.isNotBlank() && (count.toLongOrNull() ?: 0L) > 0L
            ) { Text("Create Flock") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun EggCollectionDialog(
    flock: Flock,
    eggItems: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Long, Long, String?, Double, Boolean, String) -> Unit
) {
    var collected by remember { mutableStateOf("") }
    var rejected by remember { mutableStateOf("0") }
    var targetItem by remember(flock.id, eggItems) {
        mutableStateOf(
            eggItems.firstOrNull { it.id == flock.defaultProduceItemId } ?: eggItems.firstOrNull()
        )
    }
    var creditQty by remember { mutableStateOf("") }
    var autoTransferToRetail by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    val colVal = collected.toLongOrNull() ?: 0L
    val rejVal = rejected.toLongOrNull() ?: 0L
    val usableEggs = (colVal - rejVal).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Eggs — ${flock.name}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = collected, onValueChange = { collected = it },
                    label = { Text("Gross Eggs Collected (pcs)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.testTag("egg_collected_input")
                )
                OutlinedTextField(
                    value = rejected, onValueChange = { rejected = it },
                    label = { Text("Damaged / Rejected Eggs (pcs)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.testTag("egg_rejected_input")
                )
                if (colVal > 0L && rejVal in 0L..colVal) {
                    Text(
                        "Usable Eggs: $usableEggs pcs",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary
                    )
                }
                if (eggItems.isNotEmpty()) {
                    DropdownSelector(
                        label = "Credit Usable Eggs to Inventory",
                        options = listOf<InventoryItem?>(null) + eggItems,
                        selected = targetItem,
                        itemLabel = { it?.let { "${it.name} (${it.unit})" } ?: "Do not credit inventory" },
                        onSelected = {
                            targetItem = it
                            if (it == null) autoTransferToRetail = false
                        }
                    )
                    if (targetItem != null) {
                        OutlinedTextField(
                            value = creditQty, onValueChange = { creditQty = it },
                            label = { Text("Quantity in ${targetItem?.unit ?: "units"} (e.g. trays or pcs)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.testTag("egg_credit_qty_input")
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = autoTransferToRetail,
                                onCheckedChange = { autoTransferToRetail = it },
                                enabled = usableEggs > 0L,
                                modifier = Modifier.testTag("egg_autotransfer_checkbox")
                            )
                            Text("Auto-transfer usable eggs to Retail Shop")
                        }
                    }
                } else {
                    Text(
                        "Tip: Create an Egg SKU (Category: Eggs) in Inventory to auto-credit usable eggs into Poultry stock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberWarning
                    )
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
            }
        },
        confirmButton = {
            val crQty = creditQty.toDoubleOrNull() ?: 0.0
            val validTarget = targetItem == null || crQty > 0.0 || usableEggs == 0L
            Button(
                onClick = { onSubmit(colVal, rejVal, targetItem?.id, crQty, autoTransferToRetail, notes) },
                enabled = !isSubmitting && colVal > 0L && rejVal in 0L..colVal && validTarget,
                modifier = Modifier.testTag("egg_submit_button")
            ) { Text("Record Production") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun BirdHarvestDialog(
    flock: Flock,
    meatItems: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Long, Double, String?, Double, Boolean, String) -> Unit
) {
    var birdsInput by remember { mutableStateOf("") }
    var weightInput by remember { mutableStateOf("") }
    var targetItem by remember(flock.id, meatItems) {
        mutableStateOf(
            meatItems.firstOrNull { it.id == flock.defaultProduceItemId } ?: meatItems.firstOrNull()
        )
    }
    var creditQtyInput by remember { mutableStateOf("") }
    var autoTransferToRetail by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    val birdsVal = birdsInput.toLongOrNull() ?: 0L
    val weightVal = weightInput.toDoubleOrNull() ?: 0.0
    val creditVal = creditQtyInput.toDoubleOrNull() ?: 0.0
    val allocatedCost = BusinessCalculations.allocatedFlockHarvestCostKes(flock, birdsVal)
    val estimatedUnitCost = if (creditVal > 0.0 && allocatedCost > 0.0) {
        BusinessCalculations.roundCurrency(allocatedCost / creditVal)
    } else 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Harvest Birds — ${flock.name}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Live Birds Available: ${flock.currentCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = birdsInput, onValueChange = { birdsInput = it },
                    label = { Text("Birds to Harvest (Max ${flock.currentCount})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.testTag("bird_harvest_count_input")
                )
                OutlinedTextField(
                    value = weightInput, onValueChange = { weightInput = it },
                    label = { Text("Dressed Meat Yield (kg)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("bird_harvest_weight_input")
                )
                if (meatItems.isNotEmpty()) {
                    DropdownSelector(
                        label = "Target Poultry Meat SKU",
                        options = listOf<InventoryItem?>(null) + meatItems,
                        selected = targetItem,
                        itemLabel = { it?.let { "${it.name} (${it.unit})" } ?: "Do not stock into inventory" },
                        onSelected = {
                            targetItem = it
                            if (it == null) autoTransferToRetail = false
                        }
                    )
                    if (targetItem != null) {
                        OutlinedTextField(
                            value = creditQtyInput, onValueChange = { creditQtyInput = it },
                            label = { Text("Inventory Credit Qty (${targetItem?.unit ?: "units"})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.testTag("bird_harvest_credit_qty_input")
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = autoTransferToRetail,
                                onCheckedChange = { autoTransferToRetail = it },
                                modifier = Modifier.testTag("bird_harvest_autotransfer_checkbox")
                            )
                            Text("Auto-transfer harvested meat to Retail Shop")
                        }
                    }
                } else {
                    Text(
                        "Tip: Create a Poultry Meat SKU (Category: Poultry Meat) in Inventory to stock & sell dressed meat in Retail POS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberWarning
                    )
                }
                if (birdsVal in 1L..flock.currentCount) {
                    Surface(
                        color = CobaltAccent.copy(alpha = 0.10f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "Allocated Batch Cost: ${FormatUtils.formatKes(allocatedCost)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = CobaltAccent
                            )
                            if (targetItem != null && creditVal > 0.0) {
                                Text(
                                    "Stock Valuation Cost: ${FormatUtils.formatKes(estimatedUnitCost)} / ${targetItem?.unit ?: "unit"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EmeraldPrimary
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Harvest Notes") })
            }
        },
        confirmButton = {
            val validBirds = birdsVal in 1L..flock.currentCount
            val validWeight = weightVal >= 0.0
            val validTarget = targetItem == null || creditVal > 0.0
            Button(
                onClick = { onSubmit(birdsVal, weightVal, targetItem?.id, creditVal, autoTransferToRetail, notes) },
                enabled = !isSubmitting && validBirds && validWeight && validTarget,
                modifier = Modifier.testTag("bird_harvest_submit_button")
            ) { Text("Record Harvest") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun FeedIssueDialog(
    flock: Flock,
    inventory: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, StockLocation, Double, String) -> Unit
) {
    val feedOptions = remember(inventory) {
        inventory.filter {
            it.category == InventoryCategory.FEED.wire || it.category == InventoryCategory.CROP_PRODUCE.wire
        }.ifEmpty { inventory }
    }
    var selectedItem by remember(feedOptions) { mutableStateOf(feedOptions.firstOrNull()) }
    var location by remember(selectedItem) {
        val item = selectedItem
        mutableStateOf(
            if (item != null && item.category == InventoryCategory.CROP_PRODUCE.wire && item.cropQty > 0.0) {
                StockLocation.CROPS
            } else {
                StockLocation.POULTRY
            }
        )
    }
    var qty by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Issue Feed — ${flock.name}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownSelector(
                    label = "Feed or Homegrown Crop SKU",
                    options = feedOptions,
                    selected = selectedItem,
                    itemLabel = { "${it.name} (Poultry ${it.poultryQty} / Central ${it.centralStoreQty} / Crop ${it.cropQty} ${it.unit})" },
                    onSelected = { item ->
                        selectedItem = item
                        if (item.category == InventoryCategory.CROP_PRODUCE.wire && item.cropQty > 0.0) {
                            location = StockLocation.CROPS
                        }
                    }
                )
                FilterChipRow(
                    listOf(StockLocation.POULTRY, StockLocation.CENTRAL_STORE, StockLocation.CROPS),
                    location,
                    { it.label },
                    { location = it }
                )
                if (location == StockLocation.CROPS) {
                    Surface(
                        color = EmeraldPrimary.copy(alpha = 0.12f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.testTag("feed_internal_transfer_banner")
                    ) {
                        Text(
                            "Internal Crop -> Poultry Feed transfer: updates flock feed cost from Crop Store valuation without duplicating consolidated expenses.",
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldPrimary,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                val avail = selectedItem?.qtyIn(location) ?: 0.0
                OutlinedTextField(
                    value = qty, onValueChange = { qty = it },
                    label = { Text("Quantity (Avail: $avail ${selectedItem?.unit ?: "units"})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("feed_qty_input")
                )
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
            }
        },
        confirmButton = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val avail = selectedItem?.qtyIn(location) ?: 0.0
            Button(
                onClick = { selectedItem?.let { onSubmit(it.id, location, q, notes) } },
                enabled = !isSubmitting && selectedItem != null && q > 0.0 && q <= avail,
                modifier = Modifier.testTag("feed_submit_button")
            ) { Text("Issue Feed") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun MortalityHealthDialog(
    flock: Flock,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Boolean, Long, Double, PaymentMethod, String?, String) -> Unit
) {
    var isMortality by remember { mutableStateOf(true) }
    var count by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var mpesaCode by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mortality / Health — ${flock.name}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChipRow(listOf(true, false), isMortality, { if (it) "Mortality" else "Vet / Health" }, { isMortality = it })
                if (isMortality) {
                    OutlinedTextField(
                        value = count, onValueChange = { count = it },
                        label = { Text("Mortality Bird Count (Max ${flock.currentCount})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                } else {
                    OutlinedTextField(
                        value = cost, onValueChange = { cost = it },
                        label = { Text("Treatment Cost (KES)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    FilterChipRow(listOf(PaymentMethod.CASH, PaymentMethod.MPESA, PaymentMethod.BANK), method, { it.label }, { method = it })
                    if (method == PaymentMethod.MPESA) {
                        OutlinedTextField(value = mpesaCode, onValueChange = { mpesaCode = it }, label = { Text("M-Pesa Code") }, singleLine = true)
                    }
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Observation / Vaccine / Reason") })
            }
        },
        confirmButton = {
            val c = count.toLongOrNull() ?: 0L
            val costVal = cost.toDoubleOrNull() ?: 0.0
            val valid = if (isMortality) c in 1L..flock.currentCount else costVal >= 0.0
            Button(
                onClick = { onSubmit(isMortality, c, costVal, method, mpesaCode, notes) },
                enabled = !isSubmitting && valid
            ) { Text("Save Log") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PlantCropDialog(
    plots: List<Plot>,
    seasons: List<FarmingSeason>,
    produceItems: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, Plot, FarmingSeason, String, String, String?) -> Unit
) {
    var cropName by remember { mutableStateOf("") }
    var variety by remember { mutableStateOf("") }
    var selectedPlot by remember { mutableStateOf(plots.firstOrNull()) }
    var selectedSeason by remember { mutableStateOf(seasons.firstOrNull()) }
    var targetProduce by remember { mutableStateOf<InventoryItem?>(null) }
    var planted by remember { mutableStateOf("Mar 2026") }
    var expected by remember { mutableStateOf("Jul 2026") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Plant Crop Cycle") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = cropName, onValueChange = { cropName = it }, label = { Text("Crop Name (e.g. Sukuma Wiki)") }, singleLine = true)
                OutlinedTextField(value = variety, onValueChange = { variety = it }, label = { Text("Variety") }, singleLine = true)
                DropdownSelector("Plot", plots, selectedPlot, { "${it.name} (${it.acreage} ac • ${it.status})" }, { selectedPlot = it })
                DropdownSelector("Farming Season", seasons, selectedSeason, { it.name }, { selectedSeason = it })
                if (produceItems.isNotEmpty()) {
                    DropdownSelector(
                        label = "Target Produce SKU (optional)",
                        options = listOf<InventoryItem?>(null) + produceItems,
                        selected = targetProduce,
                        itemLabel = { it?.let { "${it.name} (${it.unit})" } ?: "Assign later at harvest" },
                        onSelected = { targetProduce = it }
                    )
                }
                OutlinedTextField(value = planted, onValueChange = { planted = it }, label = { Text("Planted Date") }, singleLine = true)
                OutlinedTextField(value = expected, onValueChange = { expected = it }, label = { Text("Expected Harvest") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (selectedPlot != null && selectedSeason != null) {
                        onSubmit(cropName, variety, selectedPlot!!, selectedSeason!!, planted, expected, targetProduce?.id)
                    }
                },
                enabled = !isSubmitting && cropName.isNotBlank() && selectedPlot != null && selectedSeason != null
            ) { Text("Plant Crop") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CropInputLaborDialog(
    crop: CropCycle,
    inventory: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String?, StockLocation, Double, Double, PaymentMethod, String?, String) -> Unit
) {
    val inputs = remember(inventory) { inventory.filter { it.category == InventoryCategory.INPUTS.wire }.ifEmpty { inventory } }
    var isInput by remember { mutableStateOf(true) }
    var selectedItem by remember { mutableStateOf(inputs.firstOrNull()) }
    var loc by remember { mutableStateOf(StockLocation.CROPS) }
    var qty by remember { mutableStateOf("") }
    var laborKes by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var mpesaCode by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Crop Input / Labor — ${crop.cropName}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChipRow(listOf(true, false), isInput, { if (it) "Inventory Input" else "Field Labor" }, { isInput = it })
                if (isInput) {
                    DropdownSelector("Input SKU", inputs, selectedItem, { "${it.name} (Crops ${it.cropQty} / Central ${it.centralStoreQty})" }, { selectedItem = it })
                    FilterChipRow(listOf(StockLocation.CROPS, StockLocation.CENTRAL_STORE), loc, { it.label }, { loc = it })
                    OutlinedTextField(
                        value = qty, onValueChange = { qty = it },
                        label = { Text("Quantity Used (${selectedItem?.unit ?: ""})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                } else {
                    OutlinedTextField(
                        value = laborKes, onValueChange = { laborKes = it },
                        label = { Text("Labor Cost (KES)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    FilterChipRow(listOf(PaymentMethod.CASH, PaymentMethod.MPESA, PaymentMethod.BANK), method, { it.label }, { method = it })
                    if (method == PaymentMethod.MPESA) {
                        OutlinedTextField(value = mpesaCode, onValueChange = { mpesaCode = it }, label = { Text("M-Pesa Code") }, singleLine = true)
                    }
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
            }
        },
        confirmButton = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val l = laborKes.toDoubleOrNull() ?: 0.0
            val valid = if (isInput) selectedItem != null && q > 0.0 else l > 0.0
            Button(
                onClick = { onSubmit(if (isInput) selectedItem?.id else null, loc, q, l, method, mpesaCode, notes) },
                enabled = !isSubmitting && valid
            ) { Text("Record") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun CropHarvestDialog(
    crop: CropCycle,
    produceItems: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, Double, Double, String, Boolean, Boolean, String) -> Unit
) {
    var selectedItem by remember(crop.id, produceItems) {
        mutableStateOf(
            produceItems.firstOrNull { it.id == crop.produceInventoryItemId } ?: produceItems.firstOrNull()
        )
    }
    var gross by remember { mutableStateOf("") }
    var loss by remember { mutableStateOf("0") }
    var grade by remember { mutableStateOf("Grade A") }
    var releasePlot by remember { mutableStateOf(false) }
    var autoTransferToRetail by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    val g = gross.toDoubleOrNull() ?: 0.0
    val l = loss.toDoubleOrNull() ?: 0.0
    val usable = (g - l).coerceAtLeast(0.0)
    val estUnitCost = if (usable > 0.0 && crop.accumulatedCostKes > 0.0) {
        BusinessCalculations.roundCurrency(crop.accumulatedCostKes / usable)
    } else 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Harvest — ${crop.cropName}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (produceItems.isEmpty()) {
                    Text(
                        "Create a Crop Produce SKU (Category: Crop Produce) in Inventory first so harvest quantities can be valued and stocked.",
                        color = CrimsonError,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    DropdownSelector("Target Produce Inventory SKU", produceItems, selectedItem, { "${it.name} (${it.unit})" }, { selectedItem = it })
                }
                OutlinedTextField(
                    value = gross, onValueChange = { gross = it },
                    label = { Text("Gross Harvest Qty") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("crop_harvest_gross_input")
                )
                OutlinedTextField(
                    value = loss, onValueChange = { loss = it },
                    label = { Text("Damaged / Spoilage Loss Qty") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("crop_harvest_loss_input")
                )
                if (usable > 0.0 && selectedItem != null) {
                    Text(
                        "Usable Yield: ${FormatUtils.formatQty(usable, selectedItem!!.unit)} • Est. Cost ${FormatUtils.formatKes(estUnitCost)}/${selectedItem!!.unit}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary
                    )
                }
                OutlinedTextField(value = grade, onValueChange = { grade = it }, label = { Text("Quality Grade") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = autoTransferToRetail,
                        onCheckedChange = { autoTransferToRetail = it },
                        enabled = selectedItem != null && usable > 0.0,
                        modifier = Modifier.testTag("crop_autotransfer_checkbox")
                    )
                    Text("Auto-transfer usable produce to Retail Shop")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = releasePlot, onCheckedChange = { releasePlot = it })
                    Text("Close crop cycle & release plot")
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Harvest Notes") })
            }
        },
        confirmButton = {
            Button(
                onClick = { selectedItem?.let { onSubmit(it.id, g, l, grade, releasePlot, autoTransferToRetail, notes) } },
                enabled = !isSubmitting && selectedItem != null && g > 0.0 && l in 0.0..g,
                modifier = Modifier.testTag("crop_harvest_submit_button")
            ) { Text("Save Harvest") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
