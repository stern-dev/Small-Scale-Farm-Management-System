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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Egg
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.logic.BusinessCalculations
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.BirdType
import com.example.domain.model.Farm
import com.example.domain.model.FarmMember
import com.example.domain.model.Flock
import com.example.domain.model.InventoryCategory
import com.example.domain.model.InventoryItem
import com.example.domain.model.PaymentMethod
import com.example.domain.model.PoultryLog
import com.example.domain.model.StockLocation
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

enum class PoultrySubView(val label: String) {
    FLOCKS("Flocks"),
    PRODUCTION("Production"),
    MORTALITY("Mortality")
}

private enum class PoultryActionKind {
    EGGS,
    HARVEST,
    FEED,
    MORTALITY,
    HEALTH
}

@Composable
internal fun PoultryTab(
    farm: Farm,
    member: FarmMember,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    isSubmitting: Boolean,
    viewModel: FarmDataViewModel
) {
    PoultryManagementContent(
        flocks = snapshot.flocks,
        poultryLogs = snapshot.poultryLogs,
        inventory = snapshot.inventory,
        capabilities = capabilities,
        isSubmitting = isSubmitting,
        onCreateFlock = { name, type, house, count, cost, postExp, method, code, defaultProduceId ->
            viewModel.createFlock(farm, member, name, type, house, count, cost, postExp, method, code, defaultProduceId)
        },
        onRecordEggs = { flockId, collected, rejected, itemId, creditQty, autoTransfer, notes ->
            viewModel.recordEggProduction(farm, member, flockId, collected, rejected, itemId, creditQty, autoTransfer, notes)
        },
        onRecordHarvest = { flockId, birdsHarvested, dressedWeightKg, itemId, creditQty, autoTransfer, notes ->
            viewModel.recordBirdHarvest(farm, member, flockId, birdsHarvested, dressedWeightKg, itemId, creditQty, autoTransfer, notes)
        },
        onRecordFeed = { flockId, itemId, loc, qty, notes ->
            viewModel.recordFeedIssue(farm, member, flockId, itemId, loc, qty, notes)
        },
        onRecordMortalityOrHealth = { flockId, isMort, count, cost, method, code, notes ->
            viewModel.recordMortalityOrHealth(farm, member, flockId, isMort, count, cost, method, code, notes)
        }
    )
}

@Composable
fun PoultryManagementContent(
    flocks: List<Flock>,
    poultryLogs: List<PoultryLog>,
    inventory: List<InventoryItem>,
    capabilities: RoleCapabilities,
    isSubmitting: Boolean,
    onCreateFlock: (String, BirdType, String, Long, Double, Boolean, PaymentMethod, String?, String?) -> Unit,
    onRecordEggs: (String, Long, Long, String?, Double, Boolean, String) -> Unit,
    onRecordHarvest: (String, Long, Double, String?, Double, Boolean, String) -> Unit,
    onRecordFeed: (String, String, StockLocation, Double, String) -> Unit,
    onRecordMortalityOrHealth: (String, Boolean, Long, Double, PaymentMethod, String?, String) -> Unit
) {
    var activeSubView by remember { mutableStateOf(PoultrySubView.FLOCKS) }
    var selectedFlockFilterId by remember { mutableStateOf<String?>(null) }

    var showNewFlock by remember { mutableStateOf(false) }
    var eggFlock by remember { mutableStateOf<Flock?>(null) }
    var harvestFlock by remember { mutableStateOf<Flock?>(null) }
    var feedFlock by remember { mutableStateOf<Flock?>(null) }
    var healthDialogTarget by remember { mutableStateOf<Pair<Flock, Boolean>?>(null) }
    var pickerAction by remember { mutableStateOf<PoultryActionKind?>(null) }

    val activeFlocks = remember(flocks) { flocks.filter { it.status == "active" } }
    val selectedFlock = remember(flocks, selectedFlockFilterId) {
        flocks.firstOrNull { it.id == selectedFlockFilterId }
    }

    val openActionForFlock: (Flock, PoultryActionKind) -> Unit = { flock, kind ->
        when (kind) {
            PoultryActionKind.EGGS -> eggFlock = flock
            PoultryActionKind.HARVEST -> harvestFlock = flock
            PoultryActionKind.FEED -> feedFlock = flock
            PoultryActionKind.MORTALITY -> healthDialogTarget = flock to true
            PoultryActionKind.HEALTH -> healthDialogTarget = flock to false
        }
    }

    val triggerQuickAction: (PoultryActionKind) -> Unit = { kind ->
        val filteredActive = selectedFlock?.takeIf { it.status == "active" }
        when {
            filteredActive != null -> openActionForFlock(filteredActive, kind)
            activeFlocks.size == 1 -> openActionForFlock(activeFlocks.first(), kind)
            activeFlocks.isNotEmpty() -> pickerAction = kind
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sub-view switcher (`Flocks` | `Production` | `Mortality`)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PoultrySubView.entries.forEach { view ->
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
                        .testTag("poultry_subview_${view.name.lowercase()}")
                )
            }
        }

        AnimatedContent(
            targetState = activeSubView,
            transitionSpec = {
                fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(160))
            },
            label = "poultry_subview_transition",
            modifier = Modifier.weight(1f)
        ) { view ->
            when (view) {
                PoultrySubView.FLOCKS -> PoultryFlocksView(
                    flocks = flocks,
                    inventory = inventory,
                    capabilities = capabilities,
                    onAddFlock = { showNewFlock = true },
                    onEggAction = { eggFlock = it },
                    onHarvestAction = { harvestFlock = it },
                    onFeedAction = { feedFlock = it },
                    onMortalityAction = { healthDialogTarget = it to true },
                    onInspectProductionLogs = { flock ->
                        selectedFlockFilterId = flock.id
                        activeSubView = PoultrySubView.PRODUCTION
                    },
                    onInspectMortalityLogs = { flock ->
                        selectedFlockFilterId = flock.id
                        activeSubView = PoultrySubView.MORTALITY
                    }
                )

                PoultrySubView.PRODUCTION -> PoultryProductionView(
                    flocks = flocks,
                    poultryLogs = poultryLogs,
                    inventory = inventory,
                    capabilities = capabilities,
                    selectedFlock = selectedFlock,
                    onClearFlockFilter = { selectedFlockFilterId = null },
                    onSelectFlockFilter = { selectedFlockFilterId = it },
                    onQuickEggs = { triggerQuickAction(PoultryActionKind.EGGS) },
                    onQuickHarvest = { triggerQuickAction(PoultryActionKind.HARVEST) },
                    onQuickFeed = { triggerQuickAction(PoultryActionKind.FEED) }
                )

                PoultrySubView.MORTALITY -> PoultryMortalityView(
                    flocks = flocks,
                    poultryLogs = poultryLogs,
                    capabilities = capabilities,
                    selectedFlock = selectedFlock,
                    onClearFlockFilter = { selectedFlockFilterId = null },
                    onSelectFlockFilter = { selectedFlockFilterId = it },
                    onQuickMortality = { triggerQuickAction(PoultryActionKind.MORTALITY) },
                    onQuickVetHealth = { triggerQuickAction(PoultryActionKind.HEALTH) }
                )
            }
        }
    }

    pickerAction?.let { kind ->
        FlockPickerDialog(
            activeFlocks = activeFlocks,
            actionTitle = when (kind) {
                PoultryActionKind.EGGS -> "Select Flock for Egg Logging"
                PoultryActionKind.HARVEST -> "Select Flock to Harvest"
                PoultryActionKind.FEED -> "Select Flock for Feed Issue"
                PoultryActionKind.MORTALITY -> "Select Flock for Mortality Log"
                PoultryActionKind.HEALTH -> "Select Flock for Vet / Health"
            },
            onDismiss = { pickerAction = null },
            onSelect = { chosen ->
                pickerAction = null
                openActionForFlock(chosen, kind)
            }
        )
    }

    if (showNewFlock) {
        val produceOptions = remember(inventory) {
            inventory.filter {
                it.category == InventoryCategory.EGGS.wire || it.category == InventoryCategory.MEAT.wire
            }
        }
        NewFlockDialog(
            produceItems = produceOptions,
            isSubmitting = isSubmitting,
            onDismiss = { showNewFlock = false },
            onSubmit = { name, type, house, count, cost, postExp, method, code, defaultProduceId ->
                onCreateFlock(name, type, house, count, cost, postExp, method, code, defaultProduceId)
                showNewFlock = false
            }
        )
    }

    eggFlock?.let { flock ->
        EggCollectionDialog(
            flock = flock,
            eggItems = inventory.filter { it.category == InventoryCategory.EGGS.wire },
            isSubmitting = isSubmitting,
            onDismiss = { eggFlock = null },
            onSubmit = { collected, rejected, itemId, creditQty, autoTransfer, notes ->
                onRecordEggs(flock.id, collected, rejected, itemId, creditQty, autoTransfer, notes)
                eggFlock = null
            }
        )
    }

    harvestFlock?.let { flock ->
        BirdHarvestDialog(
            flock = flock,
            meatItems = inventory.filter { it.category == InventoryCategory.MEAT.wire },
            isSubmitting = isSubmitting,
            onDismiss = { harvestFlock = null },
            onSubmit = { birdsHarvested, dressedWeightKg, itemId, creditQty, autoTransfer, notes ->
                onRecordHarvest(flock.id, birdsHarvested, dressedWeightKg, itemId, creditQty, autoTransfer, notes)
                harvestFlock = null
            }
        )
    }

    feedFlock?.let { flock ->
        FeedIssueDialog(
            flock = flock,
            inventory = inventory,
            isSubmitting = isSubmitting,
            onDismiss = { feedFlock = null },
            onSubmit = { itemId, loc, qty, notes ->
                onRecordFeed(flock.id, itemId, loc, qty, notes)
                feedFlock = null
            }
        )
    }

    healthDialogTarget?.let { (flock, startAsMortality) ->
        MortalityHealthDialog(
            flock = flock,
            initialMortalityMode = startAsMortality,
            isSubmitting = isSubmitting,
            onDismiss = { healthDialogTarget = null },
            onSubmit = { isMort, count, cost, method, code, notes ->
                onRecordMortalityOrHealth(flock.id, isMort, count, cost, method, code, notes)
                healthDialogTarget = null
            }
        )
    }
}

@Composable
private fun PoultryFlocksView(
    flocks: List<Flock>,
    inventory: List<InventoryItem>,
    capabilities: RoleCapabilities,
    onAddFlock: () -> Unit,
    onEggAction: (Flock) -> Unit,
    onHarvestAction: (Flock) -> Unit,
    onFeedAction: (Flock) -> Unit,
    onMortalityAction: (Flock) -> Unit,
    onInspectProductionLogs: (Flock) -> Unit,
    onInspectMortalityLogs: (Flock) -> Unit
) {
    var statusFilter by remember { mutableStateOf("active") }
    var typeFilter by remember { mutableStateOf<BirdType?>(null) }

    val totalLive = flocks.filter { it.status == "active" }.sumOf { it.currentCount }
    val totalInitial = flocks.sumOf { it.initialCount }.coerceAtLeast(1L)
    val totalMortality = flocks.sumOf { it.totalMortality }
    val overallMortPct = (totalMortality.toDouble() / totalInitial.toDouble()) * 100.0
    val totalUsableEggs = flocks.sumOf { it.totalEggsUsable }

    val filteredFlocks = remember(flocks, statusFilter, typeFilter) {
        flocks.filter { flock ->
            val matchesStatus = when (statusFilter) {
                "all" -> true
                "active" -> flock.status == "active"
                else -> flock.status != "active"
            }
            val matchesType = typeFilter == null || flock.birdType == typeFilter?.wire
            matchesStatus && matchesType
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("poultry_flocks_list"),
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
                        Text("Live Birds", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$totalLive", style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize))
                    }
                    Column {
                        Text("Usable Eggs", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$totalUsableEggs", style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize), color = EmeraldPrimary)
                    }
                    Column {
                        Text("Mortality Rate", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            FormatUtils.formatPercent(overallMortPct),
                            style = MonoTextStyle.copy(fontWeight = FontWeight.Bold, fontSize = MaterialTheme.typography.titleLarge.fontSize),
                            color = if (overallMortPct > 5.0) CrimsonError else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        item {
            LivePoultryStockStrip(inventory = inventory)
        }

        item {
            SectionHeader(
                title = "Poultry Flocks",
                subtitle = "${filteredFlocks.size} shown • ${flocks.size} total",
                actionLabel = if (capabilities.canManagePoultry) "+ New Flock" else null,
                onAction = if (capabilities.canManagePoultry) onAddFlock else null
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChipRow(
                    items = listOf("active" to "Active", "all" to "All", "depleted" to "Depleted"),
                    selected = listOf("active" to "Active", "all" to "All", "depleted" to "Depleted").first { it.first == statusFilter },
                    label = { it.second },
                    onSelect = { statusFilter = it.first }
                )
                FilterChipRow(
                    items = listOf<BirdType?>(null) + BirdType.entries,
                    selected = typeFilter,
                    label = { it?.label ?: "All Types" },
                    onSelect = { typeFilter = it }
                )
            }
        }

        if (filteredFlocks.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Egg,
                    title = if (flocks.isEmpty()) "No Poultry Flocks Yet" else "No Matching Flocks",
                    description = if (flocks.isEmpty()) {
                        "Register a flock (Layers, Broilers, or Kienyeji) to track daily egg trays, feed issuance, mortality, and cost per egg."
                    } else {
                        "Try switching flock status or bird type filters."
                    },
                    actionLabel = if (flocks.isEmpty() && capabilities.canManagePoultry) "Add First Flock" else null,
                    onAction = if (flocks.isEmpty() && capabilities.canManagePoultry) onAddFlock else null
                )
            }
        } else {
            items(filteredFlocks, key = { it.id }) { flock ->
                FlockTrackingCard(
                    flock = flock,
                    capabilities = capabilities,
                    onEggAction = { onEggAction(flock) },
                    onHarvestAction = { onHarvestAction(flock) },
                    onFeedAction = { onFeedAction(flock) },
                    onMortalityAction = { onMortalityAction(flock) },
                    onInspectProductionLogs = { onInspectProductionLogs(flock) },
                    onInspectMortalityLogs = { onInspectMortalityLogs(flock) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun LivePoultryStockStrip(inventory: List<InventoryItem>) {
    val poultrySkus = remember(inventory) {
        inventory.filter {
            it.category == InventoryCategory.EGGS.wire ||
                it.category == InventoryCategory.MEAT.wire ||
                it.category == InventoryCategory.FEED.wire ||
                (it.category == InventoryCategory.CROP_PRODUCE.wire && it.cropQty > 0.0)
        }
    }

    Column(
        modifier = Modifier.testTag("live_poultry_stock_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Inventory2, contentDescription = null, tint = CobaltAccent, modifier = Modifier.size(18.dp))
                Text(
                    "Live Poultry Store Stock",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                "${poultrySkus.size} linked SKU(s)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (poultrySkus.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    "Add Egg, Poultry Meat, or Feed SKUs in Inventory to see live Poultry Unit balances here.",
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
                items(poultrySkus, key = { it.id }) { item ->
                    val isLow = item.totalQty <= item.reorderThreshold
                    val primaryLocQty = if (item.category == InventoryCategory.CROP_PRODUCE.wire) item.cropQty else item.poultryQty
                    val primaryLocLabel = if (item.category == InventoryCategory.CROP_PRODUCE.wire) "Crop Store" else "Poultry Store"
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            1.dp,
                            if (isLow) AmberWarning.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.testTag("poultry_stock_card_${item.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${FormatUtils.formatQty(primaryLocQty, item.unit)} ($primaryLocLabel)",
                                style = MonoTextStyle.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isLow) AmberWarning else EmeraldPrimary
                            )
                            Text(
                                "Shop ${FormatUtils.formatQty(item.retailQty, "")} • Cent ${FormatUtils.formatQty(item.centralStoreQty, "")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlockTrackingCard(
    flock: Flock,
    capabilities: RoleCapabilities,
    onEggAction: () -> Unit,
    onHarvestAction: () -> Unit,
    onFeedAction: () -> Unit,
    onMortalityAction: () -> Unit,
    onInspectProductionLogs: () -> Unit,
    onInspectMortalityLogs: () -> Unit
) {
    val mortPct = BusinessCalculations.flockMortalityRatePercent(flock)
    val costPerEgg = BusinessCalculations.feedCostPerUsableEgg(flock)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("flock_card_${flock.id}")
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
                            onClick = onEggAction,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("flock_eggs_${flock.id}")
                        ) { Text("Eggs") }
                        Button(
                            onClick = onHarvestAction,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("flock_harvest_${flock.id}")
                        ) { Text("Harvest") }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onFeedAction,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("flock_feed_${flock.id}")
                        ) { Text("Feed") }
                        OutlinedButton(
                            onClick = onMortalityAction,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("flock_health_${flock.id}")
                        ) { Text("Mortality / Vet") }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onInspectProductionLogs,
                    modifier = Modifier.testTag("flock_view_production_${flock.id}")
                ) {
                    Text("Production Logs")
                }
                TextButton(
                    onClick = onInspectMortalityLogs,
                    modifier = Modifier.testTag("flock_view_mortality_${flock.id}")
                ) {
                    Text("Mortality History")
                }
            }
        }
    }
}

@Composable
private fun PoultryProductionView(
    flocks: List<Flock>,
    poultryLogs: List<PoultryLog>,
    inventory: List<InventoryItem>,
    capabilities: RoleCapabilities,
    selectedFlock: Flock?,
    onClearFlockFilter: () -> Unit,
    onSelectFlockFilter: (String?) -> Unit,
    onQuickEggs: () -> Unit,
    onQuickHarvest: () -> Unit,
    onQuickFeed: () -> Unit
) {
    var logTypeFilter by remember { mutableStateOf("all") }
    val activeFlocks = remember(flocks) { flocks.filter { it.status == "active" } }

    val productionLogs = remember(poultryLogs, selectedFlock?.id, logTypeFilter) {
        poultryLogs.filter { log ->
            val isProductionType = log.logType == "egg_collection" ||
                log.logType == "bird_harvest" ||
                log.logType == "feed_issue"
            val matchesFlock = selectedFlock == null || log.flockId == selectedFlock.id
            val matchesFilter = logTypeFilter == "all" || log.logType == logTypeFilter
            isProductionType && matchesFlock && matchesFilter
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("poultry_production_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LivePoultryStockStrip(inventory = inventory)
        }

        if (capabilities.canManagePoultry && activeFlocks.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onQuickEggs,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("production_quick_eggs")
                    ) { Text("+ Eggs", maxLines = 1) }
                    OutlinedButton(
                        onClick = onQuickHarvest,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("production_quick_harvest")
                    ) { Text("+ Harvest", maxLines = 1) }
                    OutlinedButton(
                        onClick = onQuickFeed,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("production_quick_feed")
                    ) { Text("+ Feed", maxLines = 1) }
                }
            }
        }

        item {
            SectionHeader(
                title = "Daily Production & Feed Logs",
                subtitle = selectedFlock?.let { "Filtered: ${it.name}" } ?: "${productionLogs.size} entry(s)",
                actionLabel = if (selectedFlock != null) "Show All Flocks" else null,
                onAction = if (selectedFlock != null) onClearFlockFilter else null
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChipRow(
                    items = listOf(
                        "all" to "All Outputs",
                        "egg_collection" to "Eggs",
                        "bird_harvest" to "Harvests",
                        "feed_issue" to "Feed"
                    ),
                    selected = listOf(
                        "all" to "All Outputs",
                        "egg_collection" to "Eggs",
                        "bird_harvest" to "Harvests",
                        "feed_issue" to "Feed"
                    ).first { it.first == logTypeFilter },
                    label = { it.second },
                    onSelect = { logTypeFilter = it.first }
                )
                if (flocks.size > 1) {
                    FilterChipRow(
                        items = listOf<Flock?>(null) + flocks,
                        selected = selectedFlock,
                        label = { it?.name ?: "All Flocks" },
                        onSelect = { onSelectFlockFilter(it?.id) }
                    )
                }
            }
        }

        if (productionLogs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.Egg,
                    title = "No Production Records Yet",
                    description = "Log daily egg collections, dressed bird harvests, or feed issuance to sync with Poultry and Retail inventory.",
                    actionLabel = if (capabilities.canManagePoultry && activeFlocks.isNotEmpty()) "Log Daily Eggs" else null,
                    onAction = if (capabilities.canManagePoultry && activeFlocks.isNotEmpty()) onQuickEggs else null
                )
            }
        } else {
            items(productionLogs, key = { it.id }) { log ->
                ProductionLogCard(log = log)
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ProductionLogCard(log: PoultryLog) {
    val badgeColor = when (log.logType) {
        "egg_collection" -> EmeraldPrimary
        "bird_harvest" -> CobaltAccent
        else -> AmberWarning
    }
    val typeLabel = when (log.logType) {
        "egg_collection" -> "EGG COLLECTION"
        "bird_harvest" -> "BIRD HARVEST"
        else -> "FEED ISSUE"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("production_log_${log.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(log.flockName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                StatusPill(typeLabel, badgeColor)
            }
            val detail = when (log.logType) {
                "egg_collection" -> buildString {
                    append("Usable: ${log.usableEggs} pcs (${log.eggsRejected} rejected)")
                    if (log.inventoryCreditQty > 0.0) {
                        append(" • Stocked ${FormatUtils.formatEditableQty(log.inventoryCreditQty)}")
                    }
                    if (log.autoTransferredToRetail) append(" -> Retail Shop")
                }
                "bird_harvest" -> buildString {
                    append("Harvested ${log.birdsHarvested} bird(s) (${log.dressedWeightKg} kg)")
                    append(" • Alloc ${FormatUtils.formatKes(log.costKes)}")
                    if (log.inventoryCreditQty > 0.0) {
                        append(" • Stocked ${FormatUtils.formatEditableQty(log.inventoryCreditQty)}")
                    }
                    if (log.autoTransferredToRetail) append(" -> Retail Shop")
                }
                else -> {
                    val src = log.feedSourceLocation?.let { " from ${StockLocation.fromWire(it).label}" } ?: ""
                    "Issued ${log.feedQty}$src • Valuation ${FormatUtils.formatKes(log.costKes)}"
                }
            }
            Text(detail, style = MaterialTheme.typography.bodySmall)
            if (log.notes.isNotBlank()) {
                Text(log.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            log.createdAt?.toDate()?.time?.let { millis ->
                Text(
                    FormatUtils.formatDateTime(millis),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PoultryMortalityView(
    flocks: List<Flock>,
    poultryLogs: List<PoultryLog>,
    capabilities: RoleCapabilities,
    selectedFlock: Flock?,
    onClearFlockFilter: () -> Unit,
    onSelectFlockFilter: (String?) -> Unit,
    onQuickMortality: () -> Unit,
    onQuickVetHealth: () -> Unit
) {
    var recordFilter by remember { mutableStateOf("all") }
    val activeFlocks = remember(flocks) { flocks.filter { it.status == "active" } }
    val highMortalityFlocks = remember(activeFlocks) {
        activeFlocks.filter { BusinessCalculations.flockMortalityRatePercent(it) > 5.0 }
    }

    val filteredRecords = remember(poultryLogs, selectedFlock?.id, recordFilter) {
        poultryLogs.filter { log ->
            val isHealthOrMortality = log.logType == "mortality" || log.logType == "health_event"
            val matchesFlock = selectedFlock == null || log.flockId == selectedFlock.id
            val matchesFilter = recordFilter == "all" || log.logType == recordFilter
            isHealthOrMortality && matchesFlock && matchesFilter
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("poultry_mortality_list"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (highMortalityFlocks.isNotEmpty()) {
            item {
                val names = highMortalityFlocks.joinToString(", ") {
                    "${it.name} (${FormatUtils.formatPercent(BusinessCalculations.flockMortalityRatePercent(it))})"
                }
                Surface(
                    color = CrimsonError.copy(alpha = 0.10f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.4f)),
                    modifier = Modifier.testTag("high_mortality_alert_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = CrimsonError)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Elevated Mortality Alert (> 5%)",
                                style = MaterialTheme.typography.titleSmall,
                                color = CrimsonError,
                                fontWeight = FontWeight.Bold
                            )
                            Text(names, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }

        if (capabilities.canManagePoultry && activeFlocks.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onQuickMortality,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("mortality_quick_log_button")
                    ) { Text("+ Log Mortality") }
                    OutlinedButton(
                        onClick = onQuickVetHealth,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("mortality_quick_vet_button")
                    ) { Text("+ Vet / Health") }
                }
            }
        }

        item {
            SectionHeader(
                title = "Mortality & Vet Records",
                subtitle = selectedFlock?.let { "Filtered: ${it.name}" } ?: "${filteredRecords.size} record(s)",
                actionLabel = if (selectedFlock != null) "Show All Flocks" else null,
                onAction = if (selectedFlock != null) onClearFlockFilter else null
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChipRow(
                    items = listOf(
                        "all" to "All Records",
                        "mortality" to "Mortality",
                        "health_event" to "Vet / Health"
                    ),
                    selected = listOf(
                        "all" to "All Records",
                        "mortality" to "Mortality",
                        "health_event" to "Vet / Health"
                    ).first { it.first == recordFilter },
                    label = { it.second },
                    onSelect = { recordFilter = it.first }
                )
                if (flocks.size > 1) {
                    FilterChipRow(
                        items = listOf<Flock?>(null) + flocks,
                        selected = selectedFlock,
                        label = { it?.name ?: "All Flocks" },
                        onSelect = { onSelectFlockFilter(it?.id) }
                    )
                }
            }
        }

        if (filteredRecords.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.LocalHospital,
                    title = "No Mortality or Health Records",
                    description = "All tracked flocks have zero logged losses or vet events matching this filter.",
                    actionLabel = if (capabilities.canManagePoultry && activeFlocks.isNotEmpty()) "Record Mortality" else null,
                    onAction = if (capabilities.canManagePoultry && activeFlocks.isNotEmpty()) onQuickMortality else null
                )
            }
        } else {
            items(filteredRecords, key = { it.id }) { log ->
                val isMort = log.logType == "mortality"
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.testTag("mortality_log_${log.id}")
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(log.flockName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            StatusPill(
                                if (isMort) "MORTALITY" else "VET / HEALTH",
                                if (isMort) CrimsonError else CobaltAccent
                            )
                        }
                        Text(
                            text = if (isMort) {
                                "Birds Lost: ${log.mortalityCount}"
                            } else {
                                "Treatment Cost: ${FormatUtils.formatKes(log.costKes)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMort) CrimsonError else CobaltAccent
                        )
                        if (log.notes.isNotBlank()) {
                            Text(log.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        log.createdAt?.toDate()?.time?.let { millis ->
                            Text(
                                FormatUtils.formatDateTime(millis),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun FlockPickerDialog(
    activeFlocks: List<Flock>,
    actionTitle: String,
    onDismiss: () -> Unit,
    onSelect: (Flock) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(actionTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                activeFlocks.forEach { flock ->
                    Card(
                        onClick = { onSelect(flock) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.testTag("picker_flock_${flock.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(flock.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "${BirdType.fromWire(flock.birdType).label} • ${flock.houseName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "${flock.currentCount} birds",
                                style = MonoTextStyle.copy(fontWeight = FontWeight.Bold),
                                color = EmeraldPrimary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
