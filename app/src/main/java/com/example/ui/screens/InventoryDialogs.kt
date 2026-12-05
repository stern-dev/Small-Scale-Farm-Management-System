package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.FormatUtils
import com.example.domain.model.Department
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.StockLocation
import com.example.domain.model.TransferReason
import com.example.ui.components.DropdownSelector
import com.example.ui.components.FilterChipRow
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldPrimary

@Composable
internal fun NewInventoryItemDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, InventoryCategory, String, StockLocation, Double, Double, Double, Double, Department, String?) -> Unit
) {
    var sku by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(InventoryCategory.EGGS) }
    var sourceDept by remember { mutableStateOf(InventoryCategory.EGGS.defaultSourceDepartment()) }
    var originLabel by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("trays") }
    var location by remember { mutableStateOf(StockLocation.CENTRAL_STORE) }
    var initialQty by remember { mutableStateOf("0") }
    var unitCost by remember { mutableStateOf("0") }
    var retailPrice by remember { mutableStateOf("0") }
    var reorder by remember { mutableStateOf("5") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Inventory SKU") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = sku,
                    onValueChange = { sku = it },
                    label = { Text("SKU Code (e.g. EGG-TR-01)") },
                    singleLine = true,
                    modifier = Modifier.testTag("new_sku_code_input")
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Product / Supply Name") },
                    singleLine = true,
                    modifier = Modifier.testTag("new_sku_name_input")
                )
                DropdownSelector(
                    label = "Category",
                    options = InventoryCategory.entries,
                    selected = category,
                    itemLabel = { it.label },
                    onSelected = {
                        category = it
                        sourceDept = it.defaultSourceDepartment()
                    }
                )
                DropdownSelector(
                    label = "Source Department",
                    options = Department.entries,
                    selected = sourceDept,
                    itemLabel = { it.label },
                    onSelected = { sourceDept = it }
                )
                OutlinedTextField(
                    value = originLabel,
                    onValueChange = { originLabel = it },
                    label = { Text("Origin Label / Batch (optional)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("Unit (trays, kg, pcs, bags)") },
                    singleLine = true,
                    modifier = Modifier.testTag("new_sku_unit_input")
                )
                DropdownSelector(
                    label = "Initial Stock Location",
                    options = StockLocation.entries,
                    selected = location,
                    itemLabel = { it.label },
                    onSelected = { location = it }
                )
                OutlinedTextField(
                    value = initialQty,
                    onValueChange = { initialQty = it },
                    label = { Text("Opening Quantity") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = unitCost,
                    onValueChange = { unitCost = it },
                    label = { Text("Unit Cost (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = retailPrice,
                    onValueChange = { retailPrice = it },
                    label = { Text("Retail Selling Price (KES)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                OutlinedTextField(
                    value = reorder,
                    onValueChange = { reorder = it },
                    label = { Text("Low-Stock Alert Threshold") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        sku, name, category, unit, location,
                        initialQty.toDoubleOrNull() ?: 0.0,
                        unitCost.toDoubleOrNull() ?: 0.0,
                        retailPrice.toDoubleOrNull() ?: 0.0,
                        reorder.toDoubleOrNull() ?: 5.0,
                        sourceDept,
                        originLabel.trim().takeIf { it.isNotEmpty() }
                    )
                },
                enabled = !isSubmitting && sku.isNotBlank() && name.isNotBlank() && unit.isNotBlank(),
                modifier = Modifier.testTag("new_sku_submit_button")
            ) { Text("Create SKU") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun StockTransferDialog(
    inventory: List<InventoryItem>,
    initialItem: InventoryItem? = null,
    initialSourceLocation: StockLocation? = null,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (InventoryItem, StockLocation, StockLocation, Double, TransferReason, String) -> Unit
) {
    val transferableItems = remember(inventory, initialItem) {
        val stocked = inventory.filter { it.totalQty > 0.0 }
        when {
            initialItem != null && stocked.none { it.id == initialItem.id } -> listOf(initialItem) + stocked
            stocked.isNotEmpty() -> stocked
            else -> inventory
        }
    }

    var selectedItem by remember(initialItem, transferableItems) {
        mutableStateOf(initialItem ?: transferableItems.firstOrNull())
    }

    val defaultSourceFor: (InventoryItem?) -> StockLocation = { item ->
        when {
            item != null && initialSourceLocation != null && item.qtyIn(initialSourceLocation) > 0.0 -> initialSourceLocation
            item != null -> BusinessCalculations.highestStockLocationFor(item)
            else -> StockLocation.CENTRAL_STORE
        }
    }

    val defaultDestFor: (StockLocation) -> StockLocation = { src ->
        if (src == StockLocation.RETAIL_SHOP) StockLocation.CENTRAL_STORE else StockLocation.RETAIL_SHOP
    }

    var source by remember(selectedItem?.id) { mutableStateOf(defaultSourceFor(selectedItem)) }
    var dest by remember(selectedItem?.id) { mutableStateOf(defaultDestFor(defaultSourceFor(selectedItem))) }
    var manualReasonOverride by remember(selectedItem?.id) { mutableStateOf(false) }
    var reason by remember(selectedItem?.id) {
        mutableStateOf(
            if (source == StockLocation.CROPS && dest == StockLocation.POULTRY) {
                TransferReason.CROP_TO_POULTRY_FEED
            } else {
                TransferReason.RESTOCK
            }
        )
    }
    var qty by remember(selectedItem?.id) { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    val availableAtSource = selectedItem?.qtyIn(source) ?: 0.0
    val parsedQty = qty.toDoubleOrNull() ?: 0.0
    val reasonChoices = listOf(TransferReason.RESTOCK, TransferReason.CROP_TO_POULTRY_FEED)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initialItem != null) "Transfer — ${initialItem.name}"
                else "New Inter-Department Transfer"
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (transferableItems.isEmpty()) {
                    Text(
                        "Add stock to Central Store, Poultry, Crops, or Retail before dispatching a transfer.",
                        color = CrimsonError,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else if (initialItem == null) {
                    DropdownSelector(
                        label = "Select Inventory SKU",
                        options = transferableItems,
                        selected = selectedItem,
                        itemLabel = { "${it.name} (${FormatUtils.formatQty(it.totalQty, it.unit)} total)" },
                        onSelected = { chosen ->
                            selectedItem = chosen
                            val nextSrc = BusinessCalculations.highestStockLocationFor(chosen)
                            source = nextSrc
                            dest = defaultDestFor(nextSrc)
                            manualReasonOverride = false
                            reason = TransferReason.RESTOCK
                        }
                    )
                }

                selectedItem?.let { item ->
                    DropdownSelector(
                        label = "From Store",
                        options = StockLocation.entries,
                        selected = source,
                        itemLabel = { "${it.label} (${FormatUtils.formatQty(item.qtyIn(it), item.unit)})" },
                        onSelected = { newSrc ->
                            source = newSrc
                            if (!manualReasonOverride) {
                                reason = if (newSrc == StockLocation.CROPS && dest == StockLocation.POULTRY) {
                                    TransferReason.CROP_TO_POULTRY_FEED
                                } else {
                                    TransferReason.RESTOCK
                                }
                            }
                        }
                    )
                    DropdownSelector(
                        label = "To Store",
                        options = StockLocation.entries,
                        selected = dest,
                        itemLabel = { "${it.label} (${FormatUtils.formatQty(item.qtyIn(it), item.unit)})" },
                        onSelected = { newDst ->
                            dest = newDst
                            if (!manualReasonOverride) {
                                reason = if (source == StockLocation.CROPS && newDst == StockLocation.POULTRY) {
                                    TransferReason.CROP_TO_POULTRY_FEED
                                } else {
                                    TransferReason.RESTOCK
                                }
                            }
                        }
                    )

                    if (source == dest) {
                        Text(
                            "Source and destination departments must differ.",
                            color = CrimsonError,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("transfer_same_store_error")
                        )
                    }

                    Text("Transfer Reason", style = MaterialTheme.typography.labelMedium)
                    FilterChipRow(
                        items = reasonChoices,
                        selected = reason,
                        label = { it.label },
                        onSelect = {
                            reason = it
                            manualReasonOverride = true
                        }
                    )

                    OutlinedTextField(
                        value = qty,
                        onValueChange = { qty = it },
                        label = { Text("Transfer Qty (Avail: ${FormatUtils.formatQty(availableAtSource, item.unit)})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.testTag("transfer_qty_input")
                    )

                    if (parsedQty > availableAtSource) {
                        Text(
                            "Exceeds available ${source.label} balance (${FormatUtils.formatQty(availableAtSource, item.unit)}).",
                            color = CrimsonError,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.testTag("transfer_exceeds_error")
                        )
                    } else if (parsedQty > 0.0 && source != dest) {
                        val remSource = (availableAtSource - parsedQty).coerceAtLeast(0.0)
                        val newDest = item.qtyIn(dest) + parsedQty
                        Surface(
                            color = EmeraldPrimary.copy(alpha = 0.08f),
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("transfer_projection_preview")
                        ) {
                            Text(
                                "${source.label}: ${FormatUtils.formatEditableQty(remSource).ifBlank { "0" }} ${item.unit} left • " +
                                    "${dest.label}: ${FormatUtils.formatEditableQty(newDest)} ${item.unit}",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldPrimary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Dispatch / Transfer Notes") },
                        modifier = Modifier.testTag("transfer_notes_input")
                    )
                }
            }
        },
        confirmButton = {
            val item = selectedItem
            Button(
                onClick = { item?.let { onSubmit(it, source, dest, parsedQty, reason, notes) } },
                enabled = !isSubmitting && item != null && source != dest && parsedQty > 0.0 && parsedQty <= availableAtSource,
                modifier = Modifier.testTag("transfer_submit_button")
            ) { Text("Dispatch Transfer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun StockAdjustmentApprovalDialog(
    item: InventoryItem,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (StockLocation, Double, String) -> Unit
) {
    var loc by remember { mutableStateOf(BusinessCalculations.highestStockLocationFor(item)) }
    var delta by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Request Stock Adjustment — ${item.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Stock write-offs or physical audit adjustments require Owner/Manager approval before modifying balances.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberWarning
                )
                DropdownSelector(
                    label = "Department Store",
                    options = StockLocation.entries,
                    selected = loc,
                    itemLabel = { "${it.label} (${FormatUtils.formatQty(item.qtyIn(it), item.unit)})" },
                    onSelected = { loc = it }
                )
                OutlinedTextField(
                    value = delta,
                    onValueChange = { delta = it },
                    label = { Text("Quantity Delta (e.g. -2 or +5)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.testTag("adj_delta_input")
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason / Physical Count Ref") },
                    modifier = Modifier.testTag("adj_reason_input")
                )
            }
        },
        confirmButton = {
            val d = delta.toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onSubmit(loc, d, reason) },
                enabled = !isSubmitting && d != 0.0 && reason.isNotBlank(),
                modifier = Modifier.testTag("adj_submit_button")
            ) { Text("Submit Request") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
