package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.AgencySnapshot
import com.example.logic.AgencyCalculator
import com.example.model.Client
import com.example.model.ClientStatus
import com.example.model.CurrencyCode
import com.example.model.Lead
import com.example.model.LeadStatus
import com.example.model.Project
import com.example.model.ProjectStage
import com.example.model.RejectedProspect
import com.example.model.RejectionReason
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PillTone
import com.example.ui.components.RecordNumberBadge
import com.example.ui.components.SaaSCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.MonoFontFamily

@Composable
fun PipelineScreen(
    snapshot: AgencySnapshot,
    initialTab: Int = 0,
    onOpenLead: (Lead) -> Unit,
    onOpenClient: (Client) -> Unit,
    onOpenProject: (Project) -> Unit,
    onCreateLead: (
        businessName: String,
        mapsLink: String,
        phone: String,
        category: String,
        services: String,
        location: String,
        notes: String,
        followUpMillis: Long?,
    ) -> Unit,
    onCreateClient: (
        businessName: String,
        contactName: String,
        phone: String,
        country: String,
        currency: CurrencyCode,
        agreedPriceMinor: Long,
        arrangement: String,
        notes: String,
    ) -> Unit,
    onCreateProject: (
        client: Client,
        title: String,
        requirements: String,
        agreedPriceMinor: Long,
        websiteUrl: String,
        devNotes: String,
    ) -> Unit,
    onAddRejected: (
        businessName: String,
        phone: String,
        mapsLink: String,
        reason: RejectionReason,
        notes: String,
    ) -> Unit,
    showAddLeadDialogExternal: Boolean,
    onDismissAddLeadExternal: () -> Unit,
    tabSelectionNonce: Int = 0,
) {
    var selectedTab by remember(initialTab, tabSelectionNonce) { mutableIntStateOf(initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var showArchived by remember { mutableStateOf(false) }
    var selectedLeadFilter by remember { mutableStateOf<LeadStatus?>(null) }
    var selectedClientFilter by remember { mutableStateOf<ClientStatus?>(null) }
    var selectedClientCurrency by remember { mutableStateOf<CurrencyCode?>(null) }
    var selectedProjectFilter by remember { mutableStateOf<ProjectStage?>(null) }
    var selectedRejectedFilter by remember { mutableStateOf<RejectionReason?>(null) }
    var showAddLead by remember { mutableStateOf(false) }
    var showAddClient by remember { mutableStateOf(false) }
    var showAddProject by remember { mutableStateOf(false) }
    var showAddRejected by remember { mutableStateOf(false) }

    val tabs = listOf("Leads", "Clients", "Projects", "Rejected")

    val visibleBaseLeads = remember(snapshot.leads, showArchived) {
        snapshot.leads.filter { showArchived || !it.archived }
    }
    val visibleBaseClients = remember(snapshot.clients, showArchived) {
        snapshot.clients.filter { showArchived || !it.archived }
    }
    val visibleBaseProjects = remember(snapshot.projects, showArchived) {
        snapshot.projects.filter { showArchived || !it.archived }
    }

    val filteredLeads = remember(visibleBaseLeads, selectedLeadFilter, searchQuery) {
        visibleBaseLeads
            .filter { lead ->
                (selectedLeadFilter == null || lead.statusEnum == selectedLeadFilter) &&
                    matchesLeadQuery(lead, searchQuery)
            }
            .sortedByDescending { it.leadNumber }
    }
    val filteredClients = remember(visibleBaseClients, selectedClientFilter, selectedClientCurrency, searchQuery) {
        visibleBaseClients
            .filter { client ->
                (selectedClientFilter == null || client.statusEnum == selectedClientFilter) &&
                    (selectedClientCurrency == null || client.currencyEnum == selectedClientCurrency) &&
                    matchesClientQuery(client, searchQuery)
            }
            .sortedByDescending { it.clientNumber }
    }
    val filteredProjects = remember(visibleBaseProjects, selectedProjectFilter, searchQuery) {
        visibleBaseProjects
            .filter { proj ->
                (selectedProjectFilter == null || proj.stageEnum == selectedProjectFilter) &&
                    matchesProjectQuery(proj, searchQuery)
            }
            .sortedByDescending { it.projectNumber }
    }
    val filteredRejected = remember(snapshot.rejected, selectedRejectedFilter, searchQuery) {
        snapshot.rejected.filter { rp ->
            (selectedRejectedFilter == null || rp.reasonEnum == selectedRejectedFilter) &&
                matchesRejectedQuery(rp, searchQuery)
        }
    }

    val hasActiveTabFilters = when (selectedTab) {
        0 -> searchQuery.isNotBlank() || selectedLeadFilter != null
        1 -> searchQuery.isNotBlank() || selectedClientFilter != null || selectedClientCurrency != null
        2 -> searchQuery.isNotBlank() || selectedProjectFilter != null
        else -> searchQuery.isNotBlank() || selectedRejectedFilter != null
    }
    val currentVisibleCount = when (selectedTab) {
        0 -> filteredLeads.size
        1 -> filteredClients.size
        2 -> filteredProjects.size
        else -> filteredRejected.size
    }

    fun clearActiveFilters() {
        searchQuery = ""
        when (selectedTab) {
            0 -> selectedLeadFilter = null
            1 -> {
                selectedClientFilter = null
                selectedClientCurrency = null
            }
            2 -> selectedProjectFilter = null
            else -> selectedRejectedFilter = null
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Pipeline & Records", style = MaterialTheme.typography.headlineSmall)
                Button(
                    onClick = {
                        when (selectedTab) {
                            0 -> showAddLead = true
                            1 -> showAddClient = true
                            2 -> showAddProject = true
                            else -> showAddRejected = true
                        }
                    },
                    modifier = Modifier.testTag("pipeline_add_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(
                        when (selectedTab) {
                            0 -> "New Lead"
                            1 -> "New Client"
                            2 -> "New Project"
                            else -> "Log Rejected"
                        }
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                tabs.forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                        modifier = Modifier.testTag("pipeline_tab_${label.lowercase()}"),
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pipeline_search_input"),
                singleLine = true,
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = "Search records")
                },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.testTag("pipeline_clear_search_btn"),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                placeholder = {
                    Text(
                        text = when (selectedTab) {
                            0 -> "Search leads by #, name, phone, location..."
                            1 -> "Search clients by #, name, contact, phone..."
                            2 -> "Search projects by #, title, client, URL..."
                            else -> "Search rejected prospects by name or phone..."
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$currentVisibleCount shown" +
                        if (hasActiveTabFilters) " (filtered)" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("pipeline_result_count"),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (hasActiveTabFilters) {
                        TextButton(
                            onClick = { clearActiveFilters() },
                            modifier = Modifier.testTag("pipeline_clear_filters_btn"),
                        ) {
                            Text("Clear Filters")
                        }
                    }
                    if (selectedTab < 3) {
                        Text(
                            text = "Archived",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Switch(
                            checked = showArchived,
                            onCheckedChange = { showArchived = it },
                            modifier = Modifier.testTag("pipeline_archived_switch"),
                        )
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedLeadFilter == null,
                            onClick = { selectedLeadFilter = null },
                            label = { Text("All (${visibleBaseLeads.size})") },
                            modifier = Modifier.testTag("filter_lead_all"),
                        )
                        LeadStatus.entries.forEach { st ->
                            val count = visibleBaseLeads.count { it.statusEnum == st }
                            if (count > 0 || selectedLeadFilter == st) {
                                FilterChip(
                                    selected = selectedLeadFilter == st,
                                    onClick = { selectedLeadFilter = if (selectedLeadFilter == st) null else st },
                                    label = { Text("${st.label} ($count)") },
                                    modifier = Modifier.testTag("filter_lead_${st.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }

                1 -> {
                    val activeCurrencies = remember(visibleBaseClients) {
                        visibleBaseClients.map { it.currencyEnum }.distinct()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedClientFilter == null && selectedClientCurrency == null,
                            onClick = {
                                selectedClientFilter = null
                                selectedClientCurrency = null
                            },
                            label = { Text("All (${visibleBaseClients.size})") },
                            modifier = Modifier.testTag("filter_client_all"),
                        )
                        ClientStatus.entries.forEach { st ->
                            val count = visibleBaseClients.count { it.statusEnum == st }
                            if (count > 0 || selectedClientFilter == st) {
                                FilterChip(
                                    selected = selectedClientFilter == st,
                                    onClick = { selectedClientFilter = if (selectedClientFilter == st) null else st },
                                    label = { Text("${st.label} ($count)") },
                                    modifier = Modifier.testTag("filter_client_${st.name.lowercase()}"),
                                )
                            }
                        }
                        if (activeCurrencies.size > 1 || selectedClientCurrency != null) {
                            CurrencyCode.entries.forEach { cur ->
                                val count = visibleBaseClients.count { it.currencyEnum == cur }
                                if (count > 0 || selectedClientCurrency == cur) {
                                    FilterChip(
                                        selected = selectedClientCurrency == cur,
                                        onClick = { selectedClientCurrency = if (selectedClientCurrency == cur) null else cur },
                                        label = { Text("${cur.name} ($count)") },
                                        modifier = Modifier.testTag("filter_client_currency_${cur.name.lowercase()}"),
                                    )
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedProjectFilter == null,
                            onClick = { selectedProjectFilter = null },
                            label = { Text("All (${visibleBaseProjects.size})") },
                            modifier = Modifier.testTag("filter_project_all"),
                        )
                        ProjectStage.entries.forEach { st ->
                            val count = visibleBaseProjects.count { it.stageEnum == st }
                            if (count > 0 || selectedProjectFilter == st) {
                                FilterChip(
                                    selected = selectedProjectFilter == st,
                                    onClick = { selectedProjectFilter = if (selectedProjectFilter == st) null else st },
                                    label = { Text("${st.label} ($count)") },
                                    modifier = Modifier.testTag("filter_project_${st.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedRejectedFilter == null,
                            onClick = { selectedRejectedFilter = null },
                            label = { Text("All (${snapshot.rejected.size})") },
                            modifier = Modifier.testTag("filter_rejected_all"),
                        )
                        RejectionReason.entries.forEach { reason ->
                            val count = snapshot.rejected.count { it.reasonEnum == reason }
                            if (count > 0 || selectedRejectedFilter == reason) {
                                FilterChip(
                                    selected = selectedRejectedFilter == reason,
                                    onClick = {
                                        selectedRejectedFilter = if (selectedRejectedFilter == reason) null else reason
                                    },
                                    label = { Text("${reason.label} ($count)") },
                                    modifier = Modifier.testTag("filter_rejected_${reason.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (selectedTab) {
                0 -> {
                    if (filteredLeads.isEmpty()) {
                        item {
                            if (hasActiveTabFilters || (!showArchived && snapshot.leads.isNotEmpty())) {
                                EmptyStateCard(
                                    icon = Icons.Filled.SearchOff,
                                    title = "No matching leads",
                                    description = "No leads match your current search or filter settings.",
                                    actionLabel = if (hasActiveTabFilters) "Clear Filters" else "Include Archived",
                                    onAction = {
                                        if (hasActiveTabFilters) clearActiveFilters() else showArchived = true
                                    },
                                )
                            } else {
                                EmptyStateCard(
                                    icon = Icons.Filled.Leaderboard,
                                    title = "No leads recorded",
                                    description = "Add each business you contact manually from Google Maps. Sequential Lead #1, #2, #3... is assigned automatically.",
                                    actionLabel = "Add First Lead",
                                    onAction = { showAddLead = true },
                                )
                            }
                        }
                    } else {
                        items(filteredLeads, key = { it.id }) { lead ->
                            LeadCard(lead = lead, onClick = { onOpenLead(lead) })
                        }
                    }
                }

                1 -> {
                    if (filteredClients.isEmpty()) {
                        item {
                            if (hasActiveTabFilters || (!showArchived && snapshot.clients.isNotEmpty())) {
                                EmptyStateCard(
                                    icon = Icons.Filled.SearchOff,
                                    title = "No matching clients",
                                    description = "No clients match your current search or filter settings.",
                                    actionLabel = if (hasActiveTabFilters) "Clear Filters" else "Include Archived",
                                    onAction = {
                                        if (hasActiveTabFilters) clearActiveFilters() else showArchived = true
                                    },
                                )
                            } else {
                                EmptyStateCard(
                                    icon = Icons.Filled.Business,
                                    title = "No clients recorded",
                                    description = "Convert a confirmed lead into a client from their Lead profile, or add an existing client directly.",
                                    actionLabel = "Add Client",
                                    onAction = { showAddClient = true },
                                )
                            }
                        }
                    } else {
                        items(filteredClients, key = { it.id }) { client ->
                            val sum = AgencyCalculator.calculateClientSummary(client, snapshot.payments)
                            SaaSCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("client_card_${client.clientNumber}"),
                                onClick = { onOpenClient(client) },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RecordNumberBadge("Client", client.clientNumber)
                                        if (client.archived) StatusPill("Archived", PillTone.NEUTRAL)
                                        if (client.testData) StatusPill("TEST", PillTone.WARNING)
                                    }
                                    StatusPill(
                                        label = client.statusEnum.label,
                                        tone = if (sum.outstandingBalanceMinor <= 0L) PillTone.SUCCESS else PillTone.ACCENT,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(client.businessName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    buildString {
                                        if (client.contactName.isNotBlank()) {
                                            append(client.contactName)
                                            append(" • ")
                                        }
                                        append("${client.country} • ${client.phoneNumber}")
                                        client.originalLeadNumber?.let { append(" • From Lead #$it") }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "Paid: ${AgencyCalculator.formatMoney(sum.netPaidMinor, sum.currency)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                    Text(
                                        "Bal: ${AgencyCalculator.formatMoney(sum.outstandingBalanceMinor, sum.currency)}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                2 -> {
                    if (filteredProjects.isEmpty()) {
                        item {
                            if (hasActiveTabFilters || (!showArchived && snapshot.projects.isNotEmpty())) {
                                EmptyStateCard(
                                    icon = Icons.Filled.SearchOff,
                                    title = "No matching projects",
                                    description = "No projects match your current search or stage filter.",
                                    actionLabel = if (hasActiveTabFilters) "Clear Filters" else "Include Archived",
                                    onAction = {
                                        if (hasActiveTabFilters) clearActiveFilters() else showArchived = true
                                    },
                                )
                            } else {
                                EmptyStateCard(
                                    icon = Icons.Filled.FolderOpen,
                                    title = "No projects recorded",
                                    description = "Create website projects linked to confirmed clients to track stages from materials to confirmed delivery.",
                                    actionLabel = if (snapshot.clients.isNotEmpty()) "Create Project" else null,
                                    onAction = if (snapshot.clients.isNotEmpty()) { { showAddProject = true } } else null,
                                )
                            }
                        }
                    } else {
                        items(filteredProjects, key = { it.id }) { proj ->
                            SaaSCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("project_card_${proj.projectNumber}"),
                                onClick = { onOpenProject(proj) },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RecordNumberBadge("Project", proj.projectNumber)
                                        if (proj.archived) StatusPill("Archived", PillTone.NEUTRAL)
                                        if (proj.testData) StatusPill("TEST", PillTone.WARNING)
                                    }
                                    StatusPill(
                                        label = proj.stageEnum.label,
                                        tone = when (proj.stageEnum) {
                                            ProjectStage.DELIVERED, ProjectStage.MAINTENANCE -> PillTone.SUCCESS
                                            ProjectStage.AWAITING_PAYMENT, ProjectStage.REVISIONS -> PillTone.WARNING
                                            else -> PillTone.ACCENT
                                        },
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(proj.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Client #${proj.clientNumber} (${proj.clientBusinessName}) • ${
                                        AgencyCalculator.formatMoney(proj.agreedPriceMinor, proj.currencyEnum)
                                    }",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (proj.websiteUrl.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        proj.websiteUrl,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                else -> {
                    if (filteredRejected.isEmpty()) {
                        item {
                            if (hasActiveTabFilters) {
                                EmptyStateCard(
                                    icon = Icons.Filled.SearchOff,
                                    title = "No matching rejected prospects",
                                    description = "No rejected prospects match your current search or reason filter.",
                                    actionLabel = "Clear Filters",
                                    onAction = { clearActiveFilters() },
                                )
                            } else {
                                EmptyStateCard(
                                    icon = Icons.Filled.Block,
                                    title = "Rejected prospect register is empty",
                                    description = "Businesses with existing websites, wrong numbers, or outside target market are logged here separately from active leads.",
                                    actionLabel = "Log Rejected Prospect",
                                    onAction = { showAddRejected = true },
                                )
                            }
                        }
                    } else {
                        items(filteredRejected, key = { it.id }) { rp ->
                            SaaSCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(rp.businessName, style = MaterialTheme.typography.titleMedium)
                                    StatusPill(rp.reasonEnum.label, PillTone.DANGER)
                                }
                                if (rp.phoneNumber.isNotBlank()) {
                                    Text(
                                        rp.phoneNumber,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (rp.notes.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(rp.notes, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddLead || showAddLeadDialogExternal) {
        AddLeadDialog(
            onDismiss = {
                showAddLead = false
                onDismissAddLeadExternal()
            },
            onSave = { name, maps, phone, cat, srv, loc, notes ->
                onCreateLead(name, maps, phone, cat, srv, loc, notes, null)
                showAddLead = false
                onDismissAddLeadExternal()
            },
        )
    }

    if (showAddClient) {
        AddClientDialog(
            defaultCountry = snapshot.settings.defaultCountry,
            defaultCurrency = snapshot.settings.currencyEnum,
            onDismiss = { showAddClient = false },
            onSave = { name, contact, phone, country, cur, priceMinor, arr, notes ->
                onCreateClient(name, contact, phone, country, cur, priceMinor, arr, notes)
                showAddClient = false
            },
        )
    }

    if (showAddProject) {
        AddProjectDialog(
            clients = snapshot.clients.filter { !it.archived },
            onDismiss = { showAddProject = false },
            onSave = { client, title, req, priceMinor, url, notes ->
                onCreateProject(client, title, req, priceMinor, url, notes)
                showAddProject = false
            },
        )
    }

    if (showAddRejected) {
        AddRejectedDialog(
            onDismiss = { showAddRejected = false },
            onSave = { name, phone, maps, reason, notes ->
                onAddRejected(name, phone, maps, reason, notes)
                showAddRejected = false
            },
        )
    }
}

@Composable
private fun LeadCard(
    lead: Lead,
    onClick: () -> Unit,
) {
    val tone = when (lead.statusEnum) {
        LeadStatus.WON -> PillTone.SUCCESS
        LeadStatus.INTERESTED, LeadStatus.REQUESTED_PRICING, LeadStatus.NEGOTIATING -> PillTone.ACCENT
        LeadStatus.AWAITING_PAYMENT, LeadStatus.FOLLOW_UP_REQUIRED -> PillTone.WARNING
        LeadStatus.LOST, LeadStatus.NOT_INTERESTED -> PillTone.DANGER
        else -> PillTone.NEUTRAL
    }
    SaaSCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lead_card_${lead.leadNumber}"),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                RecordNumberBadge("Lead", lead.leadNumber)
                if (lead.archived) StatusPill("Archived", PillTone.NEUTRAL)
                if (lead.testData) StatusPill("TEST", PillTone.WARNING)
            }
            StatusPill(lead.statusEnum.label, tone)
        }
        Spacer(Modifier.height(8.dp))
        Text(lead.businessName, style = MaterialTheme.typography.titleMedium)
        Text(
            text = lead.phoneNumber + (if (lead.category.isNotBlank()) " • ${lead.category}" else ""),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (lead.latestUpdate.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = lead.latestUpdate,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AddLeadDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String) -> Unit,
) {
    var businessName by remember { mutableStateOf("") }
    var mapsLink by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var services by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add New Lead") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Submitting sets initial status to Contacted and checks for duplicate phone numbers or names.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = businessName,
                    onValueChange = { businessName = it },
                    label = { Text("Business Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_lead_name_input"),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("add_lead_phone_input"),
                )
                OutlinedTextField(
                    value = mapsLink,
                    onValueChange = { mapsLink = it },
                    label = { Text("Google Maps Direct Link") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("add_lead_maps_input"),
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Business Category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = services,
                    onValueChange = { services = it },
                    label = { Text("Services Needed") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("Location / City") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Outreach Notes") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(businessName, mapsLink, phone, category, services, location, notes) },
                enabled = businessName.isNotBlank() && phone.isNotBlank(),
                modifier = Modifier.testTag("add_lead_save_btn"),
            ) {
                Text("Save Lead")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddClientDialog(
    defaultCountry: String,
    defaultCurrency: CurrencyCode,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, CurrencyCode, Long, String, String) -> Unit,
) {
    var businessName by remember { mutableStateOf("") }
    var contactName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var country by remember { mutableStateOf(defaultCountry) }
    var currency by remember { mutableStateOf(defaultCurrency) }
    var currencyExpanded by remember { mutableStateOf(false) }
    var agreedPriceText by remember { mutableStateOf("") }
    var arrangement by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Direct Client") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = businessName,
                    onValueChange = { businessName = it },
                    label = { Text("Business Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = contactName,
                    onValueChange = { contactName = it },
                    label = { Text("Contact Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = country,
                    onValueChange = { country = it },
                    label = { Text("Country") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ExposedDropdownMenuBox(
                    expanded = currencyExpanded,
                    onExpandedChange = { currencyExpanded = it },
                ) {
                    OutlinedTextField(
                        value = currency.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Currency") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = currencyExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                        expanded = currencyExpanded,
                        onDismissRequest = { currencyExpanded = false },
                    ) {
                        CurrencyCode.entries.forEach { c ->
                            DropdownMenuItem(
                                text = { Text(c.displayName) },
                                onClick = {
                                    currency = c
                                    currencyExpanded = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = agreedPriceText,
                    onValueChange = { agreedPriceText = it },
                    label = { Text("Agreed Price (${currency.name})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = arrangement,
                    onValueChange = { arrangement = it },
                    label = { Text("Payment Arrangement") },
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
            val minor = AgencyCalculator.parseMajorToMinor(agreedPriceText.ifBlank { "0" }) ?: 0L
            Button(
                onClick = {
                    onSave(businessName, contactName, phone, country, currency, minor, arrangement, notes)
                },
                enabled = businessName.isNotBlank() && phone.isNotBlank(),
            ) {
                Text("Create Client")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddProjectDialog(
    clients: List<Client>,
    onDismiss: () -> Unit,
    onSave: (Client, String, String, Long, String, String) -> Unit,
) {
    var selectedClient by remember { mutableStateOf(clients.firstOrNull()) }
    var clientExpanded by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var requirements by remember { mutableStateOf("") }
    var agreedPriceText by remember { mutableStateOf("") }
    var websiteUrl by remember { mutableStateOf("") }
    var devNotes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Project") },
        text = {
            if (clients.isEmpty()) {
                Text("Create or convert a Client before creating a linked Project.")
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExposedDropdownMenuBox(
                        expanded = clientExpanded,
                        onExpandedChange = { clientExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = selectedClient?.let { "Client #${it.clientNumber} — ${it.businessName}" } ?: "",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Linked Client *") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = clientExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = clientExpanded,
                            onDismissRequest = { clientExpanded = false },
                        ) {
                            clients.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text("Client #${c.clientNumber} — ${c.businessName}") },
                                    onClick = {
                                        selectedClient = c
                                        clientExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Project Title *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = agreedPriceText,
                        onValueChange = { agreedPriceText = it },
                        label = { Text("Agreed Price (${selectedClient?.currency ?: "NGN"})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = requirements,
                        onValueChange = { requirements = it },
                        label = { Text("Project Requirements") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = websiteUrl,
                        onValueChange = { websiteUrl = it },
                        label = { Text("Staging / Website URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = devNotes,
                        onValueChange = { devNotes = it },
                        label = { Text("Development Notes") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            val client = selectedClient
            val minor = AgencyCalculator.parseMajorToMinor(agreedPriceText.ifBlank { "0" }) ?: 0L
            if (client != null) {
                Button(
                    onClick = { onSave(client, title, requirements, minor, websiteUrl, devNotes) },
                    enabled = title.isNotBlank(),
                ) {
                    Text("Create Project")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddRejectedDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, RejectionReason, String) -> Unit,
) {
    var businessName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var mapsLink by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf(RejectionReason.ALREADY_HAS_WEBSITE) }
    var reasonExpanded by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Rejected Prospect") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = businessName,
                    onValueChange = { businessName = it },
                    label = { Text("Business Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = mapsLink,
                    onValueChange = { mapsLink = it },
                    label = { Text("Google Maps Link") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ExposedDropdownMenuBox(
                    expanded = reasonExpanded,
                    onExpandedChange = { reasonExpanded = it },
                ) {
                    OutlinedTextField(
                        value = reason.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Rejection Reason") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = reasonExpanded) },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                        expanded = reasonExpanded,
                        onDismissRequest = { reasonExpanded = false },
                    ) {
                        RejectionReason.entries.forEach { r ->
                            DropdownMenuItem(
                                text = { Text(r.label) },
                                onClick = {
                                    reason = r
                                    reasonExpanded = false
                                },
                            )
                        }
                    }
                }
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
            Button(
                onClick = { onSave(businessName, phone, mapsLink, reason, notes) },
                enabled = businessName.isNotBlank(),
            ) {
                Text("Save Prospect")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun matchesLeadQuery(lead: Lead, rawQuery: String): Boolean {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) return true
    val numQ = q.removePrefix("#").trim()
    val leadNumberLabel = "lead #${lead.leadNumber}"
    return (numQ.isNotEmpty() && lead.leadNumber.toString().contains(numQ)) ||
        leadNumberLabel.contains(q) ||
        lead.businessName.lowercase().contains(q) ||
        lead.phoneNumber.lowercase().contains(q) ||
        lead.normalizedPhone.lowercase().contains(q) ||
        lead.category.lowercase().contains(q) ||
        lead.services.lowercase().contains(q) ||
        lead.location.lowercase().contains(q) ||
        lead.notes.lowercase().contains(q) ||
        lead.latestUpdate.lowercase().contains(q) ||
        lead.statusEnum.label.lowercase().contains(q)
}

private fun matchesClientQuery(client: Client, rawQuery: String): Boolean {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) return true
    val numQ = q.removePrefix("#").trim()
    val clientNumberLabel = "client #${client.clientNumber}"
    return (numQ.isNotEmpty() && client.clientNumber.toString().contains(numQ)) ||
        (numQ.isNotEmpty() && client.originalLeadNumber?.toString()?.contains(numQ) == true) ||
        clientNumberLabel.contains(q) ||
        client.businessName.lowercase().contains(q) ||
        client.contactName.lowercase().contains(q) ||
        client.phoneNumber.lowercase().contains(q) ||
        client.normalizedPhone.lowercase().contains(q) ||
        client.country.lowercase().contains(q) ||
        client.currencyEnum.name.lowercase().contains(q) ||
        client.notes.lowercase().contains(q) ||
        client.statusEnum.label.lowercase().contains(q)
}

private fun matchesProjectQuery(project: Project, rawQuery: String): Boolean {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) return true
    val numQ = q.removePrefix("#").trim()
    val projectNumberLabel = "project #${project.projectNumber}"
    return (numQ.isNotEmpty() && project.projectNumber.toString().contains(numQ)) ||
        (numQ.isNotEmpty() && project.clientNumber.toString().contains(numQ)) ||
        projectNumberLabel.contains(q) ||
        project.title.lowercase().contains(q) ||
        project.clientBusinessName.lowercase().contains(q) ||
        project.websiteUrl.lowercase().contains(q) ||
        project.requirements.lowercase().contains(q) ||
        project.developmentNotes.lowercase().contains(q) ||
        project.stageEnum.label.lowercase().contains(q)
}

private fun matchesRejectedQuery(prospect: RejectedProspect, rawQuery: String): Boolean {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) return true
    return prospect.businessName.lowercase().contains(q) ||
        prospect.phoneNumber.lowercase().contains(q) ||
        prospect.normalizedPhone.lowercase().contains(q) ||
        prospect.notes.lowercase().contains(q) ||
        prospect.reasonEnum.label.lowercase().contains(q)
}

