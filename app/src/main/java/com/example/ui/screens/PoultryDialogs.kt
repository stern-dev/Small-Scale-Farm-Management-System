package com.example.ui.screens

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.FormatUtils
import com.example.domain.model.BirdType
import com.example.domain.model.Flock
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.StockLocation
import com.example.ui.components.DropdownSelector
import com.example.ui.components.FilterChipRow
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary

@Composable
internal fun NewFlockDialog(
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Flock Name") },
                    singleLine = true,
                    modifier = Modifier.testTag("new_flock_name_input")
                )
                FilterChipRow(BirdType.entries, birdType, { it.label }, { birdType = it })
                OutlinedTextField(
                    value = house,
                    onValueChange = { house = it },
                    label = { Text("Poultry House / Pen") },
                    singleLine = true,
                    modifier = Modifier.testTag("new_flock_house_input")
                )
                OutlinedTextField(
                    value = count,
                    onValueChange = { count = it },
                    label = { Text("Initial Bird Count") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.testTag("new_flock_count_input")
                )
                OutlinedTextField(
                    value = cost,
                    onValueChange = { cost = it },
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
                    FilterChipRow(
                        listOf(PaymentMethod.CASH, PaymentMethod.MPESA, PaymentMethod.BANK),
                        method,
                        { it.label },
                        { method = it }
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        name,
                        birdType,
                        house,
                        count.toLongOrNull() ?: 0L,
                        cost.toDoubleOrNull() ?: 0.0,
                        recordExpense,
                        method,
                        mpesaCode,
                        defaultProduce?.id
                    )
                },
                enabled = !isSubmitting && name.isNotBlank() && house.isNotBlank() && (count.toLongOrNull() ?: 0L) > 0L,
                modifier = Modifier.testTag("new_flock_submit_button")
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
    var manualCreditOverride by remember { mutableStateOf(false) }
    var autoTransferToRetail by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    val colVal = collected.toLongOrNull() ?: 0L
    val rejVal = rejected.toLongOrNull() ?: 0L
    val usableEggs = (colVal - rejVal).coerceAtLeast(0L)
    val layingRatePct = BusinessCalculations.flockLayingRatePercent(usableEggs, flock.currentCount)

    LaunchedEffect(usableEggs, targetItem?.id, manualCreditOverride) {
        val selected = targetItem
        if (selected != null && !manualCreditOverride) {
            val suggested = BusinessCalculations.suggestEggInventoryCreditQty(usableEggs, selected.unit)
            creditQty = FormatUtils.formatEditableQty(suggested)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Eggs — ${flock.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Live Birds: ${flock.currentCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = collected,
                    onValueChange = { collected = it },
                    label = { Text("Gross Eggs Collected (pcs)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.testTag("egg_collected_input")
                )
                OutlinedTextField(
                    value = rejected,
                    onValueChange = { rejected = it },
                    label = { Text("Damaged / Rejected Eggs (pcs)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.testTag("egg_rejected_input")
                )
                if (colVal > 0L && rejVal in 0L..colVal) {
                    Text(
                        "Usable Eggs: $usableEggs pcs • Laying Rate: ${FormatUtils.formatPercent(layingRatePct)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary,
                        modifier = Modifier.testTag("egg_usable_summary_text")
                    )
                }
                if (eggItems.isNotEmpty()) {
                    DropdownSelector(
                        label = "Credit Usable Eggs to Inventory",
                        options = listOf<InventoryItem?>(null) + eggItems,
                        selected = targetItem,
                        itemLabel = { item ->
                            item?.let { "${it.name} (Poultry: ${FormatUtils.formatQty(it.poultryQty, it.unit)})" }
                                ?: "Do not credit inventory"
                        },
                        onSelected = { item ->
                            targetItem = item
                            manualCreditOverride = false
                            if (item == null) {
                                creditQty = ""
                                autoTransferToRetail = false
                            }
                        }
                    )
                    targetItem?.let { sku ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = creditQty,
                                onValueChange = {
                                    creditQty = it
                                    manualCreditOverride = true
                                },
                                label = { Text("Stock Credit (${sku.unit})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("egg_credit_qty_input")
                            )
                            if (manualCreditOverride && usableEggs > 0L) {
                                TextButton(
                                    onClick = { manualCreditOverride = false },
                                    modifier = Modifier.testTag("egg_auto_reset_button")
                                ) {
                                    Text("Auto")
                                }
                            }
                        }
                        Text(
                            text = if (manualCreditOverride) {
                                "Manual override active (tap Auto to recalculate from $usableEggs pcs)."
                            } else {
                                "Auto-calculated from $usableEggs usable pcs into ${sku.unit} (editable)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = CobaltAccent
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Live Birds Available: ${flock.currentCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = birdsInput,
                    onValueChange = { birdsInput = it },
                    label = { Text("Birds to Harvest (Max ${flock.currentCount})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.testTag("bird_harvest_count_input")
                )
                OutlinedTextField(
                    value = weightInput,
                    onValueChange = { weightInput = it },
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
                        itemLabel = { item ->
                            item?.let { "${it.name} (Poultry: ${FormatUtils.formatQty(it.poultryQty, it.unit)})" }
                                ?: "Do not stock into inventory"
                        },
                        onSelected = {
                            targetItem = it
                            if (it == null) {
                                creditQtyInput = ""
                                autoTransferToRetail = false
                            }
                        }
                    )
                    targetItem?.let { sku ->
                        OutlinedTextField(
                            value = creditQtyInput,
                            onValueChange = { creditQtyInput = it },
                            label = { Text("Manual Stock Credit (${sku.unit})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.testTag("bird_harvest_credit_qty_input")
                        )
                        Text(
                            "Manual unit conversion: enter exact ${sku.unit} produced for inventory.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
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
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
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
                    value = qty,
                    onValueChange = { qty = it },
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
internal fun MortalityHealthDialog(
    flock: Flock,
    initialMortalityMode: Boolean = true,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Boolean, Long, Double, PaymentMethod, String?, String) -> Unit
) {
    var isMortality by remember(flock.id, initialMortalityMode) { mutableStateOf(initialMortalityMode) }
    var count by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var mpesaCode by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mortality / Health — ${flock.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChipRow(
                    listOf(true, false),
                    isMortality,
                    { if (it) "Mortality" else "Vet / Health" },
                    { isMortality = it }
                )
                if (isMortality) {
                    OutlinedTextField(
                        value = count,
                        onValueChange = { count = it },
                        label = { Text("Mortality Bird Count (Max ${flock.currentCount})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.testTag("mortality_count_input")
                    )
                    val c = count.toLongOrNull() ?: 0L
                    if (c > flock.currentCount) {
                        Text(
                            "Count cannot exceed ${flock.currentCount} live birds.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonError
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = cost,
                        onValueChange = { cost = it },
                        label = { Text("Treatment Cost (KES)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.testTag("health_cost_input")
                    )
                    FilterChipRow(
                        listOf(PaymentMethod.CASH, PaymentMethod.MPESA, PaymentMethod.BANK),
                        method,
                        { it.label },
                        { method = it }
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
                    label = { Text(if (isMortality) "Optional Notes" else "Observation / Vaccine / Treatment Notes") },
                    modifier = Modifier.testTag("mortality_notes_input")
                )
            }
        },
        confirmButton = {
            val c = count.toLongOrNull() ?: 0L
            val costVal = cost.toDoubleOrNull() ?: 0.0
            val valid = if (isMortality) c in 1L..flock.currentCount else costVal >= 0.0
            Button(
                onClick = { onSubmit(isMortality, c, costVal, method, mpesaCode, notes) },
                enabled = !isSubmitting && valid,
                modifier = Modifier.testTag("mortality_submit_button")
            ) { Text("Save Log") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
