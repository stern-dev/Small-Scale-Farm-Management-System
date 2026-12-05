package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.CropActivity
import com.example.domain.model.CropCycle
import com.example.domain.model.CropStage
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.FarmingSeason
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Plot
import com.example.domain.model.StockLocation
import com.example.domain.model.TransferReason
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

enum class CropSubView(val label: String) {
    CYCLES("Cycles"),
    PLOTS("Plots"),
    HARVESTS("Harvests")
}

private enum class CropActionKind {
    HARVEST,
    INPUT_LABOR
}

@Composable
internal fun CropsTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    CropManagementContent(
        crops = snapshot.crops,
        plots = snapshot.plots,
        seasons = snapshot.seasons,
        cropActivities = snapshot.cropActivities,
        inventory = snapshot.inventory,
        capabilities = capabilities,
        isSubmitting = isSubmitting,
        onCreatePlot = { name, acreage, soil, irrigation ->
            viewModel.createPlot(farm, member, name, acreage, soil, irrigation)
        },
        onCreateSeason = { name, start, end ->
            viewModel.createSeason(farm, member, name, start, end)
        },
        onPlantCrop = { name, variety, plot, season, planted, expected, produceItemId ->
            viewModel.plantCrop(farm, member, name, variety, plot, season, planted, expected, produceItemId)
        },
        onUpdateStage = { crop, stage ->
            viewModel.updateCropGrowthStage(farm, member, crop, stage)
        },
        onRecordInputOrLabor = { cropId, itemId, loc, qty, laborKes, method, code, notes ->
            viewModel.recordCropInputOrLabor(farm, member, cropId, itemId, loc, qty, laborKes, method, code, notes)
        },
        onRecordHarvest = { cropId, itemId, gross, loss, grade, releasePlot, autoTransfer, notes ->
            viewModel.recordCropHarvest(farm, member, cropId, itemId, gross, loss, grade, releasePlot, autoTransfer, notes)
        },
        onTransferCropStock = { itemId, dest, qty, reason, notes ->
            viewModel.transferStock(farm, member, itemId, StockLocation.CROPS, dest, qty, notes, reason)
        }
    )
}

@Composable
fun CropManagementContent(
    crops: List<CropCycle>,
    plots: List<Plot>,
    seasons: List<FarmingSeason>,
    cropActivities: List<CropActivity>,
    inventory: List<InventoryItem>,
    capabilities: RoleCapabilities,
    isSubmitting: Boolean,
    onCreatePlot: (String, Double, String, String) -> Unit,
    onCreateSeason: (String, String, String) -> Unit,
    onPlantCrop: (String, String, Plot, FarmingSeason, String, String, String?) -> Unit,
    onUpdateStage: (CropCycle, CropStage) -> Unit,
    onRecordInputOrLabor: (String, String?, StockLocation, Double, Double, PaymentMethod, String?, String) -> Unit,
    onRecordHarvest: (String, String, Double, Double, String, Boolean, Boolean, String) -> Unit,
    onTransferCropStock: (String, StockLocation, Double, TransferReason, String) -> Unit
) {
    var activeSubView by remember { mutableStateOf(CropSubView.CYCLES) }
    var selectedCropFilterId by remember { mutableStateOf<String?>(null) }

    var showPlantDialog by remember { mutableStateOf(false) }
    var preselectedPlotForPlant by remember { mutableStateOf<Plot?>(null) }
    var showNewPlot by remember { mutableStateOf(false) }
    var showNewSeason by remember { mutableStateOf(false) }
    var stageCrop by remember { mutableStateOf<CropCycle?>(null) }
    var inputCrop by remember { mutableStateOf<CropCycle?>(null) }
    var harvestCrop by remember { mutableStateOf<CropCycle?>(null) }
    var transferItem by remember { mutableStateOf<InventoryItem?>(null) }
    var pickerAction by remember { mutableStateOf<CropActionKind?>(null) }

    val openCrops = remember(crops) { crops.filter { it.status != CropStage.CLOSED.wire } }
    val selectedCropFilter = remember(crops, selectedCropFilterId) {
        crops.firstOrNull { it.id == selectedCropFilterId }
    }

    val openActionForCrop: (CropCycle, CropActionKind) -> Unit = { crop, kind ->
        when (kind) {
            CropActionKind.HARVEST -> harvestCrop = crop
            CropActionKind.INPUT_LABOR -> inputCrop = crop
        }
    }

    val triggerQuickAction: (CropActionKind) -> Unit = { kind ->
        val filteredOpen = selectedCropFilter?.takeIf { it.status != CropStage.CLOSED.wire }
        when {
            filteredOpen != null -> openActionForCrop(filteredOpen, kind)
            openCrops.size == 1 -> openActionForCrop(openCrops.first(), kind)
            openCrops.isNotEmpty() -> pickerAction = kind
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CropSubView.entries.forEach { view ->
                val selected = activeSubView == view
                FilterChip(
                    selected = selected,
                    onClick = { activeSubView = view },
                    label = { Text(view.label, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("crop_subview_${view.name.lowercase()}")
                )
            }
        }

        AnimatedContent(
            targetState = activeSubView,
            transitionSpec = {
                fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(160))
            },
            label = "crop_subview_transition",
            modifier = Modifier.weight(1f)
        ) { view ->
            when (view) {
                CropSubView.CYCLES -> CropCyclesView(
                    crops = crops,
                    plots = plots,
                    inventory = inventory,
                    capabilities = capabilities,
                    selectedCropFilter = selectedCropFilter,
                    onClearCropFilter = { selectedCropFilterId = null },
                    onPlantCrop = {
                        preselectedPlotForPlant = null
                        showPlantDialog = true
                    },
                    onUpdateStage = { stageCrop = it },
                    onInputLabor = { inputCrop = it },
                    onHarvest = { harvestCrop = it },
                    onInspectLogs = { crop ->
                        selectedCropFilterId = crop.id
                        activeSubView = CropSubView.HARVESTS
                    },
                    onTransferStock = { transferItem = it }
                )

                CropSubView.PLOTS -> CropPlotsView(
                    plots = plots,
                    seasons = seasons,
                    crops = crops,
                    capabilities = capabilities,
                    onAddPlot = { showNewPlot = true },
                    onAddSeason = { showNewSeason = true },
                    onPlantOnPlot = { plot ->
                        preselectedPlotForPlant = plot
                        showPlantDialog = true
                    },
                    onInspectCropCycle = { cropId ->
                        selectedCropFilterId = cropId
                        activeSubView = CropSubView.CYCLES
                    }
                )

                CropSubView.HARVESTS -> CropHarvestsView(
                    crops = crops,
                    cropActivities = cropActivities,
                    inventory = inventory,
                    capabilities = capabilities,
                    selectedCropFilter = selectedCropFilter,
                    onSelectCropFilter = { selectedCropFilterId = it },
                    onClearCropFilter = { selectedCropFilterId = null },
                    onQuickHarvest = { triggerQuickAction(CropActionKind.HARVEST) },
                    onQuickInputLabor = { triggerQuickAction(CropActionKind.INPUT_LABOR) },
                    onTransferStock = { transferItem = it }
                )
            }
        }
    }

    pickerAction?.let { kind ->
        CropPickerDialog(
            activeCrops = openCrops,
            actionTitle = when (kind) {
                CropActionKind.HARVEST -> "Select Crop Cycle to Harvest"
                CropActionKind.INPUT_LABOR -> "Select Crop Cycle for Input / Labor"
            },
            onDismiss = { pickerAction = null },
            onSelect = { chosen ->
                pickerAction = null
                openActionForCrop(chosen, kind)
            }
        )
    }

    if (showNewPlot) {
        NewPlotDialog(
            isSubmitting = isSubmitting,
            onDismiss = { showNewPlot = false },
            onSubmit = { name, acreage, soil, irrigation ->
                onCreatePlot(name, acreage, soil, irrigation)
                showNewPlot = false
            }
        )
    }

    if (showNewSeason) {
        NewSeasonDialog(
            isSubmitting = isSubmitting,
            onDismiss = { showNewSeason = false },
            onSubmit = { name, start, end ->
                onCreateSeason(name, start, end)
                showNewSeason = false
            }
        )
    }

    if (showPlantDialog) {
        PlantCropDialog(
            plots = plots,
            seasons = seasons,
            produceItems = inventory.filter { it.category == InventoryCategory.CROP_PRODUCE.wire },
            preselectedPlot = preselectedPlotForPlant,
            isSubmitting = isSubmitting,
            onDismiss = {
                showPlantDialog = false
                preselectedPlotForPlant = null
            },
            onSubmit = { name, variety, plot, season, planted, expected, produceItemId ->
                onPlantCrop(name, variety, plot, season, planted, expected, produceItemId)
                showPlantDialog = false
                preselectedPlotForPlant = null
            }
        )
    }

    stageCrop?.let { crop ->
        CropStageUpdateDialog(
            crop = crop,
            isSubmitting = isSubmitting,
            onDismiss = { stageCrop = null },
            onSubmit = { targetStage ->
                onUpdateStage(crop, targetStage)
                stageCrop = null
            }
        )
    }

    inputCrop?.let { crop ->
        CropInputLaborDialog(
            crop = crop,
            inventory = inventory,
            isSubmitting = isSubmitting,
            onDismiss = { inputCrop = null },
            onSubmit = { itemId, loc, qty, laborKes, method, code, notes ->
                onRecordInputOrLabor(crop.id, itemId, loc, qty, laborKes, method, code, notes)
                inputCrop = null
            }
        )
    }

    harvestCrop?.let { crop ->
        CropHarvestDialog(
            crop = crop,
            produceItems = inventory.filter { it.category == InventoryCategory.CROP_PRODUCE.wire },
            isSubmitting = isSubmitting,
            onDismiss = { harvestCrop = null },
            onSubmit = { itemId, gross, loss, grade, releasePlot, autoTransfer, notes ->
                onRecordHarvest(crop.id, itemId, gross, loss, grade, releasePlot, autoTransfer, notes)
                harvestCrop = null
            }
        )
    }

    transferItem?.let { item ->
        CropStockTransferDialog(
            item = item,
            isSubmitting = isSubmitting,
            onDismiss = { transferItem = null },
            onSubmit = { dest, qty, reason, notes ->
                onTransferCropStock(item.id, dest, qty, reason, notes)
                transferItem = null
            }
        )
    }
}

@Composable
private fun CropCyclesView(
    crops: List<CropCycle>,
    plots: List<Plot>,
    inventory: List<InventoryItem>,
    capabilities: RoleCapabilities,
    selectedCropFilter: CropCycle?,
    onClearCropFilter: () -> Unit,
    onPlantCrop: () -> Unit,
    onUpdateStage: (CropCycle) -> Unit,
    onInputLabor: (CropCycle) -> Unit,
    onHarvest: (CropCycle) -> Unit,
    onInspectLogs: (CropCycle) -> Unit,
    onTransferStock: (InventoryItem) -> Unit
) {
    var stageFilter by remember { mutableStateOf("open") }

    val openCrops = remember(crops) { crops.filter { it.status != CropStage.CLOSED.wire } }
    val activePlotIds = remember(openCrops) { openCrops.map { it.plotId }.toSet() }
    val plantedAcreage = remember(plots, activePlotIds) {
        plots.filter { it.id in activePlotIds }.sumOf { it.acreage }
    }
    val totalUsableYield = remember(crops) { crops.sumOf { it.usableYieldQty } }
    val totalInvestedKes = remember(crops) { crops.sumOf { it.accumulatedCostKes } }

    val filteredCrops = remember(crops, selectedCropFilter?.id, stageFilter) {
        crops.filter { crop ->
            val matchesSelected = selectedCropFilter == null || crop.id == selectedCropFilter.id
            val matchesStage = when (stageFilter) {
                "all" -> true
                "open" -> crop.status != CropStage.CLOSED.wire
                else -> crop.status == stageFilter
            }
            matchesSelected && matchesStage
        }
    }

    val stageOptions = listOf(
        "open" to "Active",
        "all" to "All",
        CropStage.PLANTED.wire to CropStage.PLANTED.label,
        CropStage.GROWING.wire to CropStage.GROWING.label,
        CropStage.HARVESTED.wire to CropStage.HARVESTED.label,
        CropStage.CLOSED.wire to CropStage.CLOSED.label
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("crop_cycles_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Active Cycles", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${openCrops.size}", style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize))
                    }
                    Column {
                        Text("Planted Area", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${FormatUtils.formatEditableQty(plantedAcreage).ifBlank { "0" }} ac", style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize), color = CobaltAccent)
                    }
                    Column {
                        Text("Usable Yield", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(FormatUtils.formatEditableQty(totalUsableYield).ifBlank { "0" }, style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize), color = EmeraldPrimary)
                    }
                    Column {
                        Text("Input Cost", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(FormatUtils.formatKes(totalInvestedKes), style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleSmall.fontSize))
                    }
                }
            }
        }

        item {
            LiveCropStockStrip(
                inventory = inventory,
                canTransferStock = capabilities.canTransferStock,
                onTransferStock = onTransferStock
            )
        }

        item {
            SectionHeader(
                title = "Crop Cycles",
                subtitle = selectedCropFilter?.let { "Focused: ${it.cropName}" }
                    ?: "${filteredCrops.size} shown • ${crops.size} total",
                actionLabel = when {
                    selectedCropFilter != null -> "Show All"
                    capabilities.canManageCropsAndPlots -> "+ Plant Crop"
                    else -> null
                },
                onAction = when {
                    selectedCropFilter != null -> onClearCropFilter
                    capabilities.canManageCropsAndPlots -> onPlantCrop
                    else -> null
                }
            )
        }

        item {
            FilterChipRow(
                items = stageOptions,
                selected = stageOptions.first { it.first == stageFilter },
                label = { it.second },
                onSelect = { stageFilter = it.first }
            )
        }

        if (filteredCrops.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Agriculture,
                    title = if (crops.isEmpty()) "No Crop Cycles Active" else "No Matching Crop Cycles",
                    description = if (crops.isEmpty()) {
                        "Register a Plot & Farming Season in the Plots sub-view, then plant a crop cycle to track growth stages, inputs, and harvests."
                    } else {
                        "Try switching stage filters or clearing the selected crop filter."
                    },
                    actionLabel = if (crops.isEmpty() && capabilities.canManageCropsAndPlots) "Plant Crop" else null,
                    onAction = if (crops.isEmpty() && capabilities.canManageCropsAndPlots) onPlantCrop else null
                )
            }
        } else {
            items(filteredCrops, key = { it.id }) { crop ->
                CropCycleTrackingCard(
                    crop = crop,
                    capabilities = capabilities,
                    onUpdateStage = { onUpdateStage(crop) },
                    onInputLabor = { onInputLabor(crop) },
                    onHarvest = { onHarvest(crop) },
                    onInspectLogs = { onInspectLogs(crop) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun LiveCropStockStrip(
    inventory: List<InventoryItem>,
    canTransferStock: Boolean,
    onTransferStock: (InventoryItem) -> Unit
) {
    val cropSkus = remember(inventory) {
        inventory.filter {
            it.category == InventoryCategory.CROP_PRODUCE.wire ||
                it.category == InventoryCategory.INPUTS.wire
        }
    }

    Column(
        modifier = Modifier.testTag("live_crop_stock_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Inventory2, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(18.dp))
                Text(
                    "Live Crop Store Stock",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                "${cropSkus.size} linked SKU(s)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (cropSkus.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    "Add Crop Produce or Farm Input SKUs in Inventory to monitor live Crop Store balances and dispatch harvested stock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                )
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 8.dp)
            ) {
                items(cropSkus, key = { it.id }) { item ->
                    val isLow = item.totalQty <= item.reorderThreshold
                    val isProduce = item.category == InventoryCategory.CROP_PRODUCE.wire
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            1.dp,
                            if (isLow) AmberWarning.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.testTag("crop_stock_card_${item.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${FormatUtils.formatQty(item.cropQty, item.unit)} (Crop Store)",
                                style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isLow) AmberWarning else EmeraldPrimary
                            )
                            Text(
                                "Shop ${FormatUtils.formatQty(item.retailQty, "")} • Cent ${FormatUtils.formatQty(item.centralStoreQty, "")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (canTransferStock && isProduce && item.cropQty > 0.0) {
                                TextButton(
                                    onClick = { onTransferStock(item) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("crop_stock_transfer_${item.id}")
                                ) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Transfer", style = MaterialTheme.typography.labelSmall)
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
private fun CropCycleTrackingCard(
    crop: CropCycle,
    capabilities: RoleCapabilities,
    onUpdateStage: () -> Unit,
    onInputLabor: () -> Unit,
    onHarvest: () -> Unit,
    onInspectLogs: () -> Unit
) {
    val stage = CropStage.fromWire(crop.status)
    val stageColor = stagePillColor(stage)
    val unitCost = BusinessCalculations.cropCostPerUsableUnit(crop)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("crop_card_${crop.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                    if (crop.plantedDateLabel.isNotBlank() || crop.expectedHarvestLabel.isNotBlank()) {
                        Text(
                            "Planted: ${crop.plantedDateLabel.ifBlank { "-" }} • Target Harvest: ${crop.expectedHarvestLabel.ifBlank { "-" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    label = stage.label.uppercase(),
                    color = stageColor,
                    modifier = Modifier.testTag("crop_stage_pill_${crop.id}")
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Accumulated Cost", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(FormatUtils.formatKes(crop.accumulatedCostKes), style = MonoTextStyle.copy(fontWeight = FontWeight.Bold))
                }
                Column {
                    Text("Usable / Loss", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${FormatUtils.formatEditableQty(crop.usableYieldQty).ifBlank { "0" }} / ${FormatUtils.formatEditableQty(crop.harvestedLossQty).ifBlank { "0" }}",
                        style = MonoTextStyle,
                        color = if (crop.harvestedLossQty > 0.0) AmberWarning else MaterialTheme.colorScheme.onSurface
                    )
                }
                Column {
                    Text("Cost / Unit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(FormatUtils.formatKes(unitCost), style = MonoTextStyle, color = CobaltAccent)
                }
            }

            if (capabilities.canManageCropsAndPlots && stage != CropStage.CLOSED) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onInputLabor,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("crop_input_action_${crop.id}")
                    ) { Text("Input / Labor", maxLines = 1) }
                    Button(
                        onClick = onHarvest,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("crop_harvest_action_${crop.id}")
                    ) { Text("Harvest", maxLines = 1) }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (capabilities.canManageCropsAndPlots && stage != CropStage.CLOSED) {
                    TextButton(
                        onClick = onUpdateStage,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("crop_stage_action_${crop.id}")
                    ) {
                        Text(stage.nextActionLabel() ?: "Update Stage")
                    }
                }
                TextButton(
                    onClick = onInspectLogs,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("crop_view_logs_${crop.id}")
                ) {
                    Text("Harvest & Input Logs")
                }
            }
        }
    }
}

@Composable
private fun CropPlotsView(
    plots: List<Plot>,
    seasons: List<FarmingSeason>,
    crops: List<CropCycle>,
    capabilities: RoleCapabilities,
    onAddPlot: () -> Unit,
    onAddSeason: () -> Unit,
    onPlantOnPlot: (Plot) -> Unit,
    onInspectCropCycle: (String) -> Unit
) {
    var plotStatusFilter by remember { mutableStateOf("all") }

    val totalAcres = remember(plots) { plots.sumOf { it.acreage } }
    val availableCount = remember(plots) { plots.count { it.status == "available" } }
    val plantedCount = remember(plots) { plots.count { it.status == "planted" } }

    val activeCropByPlotId = remember(crops) {
        crops.filter { it.status != CropStage.CLOSED.wire }.associateBy { it.plotId }
    }

    val filteredPlots = remember(plots, plotStatusFilter) {
        plots.filter { plot ->
            when (plotStatusFilter) {
                "all" -> true
                else -> plot.status == plotStatusFilter
            }
        }
    }

    val statusOptions = listOf(
        "all" to "All Plots",
        "available" to "Available",
        "planted" to "Planted"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("crop_plots_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Total Area", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${FormatUtils.formatEditableQty(totalAcres).ifBlank { "0" }} ac", style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize))
                    }
                    Column {
                        Text("Available", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$availableCount", style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize), color = EmeraldPrimary)
                    }
                    Column {
                        Text("Planted", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$plantedCount", style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize), color = AmberWarning)
                    }
                    Column {
                        Text("Seasons", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${seasons.size}", style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize))
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Land Plots & Assignments",
                subtitle = "${filteredPlots.size} shown • ${plots.size} registered",
                actionLabel = if (capabilities.canManageCropsAndPlots) "+ Add Plot" else null,
                onAction = if (capabilities.canManageCropsAndPlots) onAddPlot else null
            )
        }

        item {
            FilterChipRow(
                items = statusOptions,
                selected = statusOptions.first { it.first == plotStatusFilter },
                label = { it.second },
                onSelect = { plotStatusFilter = it.first }
            )
        }

        if (filteredPlots.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Landscape,
                    title = if (plots.isEmpty()) "No Land Plots Registered" else "No Matching Plots",
                    description = if (plots.isEmpty()) {
                        "Register farm blocks or greenhouses with acreage, soil type, and irrigation source before assigning crops."
                    } else {
                        "Try switching plot availability filters."
                    },
                    actionLabel = if (plots.isEmpty() && capabilities.canManageCropsAndPlots) "Add Plot" else null,
                    onAction = if (plots.isEmpty() && capabilities.canManageCropsAndPlots) onAddPlot else null
                )
            }
        } else {
            items(filteredPlots, key = { it.id }) { plot ->
                val activeCrop = activeCropByPlotId[plot.id]
                    ?: plot.activeCropId?.let { id -> crops.firstOrNull { it.id == id && it.status != CropStage.CLOSED.wire } }
                val activeStage = activeCrop?.let { CropStage.fromWire(it.status) }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.testTag("plot_card_${plot.id}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(plot.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "${FormatUtils.formatEditableQty(plot.acreage).ifBlank { "0" }} acres • Soil: ${plot.soilType.ifBlank { "Loam" }} • ${plot.irrigationSource.ifBlank { "Rainfed" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                label = plot.status.uppercase(),
                                color = if (plot.status == "available") EmeraldPrimary else AmberWarning
                            )
                        }

                        if (activeCrop != null && activeStage != null) {
                            Surface(
                                color = stagePillColor(activeStage).copy(alpha = 0.08f),
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, stagePillColor(activeStage).copy(alpha = 0.35f)),
                                modifier = Modifier.testTag("plot_assignment_${plot.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Assigned: ${activeCrop.cropName}${if (activeCrop.variety.isNotBlank()) " (${activeCrop.variety})" else ""}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "Stage: ${activeStage.label} • Season: ${activeCrop.seasonName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        onClick = { onInspectCropCycle(activeCrop.id) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("plot_view_crop_${plot.id}")
                                    ) {
                                        Text("View Cycle")
                                    }
                                }
                            }
                        } else if (capabilities.canManageCropsAndPlots && seasons.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = { onPlantOnPlot(plot) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("plot_plant_here_${plot.id}")
                                ) {
                                    Text("+ Plant Here")
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Farming Seasons",
                subtitle = "Long rains, short rains, or greenhouse schedules",
                actionLabel = if (capabilities.canManageCropsAndPlots) "+ Season" else null,
                onAction = if (capabilities.canManageCropsAndPlots) onAddSeason else null
            )
        }

        if (seasons.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Add,
                    title = "No Seasons Configured",
                    description = "Create a farming season (e.g., 2026 Long Rains) before planting crops on plots.",
                    actionLabel = if (capabilities.canManageCropsAndPlots) "Create Season" else null,
                    onAction = if (capabilities.canManageCropsAndPlots) onAddSeason else null
                )
            }
        } else {
            items(seasons, key = { it.id }) { season ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.testTag("season_card_${season.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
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
}

@Composable
private fun CropHarvestsView(
    crops: List<CropCycle>,
    cropActivities: List<CropActivity>,
    inventory: List<InventoryItem>,
    capabilities: RoleCapabilities,
    selectedCropFilter: CropCycle?,
    onSelectCropFilter: (String?) -> Unit,
    onClearCropFilter: () -> Unit,
    onQuickHarvest: () -> Unit,
    onQuickInputLabor: () -> Unit,
    onTransferStock: (InventoryItem) -> Unit
) {
    var activityFilter by remember { mutableStateOf("all") }
    val openCrops = remember(crops) { crops.filter { it.status != CropStage.CLOSED.wire } }

    val filteredActivities = remember(cropActivities, selectedCropFilter?.id, activityFilter) {
        cropActivities.filter { act ->
            val matchesCrop = selectedCropFilter == null || act.cropId == selectedCropFilter.id
            val matchesType = activityFilter == "all" || act.activityType == activityFilter
            matchesCrop && matchesType
        }
    }

    val typeOptions = listOf(
        "all" to "All Logs",
        "harvest" to "Harvests",
        "input_usage" to "Inputs",
        "field_labor" to "Field Labor"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("crop_harvests_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LiveCropStockStrip(
                inventory = inventory,
                canTransferStock = capabilities.canTransferStock,
                onTransferStock = onTransferStock
            )
        }

        if (capabilities.canManageCropsAndPlots && openCrops.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onQuickHarvest,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("harvests_quick_harvest_button")
                    ) { Text("+ Record Harvest", maxLines = 1) }
                    OutlinedButton(
                        onClick = onQuickInputLabor,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("harvests_quick_input_button")
                    ) { Text("+ Input / Labor", maxLines = 1) }
                }
            }
        }

        item {
            SectionHeader(
                title = "Harvests & Field Activities",
                subtitle = selectedCropFilter?.let { "Filtered: ${it.cropName}" } ?: "${filteredActivities.size} record(s)",
                actionLabel = if (selectedCropFilter != null) "Show All Cycles" else null,
                onAction = if (selectedCropFilter != null) onClearCropFilter else null
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChipRow(
                    items = typeOptions,
                    selected = typeOptions.first { it.first == activityFilter },
                    label = { it.second },
                    onSelect = { activityFilter = it.first }
                )
                if (crops.size > 1) {
                    FilterChipRow(
                        items = listOf<CropCycle?>(null) + crops,
                        selected = selectedCropFilter,
                        label = { it?.cropName ?: "All Cycles" },
                        onSelect = { onSelectCropFilter(it?.id) }
                    )
                }
            }
        }

        if (filteredActivities.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Agriculture,
                    title = "No Crop Harvest or Input Logs",
                    description = "Record harvest volumes to credit Crop Store inventory or log inputs and field labor against active cycles.",
                    actionLabel = if (capabilities.canManageCropsAndPlots && openCrops.isNotEmpty()) "Record Harvest" else null,
                    onAction = if (capabilities.canManageCropsAndPlots && openCrops.isNotEmpty()) onQuickHarvest else null
                )
            }
        } else {
            items(filteredActivities, key = { it.id }) { act ->
                CropActivityCard(act = act)
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun CropActivityCard(act: CropActivity) {
    val badgeColor = when (act.activityType) {
        "harvest" -> EmeraldPrimary
        "input_usage" -> CobaltAccent
        else -> AmberWarning
    }
    val typeLabel = when (act.activityType) {
        "harvest" -> "HARVEST -> CROP STORE"
        "input_usage" -> "INPUT USAGE"
        else -> "FIELD LABOR"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("crop_activity_${act.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(act.cropName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                StatusPill(typeLabel, badgeColor)
            }
            val summary = if (act.activityType == "harvest") {
                buildString {
                    append("Usable ${FormatUtils.formatEditableQty(act.usableYieldQty).ifBlank { "0" }}")
                    append(", Loss ${FormatUtils.formatEditableQty(act.harvestLossQty).ifBlank { "0" }}")
                    append(" • Grade ${act.qualityGrade.ifBlank { "A" }}")
                    if (act.autoTransferredToRetail) {
                        append(" -> Retail Shop")
                    } else {
                        append(" • Stocked in Crop Store")
                    }
                }
            } else {
                val srcLabel = act.sourceLocation?.let { " from ${StockLocation.fromWire(it).label}" } ?: ""
                "Qty ${FormatUtils.formatEditableQty(act.quantityUsed).ifBlank { "0" }}$srcLabel • Cost ${FormatUtils.formatKes(act.costKes)}"
            }
            Text(summary, style = MaterialTheme.typography.bodySmall)
            if (act.notes.isNotBlank()) {
                Text(act.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            act.createdAt?.toDate()?.time?.let { millis ->
                Text(
                    FormatUtils.formatDateTime(millis),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun stagePillColor(stage: CropStage): Color = when (stage) {
    CropStage.PLANTED -> CobaltAccent
    CropStage.GROWING -> EmeraldPrimary
    CropStage.HARVESTED -> AmberWarning
    CropStage.CLOSED -> CrimsonError
}
