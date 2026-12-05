package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.export.ReportExportService
import com.example.domain.logic.FormatUtils
import com.example.domain.logic.RoleCapabilities
import com.example.domain.model.AuditLog
import com.example.domain.model.Department
import com.example.domain.model.Farm
import com.example.domain.model.StaffRole
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.Slate600
import com.example.ui.viewmodel.FarmOperationalSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AuditActorOption(
    val key: String,
    val displayName: String,
    val roleLabel: String
)

fun formatAuditEntityLabel(raw: String): String {
    return when (raw.trim()) {
        "Flock" -> "Flock"
        "CropCycle" -> "Crop Cycle"
        "Plot" -> "Plot"
        "FarmingSeason" -> "Season"
        "InventoryItem" -> "Inventory SKU"
        "StockTransfer" -> "Stock Transfer"
        "Sale" -> "POS Sale"
        "Purchase" -> "Purchase"
        "LedgerEntry" -> "Ledger Entry"
        "Customer" -> "Customer"
        "Supplier" -> "Supplier"
        "ApprovalRequest" -> "Approval"
        "FarmTask" -> "Task"
        "FarmMember" -> "Staff Member"
        "FarmInvite" -> "Staff Invite"
        "Farm" -> "Workspace"
        else -> raw.replace('_', ' ')
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .trim()
            .ifBlank { "Record" }
    }
}

fun formatAuditActionLabel(raw: String): String {
    return raw.replace('_', ' ').trim().uppercase().ifBlank { "EVENT" }
}

fun filterAuditLogs(
    logs: List<AuditLog>,
    query: String,
    department: Department?,
    entityType: String?,
    actorKey: String?
): List<AuditLog> {
    val cleanQuery = query.trim()
    return logs.filter { log ->
        val deptOk = department == null || log.department == department.wire
        val entityOk = entityType == null || log.entityType.equals(entityType, ignoreCase = true)
        val logActorKey = log.actorUid.ifBlank { log.actorName }
        val actorOk = actorKey == null || logActorKey == actorKey
        val searchOk = cleanQuery.isBlank() ||
            log.summary.contains(cleanQuery, ignoreCase = true) ||
            log.action.contains(cleanQuery, ignoreCase = true) ||
            log.actorName.contains(cleanQuery, ignoreCase = true) ||
            log.actorUid.contains(cleanQuery, ignoreCase = true) ||
            log.entityType.contains(cleanQuery, ignoreCase = true) ||
            log.entityId.contains(cleanQuery, ignoreCase = true) ||
            Department.fromWire(log.department).label.contains(cleanQuery, ignoreCase = true)
        deptOk && entityOk && actorOk && searchOk
    }
}

fun buildAuditFilterDescription(
    query: String,
    department: Department?,
    entityType: String?,
    actorOptions: List<AuditActorOption>,
    selectedActorKey: String?
): String {
    val parts = buildList {
        department?.let { add("Dept: ${it.label}") }
        entityType?.let { add("Entity: ${formatAuditEntityLabel(it)}") }
        selectedActorKey?.let { key ->
            val label = actorOptions.firstOrNull { it.key == key }?.displayName ?: key
            add("Actor: $label")
        }
        if (query.isNotBlank()) add("Search: \"${query.trim()}\"")
    }
    return if (parts.isEmpty()) "All departments, record types & staff" else parts.joinToString(" | ")
}

private fun departmentAccentColor(department: Department): Color = when (department) {
    Department.POULTRY -> AmberWarning
    Department.CROPS -> EmeraldPrimary
    Department.RETAIL_SHOP -> CobaltAccent
    Department.GENERAL_FARM -> Slate600
}

@Composable
fun ActivityLogScreen(
    farm: Farm,
    capabilities: RoleCapabilities,
    snapshot: FarmOperationalSnapshot,
    onExportMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    AuditTrailContent(
        farmName = farm.name,
        auditLogs = snapshot.auditLogs,
        capabilities = capabilities,
        onExportMessage = onExportMessage,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditTrailContent(
    farmName: String,
    auditLogs: List<AuditLog>,
    capabilities: RoleCapabilities,
    onExportMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!capabilities.canViewAuditLogs) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp)
                .testTag("activity_log_restricted_card")
        ) {
            EmptyStateCard(
                icon = Icons.Default.Lock,
                title = "Activity Log Restricted",
                description = "System-wide compliance logs are visible to Owners, Farm Managers, and Accountants."
            )
        }
        return
    }

    val context = LocalContext.current
    var search by remember { mutableStateOf("") }
    var deptFilter by remember { mutableStateOf<Department?>(null) }
    var entityFilter by remember { mutableStateOf<String?>(null) }
    var actorFilterKey by remember { mutableStateOf<String?>(null) }
    var inspectedLog by remember { mutableStateOf<AuditLog?>(null) }

    val entityOptions = remember(auditLogs) {
        auditLogs.map { it.entityType.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedBy { formatAuditEntityLabel(it) }
    }

    val actorOptions = remember(auditLogs) {
        auditLogs.mapNotNull { log ->
            val key = log.actorUid.ifBlank { log.actorName }
            if (key.isBlank()) null
            else AuditActorOption(
                key = key,
                displayName = log.actorName.ifBlank { "Staff (${key.take(6)})" },
                roleLabel = StaffRole.fromWire(log.actorRole).label
            )
        }.distinctBy { it.key }.sortedBy { it.displayName.lowercase(Locale.US) }
    }

    val filtered = remember(auditLogs, search, deptFilter, entityFilter, actorFilterKey) {
        filterAuditLogs(
            logs = auditLogs,
            query = search,
            department = deptFilter,
            entityType = entityFilter,
            actorKey = actorFilterKey
        )
    }

    val filterDescription = remember(search, deptFilter, entityFilter, actorOptions, actorFilterKey) {
        buildAuditFilterDescription(
            query = search,
            department = deptFilter,
            entityType = entityFilter,
            actorOptions = actorOptions,
            selectedActorKey = actorFilterKey
        )
    }

    val hasActiveFilters = search.isNotBlank() || deptFilter != null || entityFilter != null || actorFilterKey != null

    val exportSlug = remember {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        "mamafarm_activity_log_$stamp"
    }

    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val csv = ReportExportService.generateAuditCsv(
                    farmName = farmName,
                    logs = filtered,
                    filterDescription = filterDescription
                )
                context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
            }.onSuccess {
                onExportMessage("Exported ${filtered.size} audit event(s) to CSV.")
            }.onFailure {
                onExportMessage(it.localizedMessage ?: "Audit CSV export failed.")
            }
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    ReportExportService.writeAuditPdf(
                        output = out,
                        farmName = farmName,
                        logs = filtered,
                        filterDescription = filterDescription
                    )
                }
            }.onSuccess {
                onExportMessage("Saved ${filtered.size} audit event(s) to PDF.")
            }.onFailure {
                onExportMessage(it.localizedMessage ?: "Audit PDF export failed.")
            }
        }
    }

    val resetFilters = {
        search = ""
        deptFilter = null
        entityFilter = null
        actorFilterKey = null
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("activity_log_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(Modifier.height(6.dp))
            SectionHeader(
                title = "Compliance Activity Log",
                subtitle = "Timestamped system-wide audit trail across farm departments"
            )
        }

        item {
            ComplianceSummaryCard(
                matchedCount = filtered.size,
                totalCount = auditLogs.size,
                activeDeptCount = filtered.map { it.department }.distinct().size,
                activeActorCount = filtered.map { it.actorUid.ifBlank { it.actorName } }.filter { it.isNotBlank() }.distinct().size
            )
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Search action, actor, record ID, or summary") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (search.isNotBlank()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("activity_search_input")
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Department",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = deptFilter == null,
                        onClick = { deptFilter = null },
                        label = { Text("All") },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("activity_dept_chip_all")
                    )
                    Department.entries.forEach { dept ->
                        FilterChip(
                            selected = deptFilter == dept,
                            onClick = { deptFilter = if (deptFilter == dept) null else dept },
                            label = { Text(dept.label) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("activity_dept_chip_${dept.wire}")
                        )
                    }
                }
            }
        }

        if (entityOptions.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Record Type",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = entityFilter == null,
                            onClick = { entityFilter = null },
                            label = { Text("All Records") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("activity_entity_chip_all")
                        )
                        entityOptions.forEach { entity ->
                            FilterChip(
                                selected = entityFilter == entity,
                                onClick = { entityFilter = if (entityFilter == entity) null else entity },
                                label = { Text(formatAuditEntityLabel(entity)) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("activity_entity_chip_$entity")
                            )
                        }
                    }
                }
            }
        }

        if (actorOptions.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Staff Actor",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = actorFilterKey == null,
                            onClick = { actorFilterKey = null },
                            label = { Text("All Staff") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("activity_actor_chip_all")
                        )
                        actorOptions.forEach { actor ->
                            FilterChip(
                                selected = actorFilterKey == actor.key,
                                onClick = { actorFilterKey = if (actorFilterKey == actor.key) null else actor.key },
                                label = { Text(actor.displayName) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("activity_actor_chip_${actor.key}")
                            )
                        }
                    }
                }
            }
        }

        item {
            AnimatedVisibility(visible = hasActiveFilters) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = filterDescription,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = resetFilters,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("activity_clear_filters_button")
                        ) {
                            Icon(Icons.Default.FilterAltOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear")
                        }
                    }
                }
            }
        }

        item {
            AuditExportActionBar(
                filteredCount = filtered.size,
                onExportCsv = { csvLauncher.launch("$exportSlug.csv") },
                onExportPdf = { pdfLauncher.launch("$exportSlug.pdf") },
                onSharePdf = {
                    runCatching {
                        val intent = ReportExportService.shareCacheFileIntent(
                            context = context,
                            fileName = "$exportSlug.pdf",
                            mimeType = "application/pdf",
                            writer = { out ->
                                ReportExportService.writeAuditPdf(
                                    output = out,
                                    farmName = farmName,
                                    logs = filtered,
                                    filterDescription = filterDescription
                                )
                            }
                        )
                        context.startActivity(Intent.createChooser(intent, "Share Compliance Activity Log"))
                    }.onFailure {
                        onExportMessage(it.localizedMessage ?: "Unable to share audit log.")
                    }
                }
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Default.History,
                    title = if (auditLogs.isEmpty()) "No Activity Recorded Yet" else "No Matching Audit Events",
                    description = if (auditLogs.isEmpty()) {
                        "Operational actions across Poultry, Crops, Inventory, Retail Shop, and Team workflows will appear here automatically."
                    } else {
                        "No audit events matched your current filters ($filterDescription)."
                    },
                    actionLabel = if (hasActiveFilters) "Reset Filters" else null,
                    onAction = if (hasActiveFilters) resetFilters else null
                )
            }
        } else {
            items(filtered.take(120), key = { it.id.ifBlank { "${it.action}_${it.entityId}_${it.summary}" } }) { log ->
                AuditEventCard(
                    log = log,
                    onClick = { inspectedLog = log }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    inspectedLog?.let { selected ->
        AuditEventDetailSheet(
            log = selected,
            onCopyRecord = { formatted ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("MamaFarm Audit Record", formatted))
                onExportMessage("Compliance event details copied.")
            },
            onDismiss = { inspectedLog = null }
        )
    }
}

@Composable
private fun ComplianceSummaryCard(
    matchedCount: Int,
    totalCount: Int,
    activeDeptCount: Int,
    activeActorCount: Int
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("activity_summary_strip"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SummaryMetricColumn(
                label = "Matched Events",
                value = if (matchedCount == totalCount) "$matchedCount" else "$matchedCount / $totalCount",
                accent = EmeraldPrimary
            )
            SummaryMetricColumn(
                label = "Departments",
                value = "$activeDeptCount",
                accent = CobaltAccent
            )
            SummaryMetricColumn(
                label = "Staff Actors",
                value = "$activeActorCount",
                accent = AmberWarning
            )
        }
    }
}

@Composable
private fun SummaryMetricColumn(
    label: String,
    value: String,
    accent: Color
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MonoTextStyle.copy(
                fontSize = MaterialTheme.typography.titleMedium.fontSize,
                fontWeight = FontWeight.Bold
            ),
            color = accent
        )
    }
}

@Composable
private fun AuditExportActionBar(
    filteredCount: Int,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
    onSharePdf: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("activity_export_bar"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Filtered Audit Export ($filteredCount event(s))",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onExportCsv,
                    enabled = filteredCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("activity_export_csv_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CSV", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onExportPdf,
                    enabled = filteredCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("activity_export_pdf_button")
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save PDF", maxLines = 1)
                }
                Button(
                    onClick = onSharePdf,
                    enabled = filteredCount > 0,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("activity_share_pdf_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun AuditEventCard(
    log: AuditLog,
    onClick: () -> Unit
) {
    val dept = Department.fromWire(log.department)
    val deptColor = departmentAccentColor(dept)
    val roleLabel = StaffRole.fromWire(log.actorRole).label
    val timestampLabel = log.createdAt?.toDate()?.time?.let { FormatUtils.formatDateTime(it) } ?: "Pending sync"
    val entityTag = formatAuditEntityLabel(log.entityType) +
        if (log.entityId.isNotBlank()) " #${log.entityId.take(8)}" else ""

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("activity_log_card_${log.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    StatusPill(dept.label.uppercase(), deptColor)
                    StatusPill(formatAuditActionLabel(log.action), CobaltAccent)
                }
                Text(
                    text = timestampLabel,
                    style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = log.summary.ifBlank { "Recorded ${log.action} on ${log.entityType}" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${log.actorName.ifBlank { "System" }} ($roleLabel)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = entityTag,
                        style = MonoTextStyle.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = "Inspect audit record",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditEventDetailSheet(
    log: AuditLog,
    onCopyRecord: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dept = Department.fromWire(log.department)
    val roleLabel = StaffRole.fromWire(log.actorRole).label
    val timestampLabel = log.createdAt?.toDate()?.time?.let { FormatUtils.formatDateTime(it) }
        ?: "Pending server timestamp"

    val formattedClipboardText = remember(log) {
        buildString {
            appendLine("MamaFarm Audit Record")
            appendLine("Timestamp: $timestampLabel")
            appendLine("Department: ${dept.label}")
            appendLine("Action: ${log.action}")
            appendLine("Record: ${log.entityType} (${log.entityId.ifBlank { "N/A" }})")
            appendLine("Actor: ${log.actorName} ($roleLabel) [UID: ${log.actorUid.ifBlank { "N/A" }}]")
            appendLine("Audit ID: ${log.id.ifBlank { "Pending" }}")
            append("Summary: ${log.summary}")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("activity_detail_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Audit Record Inspection",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(dept.label.uppercase(), departmentAccentColor(dept))
                StatusPill(formatAuditActionLabel(log.action), CobaltAccent)
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = log.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                )
            }

            HorizontalDivider()

            AuditDetailField("Timestamp", timestampLabel)
            AuditDetailField("Staff Actor", "${log.actorName.ifBlank { "System" }} ($roleLabel)")
            AuditDetailField("Actor UID", log.actorUid.ifBlank { "N/A" }, monospace = true)
            AuditDetailField("Record Type", "${formatAuditEntityLabel(log.entityType)} (${log.entityType})")
            AuditDetailField("Record ID", log.entityId.ifBlank { "N/A" }, monospace = true)
            AuditDetailField("Audit Log ID", log.id.ifBlank { "Pending" }, monospace = true)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onCopyRecord(formattedClipboardText) },
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("activity_detail_copy_button")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Record")
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("activity_detail_close_button")
                ) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
private fun AuditDetailField(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.38f)
        )
        Text(
            text = value,
            style = if (monospace) {
                MonoTextStyle.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize)
            } else {
                MaterialTheme.typography.bodySmall
            },
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.62f)
        )
    }
}
