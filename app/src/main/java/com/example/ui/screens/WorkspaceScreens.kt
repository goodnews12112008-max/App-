package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ai.AgencySnapshot
import com.example.logic.AgencyCalculator
import com.example.logic.AgencyMetricsCalculator
import com.example.logic.BackupImportPreview
import com.example.logic.FollowUpBucket
import com.example.model.Client
import com.example.model.CurrencyCode
import com.example.model.DomainHostingRecord
import com.example.model.FollowUp
import com.example.model.FollowUpTargetType
import com.example.model.MessageCategory
import com.example.model.MessageTemplate
import com.example.model.ThemeMode
import com.example.model.UserSettings
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PillTone
import com.example.ui.components.RecordNumberBadge
import com.example.ui.components.SaaSCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusDanger

enum class WorkspaceRoute(val title: String) {
    HUB("Workspace"),
    CREATIVE_STUDIO("Creative Studio"),
    FOLLOW_UPS("Follow-Up Manager"),
    TEMPLATES("Message Library"),
    DOMAINS("Domains & Hosting"),
    REPORTS("Reports & Analytics"),
    ACTIVITY_LOG("Activity Audit Log"),
    BACKUP("Backup & Data"),
    SETTINGS("Settings"),
}

@Composable
fun WorkspaceHubScreen(
    snapshot: AgencySnapshot,
    templateCount: Int,
    onNavigate: (WorkspaceRoute) -> Unit,
) {
    val overdueCount = remember(snapshot.followUps, snapshot.settings.timeZone) {
        val now = System.currentTimeMillis()
        snapshot.followUps.count {
            AgencyMetricsCalculator.classifyFollowUp(it, now, snapshot.settings.timeZone) == FollowUpBucket.OVERDUE
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("Agency Workspace", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Operations tools, creative studio, templates, domain renewals, reports & backups",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
        }

        item {
            WorkspaceMenuCard(
                icon = Icons.Filled.AutoAwesome,
                title = "Agency Creative Studio",
                subtitle = "Create website hero concepts or edit client photos with Nano Banana 2.1",
                badgeText = "AI Images",
                badgeTone = PillTone.ACCENT,
                onClick = { onNavigate(WorkspaceRoute.CREATIVE_STUDIO) },
            )
        }
        item {
            WorkspaceMenuCard(
                icon = Icons.Filled.EventRepeat,
                title = "Follow-Up Manager",
                subtitle = if (overdueCount > 0) "$overdueCount overdue • ${snapshot.followUps.count { !it.completed }} open" else "${snapshot.followUps.count { !it.completed }} active reminders",
                badgeTone = if (overdueCount > 0) PillTone.DANGER else PillTone.NEUTRAL,
                badgeText = if (overdueCount > 0) "$overdueCount Overdue" else null,
                onClick = { onNavigate(WorkspaceRoute.FOLLOW_UPS) },
            )
        }
        item {
            WorkspaceMenuCard(
                icon = Icons.AutoMirrored.Filled.Message,
                title = "Message Library",
                subtitle = "$templateCount saved outreach, pricing, objection & delivery scripts",
                onClick = { onNavigate(WorkspaceRoute.TEMPLATES) },
            )
        }
        item {
            WorkspaceMenuCard(
                icon = Icons.Filled.Language,
                title = "Domains & Hosting",
                subtitle = "${snapshot.domains.size} tracked domains and hosting renewals",
                onClick = { onNavigate(WorkspaceRoute.DOMAINS) },
            )
        }
        item {
            WorkspaceMenuCard(
                icon = Icons.Filled.Analytics,
                title = "Reports & Analytics",
                subtitle = "Lead funnel, project completion & multi-currency revenue breakdown",
                onClick = { onNavigate(WorkspaceRoute.REPORTS) },
            )
        }
        item {
            WorkspaceMenuCard(
                icon = Icons.Filled.History,
                title = "Activity Audit Log",
                subtitle = "${snapshot.activityLogs.size} immutable chronological records",
                onClick = { onNavigate(WorkspaceRoute.ACTIVITY_LOG) },
            )
        }
        item {
            WorkspaceMenuCard(
                icon = Icons.Filled.Backup,
                title = "Backup, Restore & Test Data",
                subtitle = "Export JSON/CSV, preview restore conflicts, manage [TEST] records",
                onClick = { onNavigate(WorkspaceRoute.BACKUP) },
            )
        }
        item {
            WorkspaceMenuCard(
                icon = Icons.Filled.Settings,
                title = "Agency Settings & Account",
                subtitle = "${snapshot.settings.agencyName} • ${snapshot.settings.defaultCountry} (${snapshot.settings.defaultCurrency})",
                onClick = { onNavigate(WorkspaceRoute.SETTINGS) },
            )
        }
    }
}

@Composable
private fun WorkspaceMenuCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String? = null,
    badgeTone: PillTone = PillTone.NEUTRAL,
    onClick: () -> Unit,
) {
    SaaSCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (badgeText != null) {
                StatusPill(badgeText, badgeTone)
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowUpsScreen(
    snapshot: AgencySnapshot,
    onBack: () -> Unit,
    onCreateFollowUp: (FollowUpTargetType, String, Long, String, Long, String, String) -> Unit,
    onToggleComplete: (FollowUp, Boolean) -> Unit,
) {
    BackHandler(onBack = onBack)
    var selectedBucket by remember { mutableStateOf<FollowUpBucket?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val filtered = remember(snapshot.followUps, selectedBucket, snapshot.settings.timeZone) {
        snapshot.followUps.filter { f ->
            val bucket = AgencyMetricsCalculator.classifyFollowUp(f, now, snapshot.settings.timeZone)
            selectedBucket == null || bucket == selectedBucket
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Follow-Up Manager") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Schedule")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedBucket == null,
                    onClick = { selectedBucket = null },
                    label = { Text("All (${snapshot.followUps.size})") },
                )
                FollowUpBucket.entries.forEach { bucket ->
                    val label = when (bucket) {
                        FollowUpBucket.OVERDUE -> "Overdue"
                        FollowUpBucket.DUE_TODAY -> "Due Today"
                        FollowUpBucket.UPCOMING -> "Upcoming"
                        FollowUpBucket.COMPLETED -> "Completed"
                    }
                    FilterChip(
                        selected = selectedBucket == bucket,
                        onClick = { selectedBucket = bucket },
                        label = { Text(label) },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (filtered.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Filled.EventRepeat,
                            title = "No Follow-Ups in View",
                            description = "Schedule follow-ups for leads or clients to stay on top of every conversation.",
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { f ->
                        val bucket = AgencyMetricsCalculator.classifyFollowUp(f, now, snapshot.settings.timeZone)
                        val tone = when (bucket) {
                            FollowUpBucket.OVERDUE -> PillTone.DANGER
                            FollowUpBucket.DUE_TODAY -> PillTone.WARNING
                            FollowUpBucket.UPCOMING -> PillTone.ACCENT
                            FollowUpBucket.COMPLETED -> PillTone.SUCCESS
                        }
                        SaaSCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RecordNumberBadge(f.targetTypeEnum.label, f.targetNumber)
                                StatusPill(
                                    label = when (bucket) {
                                        FollowUpBucket.OVERDUE -> "Overdue"
                                        FollowUpBucket.DUE_TODAY -> "Due Today"
                                        FollowUpBucket.UPCOMING -> "Upcoming"
                                        FollowUpBucket.COMPLETED -> "Completed"
                                    },
                                    tone = tone,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(f.targetName, style = MaterialTheme.typography.titleSmall)
                            Text(f.purpose, style = MaterialTheme.typography.bodySmall)
                            if (f.notes.isNotBlank()) {
                                Text(f.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Scheduled: ${AgencyMetricsCalculator.formatDate(f.scheduledDateMillis, snapshot.settings.dateFormat, snapshot.settings.timeZone)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(onClick = { onToggleComplete(f, !f.completed) }) {
                                    Icon(
                                        if (f.completed) Icons.Filled.Replay else Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (f.completed) "Reopen" else "Complete")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        NewFollowUpChooserDialog(
            snapshot = snapshot,
            onDismiss = { showAddDialog = false },
            onSave = { type, id, num, name, dateMs, purpose, notes ->
                onCreateFollowUp(type, id, num, name, dateMs, purpose, notes)
                showAddDialog = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewFollowUpChooserDialog(
    snapshot: AgencySnapshot,
    onDismiss: () -> Unit,
    onSave: (FollowUpTargetType, String, Long, String, Long, String, String) -> Unit,
) {
    var targetType by remember { mutableStateOf(FollowUpTargetType.LEAD) }
    val activeLeads = remember(snapshot.leads) { snapshot.leads.filter { !it.archived } }
    val activeClients = remember(snapshot.clients) { snapshot.clients.filter { !it.archived } }
    var selectedLead by remember { mutableStateOf(activeLeads.firstOrNull()) }
    var selectedClient by remember { mutableStateOf(activeClients.firstOrNull()) }
    var dropdownExpanded by remember { mutableStateOf(false) }
    var daysOffsetText by remember { mutableStateOf("1") }
    var purpose by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schedule Follow-Up") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = targetType == FollowUpTargetType.LEAD,
                        onClick = { targetType = FollowUpTargetType.LEAD },
                        label = { Text("Lead") },
                    )
                    FilterChip(
                        selected = targetType == FollowUpTargetType.CLIENT,
                        onClick = { targetType = FollowUpTargetType.CLIENT },
                        label = { Text("Client") },
                    )
                }

                ExposedDropdownMenuBox(expanded = dropdownExpanded, onExpandedChange = { dropdownExpanded = it }) {
                    val labelText = if (targetType == FollowUpTargetType.LEAD) {
                        selectedLead?.let { "Lead #${it.leadNumber} — ${it.businessName}" } ?: "No leads available"
                    } else {
                        selectedClient?.let { "Client #${it.clientNumber} — ${it.businessName}" } ?: "No clients available"
                    }
                    OutlinedTextField(
                        value = labelText,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Select Record") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = dropdownExpanded, onDismissRequest = { dropdownExpanded = false }) {
                        if (targetType == FollowUpTargetType.LEAD) {
                            activeLeads.forEach { l ->
                                DropdownMenuItem(
                                    text = { Text("Lead #${l.leadNumber} — ${l.businessName}") },
                                    onClick = { selectedLead = l; dropdownExpanded = false },
                                )
                            }
                        } else {
                            activeClients.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text("Client #${c.clientNumber} — ${c.businessName}") },
                                    onClick = { selectedClient = c; dropdownExpanded = false },
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = daysOffsetText,
                    onValueChange = { daysOffsetText = it },
                    label = { Text("Days from today (0 = today)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = purpose,
                    onValueChange = { purpose = it },
                    label = { Text("Purpose *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            val hasTarget = (targetType == FollowUpTargetType.LEAD && selectedLead != null) ||
                (targetType == FollowUpTargetType.CLIENT && selectedClient != null)
            Button(
                onClick = {
                    val days = daysOffsetText.toLongOrNull() ?: 1L
                    val scheduled = System.currentTimeMillis() + days * 86_400_000L
                    if (targetType == FollowUpTargetType.LEAD) {
                        selectedLead?.let { onSave(FollowUpTargetType.LEAD, it.id, it.leadNumber, it.businessName, scheduled, purpose, notes) }
                    } else {
                        selectedClient?.let { onSave(FollowUpTargetType.CLIENT, it.id, it.clientNumber, it.businessName, scheduled, purpose, notes) }
                    }
                },
                enabled = hasTarget && purpose.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageLibraryScreen(
    templates: List<MessageTemplate>,
    onBack: () -> Unit,
    onSaveTemplate: (String?, MessageCategory, String, String) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val clipboard = LocalClipboardManager.current
    var selectedCategory by remember { mutableStateOf<MessageCategory?>(null) }
    var editingTemplate by remember { mutableStateOf<MessageTemplate?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val filtered = remember(templates, selectedCategory) {
        templates.filter { selectedCategory == null || it.categoryEnum == selectedCategory }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Message Library") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All (${templates.size})") },
                )
                MessageCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.id }) { t ->
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(t.categoryEnum.label, PillTone.ACCENT)
                            Row {
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(t.body))
                                        onShowMessage("Exact message wording copied.")
                                    }
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy exact wording", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { editingTemplate = t }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Edit template", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteTemplate(t.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete template", tint = StatusDanger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Text(t.title, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Text(t.body, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    if (showCreateDialog || editingTemplate != null) {
        TemplateEditorDialog(
            existing = editingTemplate,
            onDismiss = {
                showCreateDialog = false
                editingTemplate = null
            },
            onSave = { id, cat, title, body ->
                onSaveTemplate(id, cat, title, body)
                showCreateDialog = false
                editingTemplate = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateEditorDialog(
    existing: MessageTemplate?,
    onDismiss: () -> Unit,
    onSave: (String?, MessageCategory, String, String) -> Unit,
) {
    var category by remember(existing) { mutableStateOf(existing?.categoryEnum ?: MessageCategory.FIRST_CONTACT) }
    var catExpanded by remember { mutableStateOf(false) }
    var title by remember(existing) { mutableStateOf(existing?.title ?: "") }
    var body by remember(existing) { mutableStateOf(existing?.body ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New Message Template" else "Edit Message Template") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExposedDropdownMenuBox(expanded = catExpanded, onExpandedChange = { catExpanded = it }) {
                    OutlinedTextField(
                        value = category.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                        MessageCategory.entries.forEach { cat ->
                            DropdownMenuItem(text = { Text(cat.label) }, onClick = { category = cat; catExpanded = false })
                        }
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Exact Wording *") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(existing?.id, category, title, body) },
                enabled = title.isNotBlank() && body.isNotBlank(),
            ) { Text("Save Exact Script") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DomainsHostingScreen(
    snapshot: AgencySnapshot,
    onBack: () -> Unit,
    onSaveDomain: (String?, Client?, String, String, Long?, String, Long?, Long, CurrencyCode, String, String) -> Unit,
) {
    BackHandler(onBack = onBack)
    var editingDomain by remember { mutableStateOf<DomainHostingRecord?>(null) }
    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Domains & Hosting") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { showCreate = true }) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (snapshot.domains.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.Language,
                        title = "No Domains Recorded",
                        description = "Track client domain names, registrars, hosting providers, and renewal deadlines.",
                        actionLabel = "Add Domain Record",
                        onAction = { showCreate = true },
                    )
                }
            } else {
                items(snapshot.domains, key = { it.id }) { d ->
                    val now = System.currentTimeMillis()
                    val soonestExpiry = listOfNotNull(d.domainRenewalDateMillis, d.hostingExpiryDateMillis).minOrNull()
                    val daysLeft = soonestExpiry?.let { ((it - now) / 86_400_000L).toInt() }
                    val tone = when {
                        daysLeft == null -> PillTone.NEUTRAL
                        daysLeft < 0 -> PillTone.DANGER
                        daysLeft <= 30 -> PillTone.WARNING
                        else -> PillTone.SUCCESS
                    }
                    val statusLabel = when {
                        daysLeft == null -> "No expiry set"
                        daysLeft < 0 -> "Expired ${-daysLeft}d ago"
                        else -> "Renews in ${daysLeft}d"
                    }

                    SaaSCard(modifier = Modifier.fillMaxWidth(), onClick = { editingDomain = d }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(d.domainName, style = MaterialTheme.typography.titleMedium)
                            StatusPill(statusLabel, tone)
                        }
                        Spacer(Modifier.height(4.dp))
                        if (d.clientNumber != null) {
                            Text("Client #${d.clientNumber} (${d.clientBusinessName})", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            "Domain: ${d.domainProvider.ifBlank { "Unspecified" }} • Hosting: ${d.hostingProvider.ifBlank { "Unspecified" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (d.hostingCostMinor > 0L) {
                            Text(
                                "Hosting Cost: ${AgencyCalculator.formatMoney(d.hostingCostMinor, d.currencyEnum)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate || editingDomain != null) {
        DomainEditorDialog(
            existing = editingDomain,
            clients = snapshot.clients.filter { !it.archived },
            defaultCurrency = snapshot.settings.currencyEnum,
            onDismiss = {
                showCreate = false
                editingDomain = null
            },
            onSave = { id, client, domName, domProv, domDays, hostProv, hostDays, costMinor, cur, arr, notes ->
                val now = System.currentTimeMillis()
                val domMillis = domDays?.let { now + it * 86_400_000L }
                val hostMillis = hostDays?.let { now + it * 86_400_000L }
                onSaveDomain(id, client, domName, domProv, domMillis, hostProv, hostMillis, costMinor, cur, arr, notes)
                showCreate = false
                editingDomain = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DomainEditorDialog(
    existing: DomainHostingRecord?,
    clients: List<Client>,
    defaultCurrency: CurrencyCode,
    onDismiss: () -> Unit,
    onSave: (String?, Client?, String, String, Long?, String, Long?, Long, CurrencyCode, String, String) -> Unit,
) {
    var selectedClient by remember(existing) {
        mutableStateOf(clients.firstOrNull { it.id == existing?.clientId })
    }
    var clientExpanded by remember { mutableStateOf(false) }
    var domainName by remember(existing) { mutableStateOf(existing?.domainName ?: "") }
    var domainProvider by remember(existing) { mutableStateOf(existing?.domainProvider ?: "") }
    var domainRenewalDays by remember(existing) {
        mutableStateOf(
            existing?.domainRenewalDateMillis?.let {
                ((it - System.currentTimeMillis()) / 86_400_000L).toString()
            } ?: "365"
        )
    }
    var hostingProvider by remember(existing) { mutableStateOf(existing?.hostingProvider ?: "") }
    var hostingRenewalDays by remember(existing) {
        mutableStateOf(
            existing?.hostingExpiryDateMillis?.let {
                ((it - System.currentTimeMillis()) / 86_400_000L).toString()
            } ?: "365"
        )
    }
    var costText by remember(existing) {
        mutableStateOf(existing?.hostingCostMinor?.takeIf { it > 0 }?.let { (it / 100.0).toString() } ?: "")
    }
    var currency by remember(existing) { mutableStateOf(existing?.currencyEnum ?: defaultCurrency) }
    var curExpanded by remember { mutableStateOf(false) }
    var arrangement by remember(existing) { mutableStateOf(existing?.managementArrangement ?: "Agency-managed") }
    var notes by remember(existing) { mutableStateOf(existing?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Domain & Hosting" else "Edit Domain Record") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExposedDropdownMenuBox(expanded = clientExpanded, onExpandedChange = { clientExpanded = it }) {
                    OutlinedTextField(
                        value = selectedClient?.let { "Client #${it.clientNumber} — ${it.businessName}" } ?: "Unlinked / Agency Domain",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Linked Client") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = clientExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = clientExpanded, onDismissRequest = { clientExpanded = false }) {
                        DropdownMenuItem(text = { Text("Unlinked / Agency Domain") }, onClick = { selectedClient = null; clientExpanded = false })
                        clients.forEach { c ->
                            DropdownMenuItem(text = { Text("Client #${c.clientNumber} — ${c.businessName}") }, onClick = { selectedClient = c; clientExpanded = false })
                        }
                    }
                }
                OutlinedTextField(value = domainName, onValueChange = { domainName = it }, label = { Text("Domain Name (e.g. brand.com) *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = domainProvider, onValueChange = { domainProvider = it }, label = { Text("Domain Registrar") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = domainRenewalDays, onValueChange = { domainRenewalDays = it }, label = { Text("Domain Renewal (days from now)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = hostingProvider, onValueChange = { hostingProvider = it }, label = { Text("Hosting Provider") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = hostingRenewalDays, onValueChange = { hostingRenewalDays = it }, label = { Text("Hosting Expiry (days from now)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = curExpanded, onExpandedChange = { curExpanded = it }) {
                    OutlinedTextField(
                        value = currency.name,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Hosting Currency") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = curExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = curExpanded, onDismissRequest = { curExpanded = false }) {
                        CurrencyCode.entries.forEach { c ->
                            DropdownMenuItem(text = { Text(c.displayName) }, onClick = { currency = c; curExpanded = false })
                        }
                    }
                }
                OutlinedTextField(value = costText, onValueChange = { costText = it }, label = { Text("Hosting Cost (${currency.name})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = arrangement, onValueChange = { arrangement = it }, label = { Text("Management Arrangement") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val costMinor = AgencyCalculator.parseMajorToMinor(costText) ?: 0L
                    onSave(
                        existing?.id,
                        selectedClient,
                        domainName,
                        domainProvider,
                        domainRenewalDays.toLongOrNull(),
                        hostingProvider,
                        hostingRenewalDays.toLongOrNull(),
                        costMinor,
                        currency,
                        arrangement,
                        notes,
                    )
                },
                enabled = domainName.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    snapshot: AgencySnapshot,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var rangeMode by remember { mutableStateOf("ALL") } // ALL, 30D, MONTH

    val now = System.currentTimeMillis()
    val startMillis = remember(rangeMode, snapshot.settings.timeZone) {
        when (rangeMode) {
            "30D" -> now - 30L * 86_400_000L
            "MONTH" -> {
                val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone(snapshot.settings.timeZone.ifBlank { "UTC" })).apply {
                    timeInMillis = now
                    set(java.util.Calendar.DAY_OF_MONTH, 1)
                    set(java.util.Calendar.HOUR_OF_DAY, 0)
                    set(java.util.Calendar.MINUTE, 0)
                    set(java.util.Calendar.SECOND, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }
                cal.timeInMillis
            }
            else -> null
        }
    }

    val report = remember(snapshot, startMillis) {
        AgencyMetricsCalculator.computeReport(
            leads = snapshot.leads,
            clients = snapshot.clients,
            projects = snapshot.projects,
            payments = snapshot.payments,
            rejectedProspects = snapshot.rejected,
            startMillis = startMillis,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reports & Analytics") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = rangeMode == "ALL", onClick = { rangeMode = "ALL" }, label = { Text("All Time") })
                    FilterChip(selected = rangeMode == "MONTH", onClick = { rangeMode = "MONTH" }, label = { Text("This Month") })
                    FilterChip(selected = rangeMode == "30D", onClick = { rangeMode = "30D" }, label = { Text("Last 30 Days") })
                }
            }

            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Lead Pipeline & Conversion", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    ReportStatRow("Total Leads Contacted", report.leadsContacted.toString())
                    ReportStatRow("Interested / Negotiating", report.interestedLeads.toString())
                    ReportStatRow("Leads Converted to Clients", report.leadsConverted.toString())
                    ReportStatRow("Lost / Not Interested", report.lostLeads.toString())
                    ReportStatRow("Rejected Prospects Register", report.rejectedCount.toString())
                }
            }

            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Delivery & Client Operations", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    ReportStatRow("Active Clients", report.totalClients.toString())
                    ReportStatRow("Projects In Progress", report.activeProjects.toString())
                    ReportStatRow("Completed Websites", report.completedWebsites.toString())
                }
            }

            item {
                Text("Multi-Currency Financial Totals (Separated)", style = MaterialTheme.typography.titleMedium)
            }

            if (report.currencyAggregates.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.Analytics,
                        title = "No Currency Totals Recorded",
                        description = "Add clients with agreed pricing and confirmed payments to generate financial breakdowns.",
                    )
                }
            } else {
                items(report.currencyAggregates.values.toList(), key = { it.currency.name }) { agg ->
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(agg.currency.displayName, style = MaterialTheme.typography.titleSmall)
                            StatusPill("${agg.clientCount} Clients", PillTone.NEUTRAL)
                        }
                        Spacer(Modifier.height(8.dp))
                        ReportStatRow("Total Agreed", AgencyCalculator.formatMoney(agg.totalAgreedMinor, agg.currency))
                        ReportStatRow("Collected (Selected Range)", AgencyCalculator.formatMoney(agg.totalCollectedMinor, agg.currency))
                        ReportStatRow("Refunded", AgencyCalculator.formatMoney(agg.totalRefundedMinor, agg.currency))
                        ReportStatRow("Total Outstanding Balance", AgencyCalculator.formatMoney(agg.totalOutstandingMinor, agg.currency))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportStatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityLogScreen(
    snapshot: AgencySnapshot,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var entityFilter by remember { mutableStateOf("ALL") }
    val filters = listOf(
        "ALL", "LEAD", "CLIENT", "PROJECT", "PAYMENT",
        "FOLLOW_UP", "DOMAIN_HOSTING", "REJECTED_PROSPECT", "SYSTEM"
    )

    val filtered = remember(snapshot.activityLogs, entityFilter) {
        snapshot.activityLogs.filter { entityFilter == "ALL" || it.entityType == entityFilter }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Activity Audit Log") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEach { f ->
                    FilterChip(
                        selected = entityFilter == f,
                        onClick = { entityFilter = f },
                        label = { Text(f) },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.id }) { log ->
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatusPill(log.entityType, PillTone.ACCENT)
                            Text(
                                AgencyMetricsCalculator.formatDateTime(log.occurredAtMillis, snapshot.settings.timeZone),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(log.summary, style = MaterialTheme.typography.bodySmall)
                        if (log.previousValue.isNotBlank() || log.newValue.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${log.previousValue} → ${log.newValue}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreScreen(
    snapshot: AgencySnapshot,
    backupPreview: BackupImportPreview?,
    onBuildJson: () -> String,
    onBuildCsv: () -> String,
    onPreviewJson: (String) -> Unit,
    onConfirmImport: () -> Unit,
    onDismissPreview: () -> Unit,
    onSeedTestData: () -> Unit,
    onPurgeTestData: () -> Unit,
    onShowMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var pasteJson by remember { mutableStateOf("") }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(onBuildJson().toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onShowMessage("JSON backup saved to device storage.")
            }.onFailure { err ->
                onShowMessage("Failed saving JSON file: ${err.localizedMessage}")
            }
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(onBuildCsv().toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                onShowMessage("CSV spreadsheet export saved.")
            }.onFailure { err ->
                onShowMessage("Failed saving CSV file: ${err.localizedMessage}")
            }
        }
    }

    val openJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            }.onSuccess { content ->
                pasteJson = content
                onPreviewJson(content)
            }.onFailure { err ->
                onShowMessage("Could not read JSON file: ${err.localizedMessage}")
            }
        }
    }

    val testRecordsCount = remember(snapshot) {
        snapshot.leads.count { it.testData } +
            snapshot.clients.count { it.testData } +
            snapshot.projects.count { it.testData } +
            snapshot.payments.count { it.testData } +
            snapshot.followUps.count { it.testData }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Backup, Restore & Test Data") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Export Agency Data", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Export your entire database as portable JSON (for exact restore) or CSV (for Excel / Google Sheets).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { saveJsonLauncher.launch("agency-manager-backup.json") },
                            modifier = Modifier.weight(1f),
                        ) { Text("Save JSON") }
                        OutlinedButton(
                            onClick = {
                                val json = onBuildJson()
                                clipboard.setText(AnnotatedString(json))
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    putExtra(Intent.EXTRA_TEXT, json)
                                    type = "text/plain"
                                }
                                runCatching { context.startActivity(Intent.createChooser(intent, "Share JSON Backup")) }
                                onShowMessage("JSON copied & share sheet opened.")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share JSON")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { saveCsvLauncher.launch("agency-manager-export.csv") },
                            modifier = Modifier.weight(1f),
                        ) { Text("Save CSV") }
                        OutlinedButton(
                            onClick = {
                                val csv = onBuildCsv()
                                clipboard.setText(AnnotatedString(csv))
                                onShowMessage("CSV export copied to clipboard.")
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Copy CSV") }
                    }
                }
            }

            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Restore from JSON Backup", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Backups are validated and checked for conflicting Lead/Client/Project numbers or duplicate phones BEFORE anything is written.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { openJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Pick Backup JSON File")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pasteJson,
                        onValueChange = { pasteJson = it },
                        label = { Text("Or Paste Backup JSON") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onPreviewJson(pasteJson) },
                        enabled = pasteJson.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Validate & Preview Import")
                    }
                }
            }

            if (backupPreview != null) {
                item {
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Import Preview", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Ready to restore: ${backupPreview.leadsToImport.size} leads, ${backupPreview.clientsToImport.size} clients, ${backupPreview.projectsToImport.size} projects, ${backupPreview.paymentsToImport.size} payments.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (backupPreview.conflicts.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("Conflicts Skipped (${backupPreview.conflicts.size}):", style = MaterialTheme.typography.labelLarge, color = StatusDanger)
                            backupPreview.conflicts.take(6).forEach { c ->
                                Text("• $c", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (backupPreview.validationErrors.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("Validation Errors:", style = MaterialTheme.typography.labelLarge, color = StatusDanger)
                            backupPreview.validationErrors.take(6).forEach { e ->
                                Text("• $e", style = MaterialTheme.typography.bodySmall, color = StatusDanger)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onConfirmImport,
                                enabled = backupPreview.validationErrors.isEmpty(),
                            ) {
                                Text("Confirm Restore")
                            }
                            OutlinedButton(onClick = onDismissPreview) { Text("Cancel") }
                        }
                    }
                }
            }

            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Sample & Test Data Isolation", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Currently recorded [TEST] items: $testRecordsCount. Test records are clearly labeled and can be removed in one tap without touching real records.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onSeedTestData, modifier = Modifier.weight(1f)) {
                            Text("Load [TEST] Sample")
                        }
                        Button(
                            onClick = onPurgeTestData,
                            enabled = testRecordsCount > 0,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Purge [TEST]")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    userEmail: String,
    userDisplayName: String,
    onSaveSettings: (UserSettings) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    var agencyName by remember(settings.agencyName) { mutableStateOf(settings.agencyName) }
    var defaultCountry by remember(settings.defaultCountry) { mutableStateOf(settings.defaultCountry) }
    var currency by remember(settings.defaultCurrency) { mutableStateOf(settings.currencyEnum) }
    var curExpanded by remember { mutableStateOf(false) }
    var timeZone by remember(settings.timeZone) { mutableStateOf(settings.timeZone) }
    var dateFormat by remember(settings.dateFormat) { mutableStateOf(settings.dateFormat) }
    var themeMode by remember(settings.themeMode) { mutableStateOf(settings.themeEnum) }
    var themeExpanded by remember { mutableStateOf(false) }
    var companionName by remember(settings.companionName) { mutableStateOf(settings.companionName) }
    var recordsName by remember(settings.recordsManagerName) { mutableStateOf(settings.recordsManagerName) }
    var showDashFin by remember(settings.showDashboardFinancials) { mutableStateOf(settings.showDashboardFinancials) }
    var showFollowUpReminders by remember(settings.showFollowUpReminders) { mutableStateOf(settings.showFollowUpReminders) }
    var requireConfirmations by remember(settings.requireDestructiveConfirmations) { mutableStateOf(settings.requireDestructiveConfirmations) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings & Account") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Signed-in Owner Account", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(userDisplayName.ifBlank { "Agency Owner" }, style = MaterialTheme.typography.titleSmall)
                    Text(userEmail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("sign_out_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out")
                    }
                }
            }

            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Agency & Regional Defaults", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = agencyName, onValueChange = { agencyName = it }, label = { Text("Agency Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = defaultCountry, onValueChange = { defaultCountry = it }, label = { Text("Default Country (e.g. Nigeria, USA, UK)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    ExposedDropdownMenuBox(expanded = curExpanded, onExpandedChange = { curExpanded = it }) {
                        OutlinedTextField(
                            value = currency.displayName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Default Currency") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = curExpanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = curExpanded, onDismissRequest = { curExpanded = false }) {
                            CurrencyCode.entries.forEach { c ->
                                DropdownMenuItem(text = { Text(c.displayName) }, onClick = { currency = c; curExpanded = false })
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = timeZone, onValueChange = { timeZone = it }, label = { Text("Time Zone (IANA ID e.g. Africa/Lagos)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = dateFormat, onValueChange = { dateFormat = it }, label = { Text("Date Format Pattern") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    ExposedDropdownMenuBox(expanded = themeExpanded, onExpandedChange = { themeExpanded = it }) {
                        OutlinedTextField(
                            value = themeMode.label,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Appearance Theme") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = themeExpanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = themeExpanded, onDismissRequest = { themeExpanded = false }) {
                            ThemeMode.entries.forEach { mode ->
                                DropdownMenuItem(text = { Text(mode.label) }, onClick = { themeMode = mode; themeExpanded = false })
                            }
                        }
                    }
                }
            }

            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Assistants & Safety Controls", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = companionName, onValueChange = { companionName = it }, label = { Text("Advisory Assistant Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = recordsName, onValueChange = { recordsName = it }, label = { Text("Records Manager Assistant Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    SettingSwitchRow("Show Dashboard Financials", showDashFin) { showDashFin = it }
                    SettingSwitchRow("Show Follow-Up Reminders", showFollowUpReminders) { showFollowUpReminders = it }
                    SettingSwitchRow("Require Confirmation for Critical Changes", requireConfirmations) { requireConfirmations = it }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            onSaveSettings(
                                settings.copy(
                                    agencyName = agencyName.ifBlank { "My Web Agency" },
                                    defaultCountry = defaultCountry.ifBlank { "Nigeria" },
                                    defaultCurrency = currency.name,
                                    timeZone = timeZone.ifBlank { "Africa/Lagos" },
                                    dateFormat = dateFormat.ifBlank { "dd MMM yyyy" },
                                    themeMode = themeMode.name,
                                    companionName = companionName.ifBlank { "Agency Companion" },
                                    recordsManagerName = recordsName.ifBlank { "Agency Records Manager" },
                                    showDashboardFinancials = showDashFin,
                                    showFollowUpReminders = showFollowUpReminders,
                                    requireDestructiveConfirmations = requireConfirmations,
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_settings_button"),
                    ) {
                        Text("Save Settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
