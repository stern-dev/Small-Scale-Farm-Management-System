package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.FormatUtils
import com.example.domain.model.CropCycle
import com.example.domain.model.CropStage
import com.example.domain.model.FarmingSeason
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.Plot
import com.example.domain.model.StockLocation
import com.example.domain.model.TransferReason
import com.example.ui.components.DropdownSelector
import com.example.ui.components.FilterChipRow
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary

@Composable
internal fun CropPickerDialog(
    activeCrops: List<CropCycle>,
    actionTitle: String,
    onDismiss: () -> Unit,
    onSelect: (CropCycle) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(actionTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activeCrops.forEach { crop ->
                    val stage = CropStage.fromWire(crop.status)
                    OutlinedButton(
                        onClick = { onSelect(crop) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("crop_picker_${crop.id}")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text(crop.cropName, fontWeight = FontWeight.Bold)
                            Text(
                                "${crop.plotName} • Stage: ${stage.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun NewPlotDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, Double, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var acreage by remember { mutableStateOf("") }
    var soil by remember { mutableStateOf("") }
    var irrigation by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Register Land Plot") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Plot Name (e.g. Block A)") },
                    singleLine = true,
                    modifier = Modifier.testTag("plot_name_input")
                )
                OutlinedTextField(
                    value = acreage,
                    onValueChange = { acreage = it },
                    label = { Text("Acreage (acres)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("plot_acreage_input")
                )
                OutlinedTextField(
                    value = soil,
                    onValueChange = { soil = it },
                    label = { Text("Soil Type (e.g. Red Loam)") },
                    singleLine = true,
                    modifier = Modifier.testTag("plot_soil_input")
                )
                OutlinedTextField(
                    value = irrigation,
                    onValueChange = { irrigation = it },
                    label = { Text("Irrigation Source (e.g. Drip / Borehole)") },
                    singleLine = true,
                    modifier = Modifier.testTag("plot_irrigation_input")
                )
            }
        },
        confirmButton = {
            val acres = acreage.toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onSubmit(name, acres, soil, irrigation) },
                enabled = !isSubmitting && name.isNotBlank() && acres > 0.0,
                modifier = Modifier.testTag("plot_submit_button")
            ) { Text("Save Plot") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun NewSeasonDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var start by remember { mutableStateOf("Mar 2026") }
    var end by remember { mutableStateOf("Aug 2026") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Farming Season") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Season Name (e.g. 2026 Long Rains)") },
                    singleLine = true,
                    modifier = Modifier.testTag("season_name_input")
                )
                OutlinedTextField(
                    value = start,
                    onValueChange = { start = it },
                    label = { Text("Start Window") },
                    singleLine = true,
                    modifier = Modifier.testTag("season_start_input")
                )
                OutlinedTextField(
                    value = end,
                    onValueChange = { end = it },
                    label = { Text("End Window") },
                    singleLine = true,
                    modifier = Modifier.testTag("season_end_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(name, start, end) },
                enabled = !isSubmitting && name.isNotBlank(),
                modifier = Modifier.testTag("season_submit_button")
            ) { Text("Create Season") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun PlantCropDialog(
    plots: List<Plot>,
    seasons: List<FarmingSeason>,
    produceItems: List<InventoryItem>,
    preselectedPlot: Plot? = null,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, Plot, FarmingSeason, String, String, String?) -> Unit
) {
    val defaultPlot = remember(plots, preselectedPlot) {
        preselectedPlot ?: plots.firstOrNull { it.status == "available" } ?: plots.firstOrNull()
    }
    var cropName by remember { mutableStateOf("") }
    var variety by remember { mutableStateOf("") }
    var selectedPlot by remember(defaultPlot) { mutableStateOf(defaultPlot) }
    var selectedSeason by remember(seasons) {
        mutableStateOf(seasons.firstOrNull { it.status == "active" } ?: seasons.firstOrNull())
    }
    var targetProduce by remember { mutableStateOf<InventoryItem?>(null) }
    var planted by remember { mutableStateOf("Mar 2026") }
    var expected by remember { mutableStateOf("Jul 2026") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Plant Crop Cycle") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (plots.isEmpty() || seasons.isEmpty()) {
                    Text(
                        "Register at least one Land Plot and Farming Season in the Plots sub-view before planting.",
                        color = CrimsonError,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedTextField(
                    value = cropName,
                    onValueChange = { cropName = it },
                    label = { Text("Crop Name (e.g. Sukuma Wiki)") },
                    singleLine = true,
                    modifier = Modifier.testTag("plant_crop_name_input")
                )
                OutlinedTextField(
                    value = variety,
                    onValueChange = { variety = it },
                    label = { Text("Variety (optional)") },
                    singleLine = true,
                    modifier = Modifier.testTag("plant_crop_variety_input")
                )
                if (plots.isNotEmpty()) {
                    DropdownSelector(
                        label = "Assigned Plot",
                        options = plots,
                        selected = selectedPlot,
                        itemLabel = { "${it.name} (${it.acreage} ac • ${it.status})" },
                        onSelected = { selectedPlot = it }
                    )
                }
                if (seasons.isNotEmpty()) {
                    DropdownSelector(
                        label = "Farming Season",
                        options = seasons,
                        selected = selectedSeason,
                        itemLabel = { it.name },
                        onSelected = { selectedSeason = it }
                    )
                }
                if (produceItems.isNotEmpty()) {
                    DropdownSelector(
                        label = "Target Produce SKU (optional)",
                        options = listOf<InventoryItem?>(null) + produceItems,
                        selected = targetProduce,
                        itemLabel = { it?.let { "${it.name} (${it.unit})" } ?: "Assign later at harvest" },
                        onSelected = { targetProduce = it }
                    )
                }
                OutlinedTextField(
                    value = planted,
                    onValueChange = { planted = it },
                    label = { Text("Planted Date") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = expected,
                    onValueChange = { expected = it },
                    label = { Text("Expected Harvest") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val plot = selectedPlot
                    val season = selectedSeason
                    if (plot != null && season != null) {
                        onSubmit(cropName, variety, plot, season, planted, expected, targetProduce?.id)
                    }
                },
                enabled = !isSubmitting && cropName.isNotBlank() && selectedPlot != null && selectedSeason != null,
                modifier = Modifier.testTag("plant_crop_submit_button")
            ) { Text("Plant Crop") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun CropStageUpdateDialog(
    crop: CropCycle,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (CropStage) -> Unit
) {
    val currentStage = CropStage.fromWire(crop.status)
    var selectedStage by remember(crop.id) {
        mutableStateOf(currentStage.nextExplicitStage() ?: currentStage)
    }
    val stageOptions = listOf(CropStage.PLANTED, CropStage.GROWING, CropStage.HARVESTED, CropStage.CLOSED)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update Stage — ${crop.cropName}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Plot: ${crop.plotName} • Current stage: ${currentStage.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChipRow(
                    items = stageOptions,
                    selected = selectedStage,
                    label = { it.label },
                    onSelect = { selectedStage = it }
                )
                if (selectedStage == CropStage.CLOSED) {
                    Surface(
                        color = AmberWarning.copy(alpha = 0.12f),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("stage_close_release_banner")
                    ) {
                        Text(
                            "Closing this cycle will release Plot '${crop.plotName}' back to Available status.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedStage) },
                enabled = !isSubmitting && selectedStage != currentStage && currentStage != CropStage.CLOSED,
                modifier = Modifier.testTag("stage_update_submit_button")
            ) { Text("Save Stage") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun CropInputLaborDialog(
    crop: CropCycle,
    inventory: List<InventoryItem>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String?, StockLocation, Double, Double, PaymentMethod, String?, String) -> Unit
) {
    val inputs = remember(inventory) {
        inventory.filter { it.category == InventoryCategory.INPUTS.wire }.ifEmpty { inventory }
    }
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChipRow(
                    items = listOf(true, false),
                    selected = isInput,
                    label = { if (it) "Inventory Input" else "Field Labor" },
                    onSelect = { isInput = it }
                )
                if (isInput) {
                    DropdownSelector(
                        label = "Input SKU",
                        options = inputs,
                        selected = selectedItem,
                        itemLabel = { "${it.name} (Crops ${it.cropQty} / Central ${it.centralStoreQty})" },
                        onSelected = { selectedItem = it }
                    )
                    FilterChipRow(
                        items = listOf(StockLocation.CROPS, StockLocation.CENTRAL_STORE),
                        selected = loc,
                        label = { it.label },
                        onSelect = { loc = it }
                    )
                    OutlinedTextField(
                        value = qty,
                        onValueChange = { qty = it },
                        label = { Text("Quantity Used (${selectedItem?.unit ?: ""})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.testTag("crop_input_qty_input")
                    )
                    val q = qty.toDoubleOrNull() ?: 0.0
                    val itemCost = selectedItem?.avgUnitCostKes ?: 0.0
                    if (q > 0.0 && itemCost > 0.0) {
                        Text(
                            "Estimated Input Valuation: ${FormatUtils.formatKes(q * itemCost)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = CobaltAccent
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = laborKes,
                        onValueChange = { laborKes = it },
                        label = { Text("Labor Cost (KES)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.testTag("crop_labor_cost_input")
                    )
                    FilterChipRow(
                        items = listOf(PaymentMethod.CASH, PaymentMethod.MPESA, PaymentMethod.BANK),
                        selected = method,
                        label = { it.label },
                        onSelect = { method = it }
                    )
                    if (method == PaymentMethod.MPESA) {
                        OutlinedTextField(
                            value = mpesaCode,
                            onValueChange = { mpesaCode = it },
                            label = { Text("M-Pesa Code") },
                            singleLine = true
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (e.g. Top-dressing CAN fertilizer)") },
                    modifier = Modifier.testTag("crop_activity_notes_input")
                )
            }
        },
        confirmButton = {
            val q = qty.toDoubleOrNull() ?: 0.0
            val l = laborKes.toDoubleOrNull() ?: 0.0
            val valid = if (isInput) selectedItem != null && q > 0.0 else l > 0.0
            Button(
                onClick = { onSubmit(if (isInput) selectedItem?.id else null, loc, q, l, method, mpesaCode, notes) },
                enabled = !isSubmitting && valid,
                modifier = Modifier.testTag("crop_input_submit_button")
            ) { Text("Record Activity") }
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (produceItems.isEmpty()) {
                    Text(
                        "Create a Crop Produce SKU (Category: Crop Produce) in Inventory first so harvest volumes can be stocked into Crop Store.",
                        color = CrimsonError,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    DropdownSelector(
                        label = "Target Produce SKU (Crop Store)",
                        options = produceItems,
                        selected = selectedItem,
                        itemLabel = { "${it.name} (${FormatUtils.formatQty(it.cropQty, it.unit)} in Crop Store)" },
                        onSelected = { selectedItem = it }
                    )
                }
                OutlinedTextField(
                    value = gross,
                    onValueChange = { gross = it },
                    label = { Text("Gross Harvest Qty (${selectedItem?.unit ?: "units"})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("crop_harvest_gross_input")
                )
                OutlinedTextField(
                    value = loss,
                    onValueChange = { loss = it },
                    label = { Text("Damaged / Spoilage Loss Qty") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("crop_harvest_loss_input")
                )
                if (usable > 0.0 && selectedItem != null) {
                    Text(
                        "Usable Yield: ${FormatUtils.formatQty(usable, selectedItem!!.unit)} • Est. Cost ${FormatUtils.formatKes(estUnitCost)}/${selectedItem!!.unit}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary,
                        modifier = Modifier.testTag("crop_harvest_usable_preview")
                    )
                } else if (l > g && g > 0.0) {
                    Text(
                        "Spoilage loss cannot exceed gross harvest quantity.",
                        style = MaterialTheme.typography.labelSmall,
                        color = CrimsonError
                    )
                }

                Surface(
                    color = CobaltAccent.copy(alpha = 0.08f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, CobaltAccent.copy(alpha = 0.3f)),
                    modifier = Modifier.testTag("crop_manual_transfer_notice")
                ) {
                    Text(
                        "Harvested produce is stocked directly into Crop Store. Use Transfer Stock afterward to dispatch produce to Retail Shop or Poultry Feed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                OutlinedTextField(
                    value = grade,
                    onValueChange = { grade = it },
                    label = { Text("Quality Grade") },
                    singleLine = true,
                    modifier = Modifier.testTag("crop_harvest_grade_input")
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = releasePlot,
                        onCheckedChange = { releasePlot = it },
                        modifier = Modifier.testTag("crop_release_plot_checkbox")
                    )
                    Text("Close crop cycle & release plot")
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Harvest Notes") },
                    modifier = Modifier.testTag("crop_harvest_notes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    selectedItem?.let {
                        // Manual transfer only: autoTransferToRetail is always false
                        onSubmit(it.id, g, l, grade, releasePlot, false, notes)
                    }
                },
                enabled = !isSubmitting && selectedItem != null && g > 0.0 && l in 0.0..g,
                modifier = Modifier.testTag("crop_harvest_submit_button")
            ) { Text("Save to Crop Store") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun CropStockTransferDialog(
    item: InventoryItem,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (StockLocation, Double, TransferReason, String) -> Unit
) {
    val destinations = listOf(StockLocation.RETAIL_SHOP, StockLocation.POULTRY, StockLocation.CENTRAL_STORE)
    var destination by remember(item.id) { mutableStateOf(StockLocation.RETAIL_SHOP) }
    var quantityText by remember(item.id) { mutableStateOf("") }
    var notes by remember(item.id) { mutableStateOf("") }

    val availableInCropStore = item.cropQty
    val parsedQty = quantityText.toDoubleOrNull() ?: 0.0
    val reason = when (destination) {
        StockLocation.POULTRY -> TransferReason.CROP_TO_POULTRY_FEED
        else -> TransferReason.RESTOCK
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transfer from Crop Store") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "${item.name} • Available in Crop Store: ${FormatUtils.formatQty(availableInCropStore, item.unit)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = EmeraldPrimary
                )
                Text("Destination Store", style = MaterialTheme.typography.labelMedium)
                FilterChipRow(
                    items = destinations,
                    selected = destination,
                    label = { it.label },
                    onSelect = { destination = it }
                )
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it },
                    label = { Text("Transfer Quantity (${item.unit})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("crop_transfer_qty_input")
                )
                if (parsedQty > availableInCropStore) {
                    Text(
                        "Cannot transfer more than ${FormatUtils.formatQty(availableInCropStore, item.unit)} currently in Crop Store.",
                        style = MaterialTheme.typography.labelSmall,
                        color = CrimsonError
                    )
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Dispatch / Transfer Notes") },
                    modifier = Modifier.testTag("crop_transfer_notes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(destination, parsedQty, reason, notes) },
                enabled = !isSubmitting && parsedQty > 0.0 && parsedQty <= availableInCropStore,
                modifier = Modifier.testTag("crop_transfer_submit_button")
            ) { Text("Dispatch Stock") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
