package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.AgencySnapshot
import com.example.logic.AgencyCalculator
import com.example.logic.AgencyMetricsCalculator
import com.example.logic.FollowUpBucket
import com.example.model.Client
import com.example.model.ClientStatus
import com.example.model.FollowUp
import com.example.model.Lead
import com.example.model.LeadStatus
import com.example.model.Project
import com.example.model.ProjectStage
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PillTone
import com.example.ui.components.RecordNumberBadge
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.MonoFontFamily

@Composable
fun DashboardScreen(
    snapshot: AgencySnapshot,
    onAddLeadClick: () -> Unit,
    onOpenFollowUps: () -> Unit,
    onOpenProject: (Project) -> Unit,
    onOpenActivityLog: () -> Unit,
    onCompleteFollowUp: (FollowUp) -> Unit,
    onOpenLeads: () -> Unit = {},
    onOpenClients: () -> Unit = {},
    onOpenProjects: () -> Unit = {},
    onOpenLead: (Lead) -> Unit = {},
    onOpenClient: (Client) -> Unit = {},
) {
    val report = remember(snapshot) {
        AgencyMetricsCalculator.computeReport(
            leads = snapshot.leads,
            clients = snapshot.clients,
            projects = snapshot.projects,
            payments = snapshot.payments,
            rejectedProspects = snapshot.rejected,
        )
    }

    val currentLeads = remember(snapshot.leads) {
        snapshot.leads.filter { !it.archived }.sortedByDescending { it.leadNumber }
    }
    val currentClients = remember(snapshot.clients) {
        snapshot.clients.filter { !it.archived }.sortedByDescending { it.clientNumber }
    }
    val currentProjects = remember(snapshot.projects) {
        snapshot.projects.filter { !it.archived }.sortedByDescending { it.projectNumber }
    }

    val attentionFollowUps = remember(snapshot.followUps, snapshot.settings.timeZone) {
        val now = System.currentTimeMillis()
        snapshot.followUps.filter { f ->
            val bucket = AgencyMetricsCalculator.classifyFollowUp(f, now, snapshot.settings.timeZone)
            bucket == FollowUpBucket.OVERDUE || bucket == FollowUpBucket.DUE_TODAY
        }.sortedBy { it.scheduledDateMillis }
    }

    val attentionProjects = remember(snapshot.projects) {
        snapshot.projects.filter { p ->
            !p.archived && p.stageEnum in setOf(
                ProjectStage.AWAITING_PAYMENT,
                ProjectStage.AWAITING_MATERIALS,
                ProjectStage.CLIENT_REVIEW,
                ProjectStage.REVISIONS,
                ProjectStage.READY_FOR_DELIVERY,
            )
        }.sortedBy { it.projectNumber }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = snapshot.settings.agencyName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Verified operational snapshot",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onAddLeadClick,
                    modifier = Modifier.testTag("dashboard_add_lead_button"),
                ) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Add Lead")
                }
            }
        }

        // Key business statistics (2x2 restrained grid)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiCard(
                        label = "Total Leads",
                        value = report.totalLeads.toString(),
                        sub = "${report.interestedLeads} interested",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenLeads,
                    )
                    KpiCard(
                        label = "Clients",
                        value = report.totalClients.toString(),
                        sub = "${report.leadsConverted} converted",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenClients,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiCard(
                        label = "Active Projects",
                        value = report.activeProjects.toString(),
                        sub = "${report.completedWebsites} delivered",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenProjects,
                    )
                    KpiCard(
                        label = "Follow-ups Due",
                        value = attentionFollowUps.size.toString(),
                        sub = "Overdue & today",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenFollowUps,
                    )
                }
            }
        }

        // Dedicated Summary Cards for Current Leads, Clients, and Projects
        item {
            SectionHeader(
                title = "Current Pipeline Summary",
                subtitle = "Live breakdown of active Leads, Clients, and Projects",
            )
        }
        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isWide = maxWidth >= 840.dp
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LeadsSummaryCard(
                            currentLeads = currentLeads,
                            totalLeadsCount = snapshot.leads.size,
                            onViewAll = onOpenLeads,
                            onOpenLead = onOpenLead,
                            modifier = Modifier.weight(1f),
                        )
                        ClientsSummaryCard(
                            currentClients = currentClients,
                            totalClientsCount = snapshot.clients.size,
                            onViewAll = onOpenClients,
                            onOpenClient = onOpenClient,
                            modifier = Modifier.weight(1f),
                        )
                        ProjectsSummaryCard(
                            currentProjects = currentProjects,
                            attentionCount = attentionProjects.size,
                            onViewAll = onOpenProjects,
                            onOpenProject = onOpenProject,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LeadsSummaryCard(
                            currentLeads = currentLeads,
                            totalLeadsCount = snapshot.leads.size,
                            onViewAll = onOpenLeads,
                            onOpenLead = onOpenLead,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ClientsSummaryCard(
                            currentClients = currentClients,
                            totalClientsCount = snapshot.clients.size,
                            onViewAll = onOpenClients,
                            onOpenClient = onOpenClient,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ProjectsSummaryCard(
                            currentProjects = currentProjects,
                            attentionCount = attentionProjects.size,
                            onViewAll = onOpenProjects,
                            onOpenProject = onOpenProject,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // Multi-currency financial summary (strictly separated)
        if (snapshot.settings.showDashboardFinancials) {
            item {
                SectionHeader(
                    title = "Financial Summary by Currency",
                    subtitle = "Currencies are strictly separated for ledger accuracy",
                )
            }
            if (report.currencyAggregates.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.AccountBalanceWallet,
                        title = "No recorded client financials",
                        description = "Convert a confirmed lead or add a client to begin tracking multi-currency revenue and balances.",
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
                            Text(
                                text = agg.currency.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            StatusPill("${agg.clientCount} clients", PillTone.ACCENT)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            FinancialStatCol(
                                label = "Agreed",
                                amount = AgencyCalculator.formatMoney(agg.totalAgreedMinor, agg.currency),
                            )
                            FinancialStatCol(
                                label = "Collected",
                                amount = AgencyCalculator.formatMoney(agg.totalCollectedMinor, agg.currency),
                            )
                            FinancialStatCol(
                                label = "Outstanding",
                                amount = AgencyCalculator.formatMoney(agg.totalOutstandingMinor, agg.currency),
                            )
                        }
                    }
                }
            }
        }

        // Follow-ups requiring attention
        if (snapshot.settings.showFollowUpReminders) {
            item {
                SectionHeader(
                    title = "Follow-ups Requiring Attention",
                    actionLabel = "View All",
                    onActionClick = onOpenFollowUps,
                )
            }
            if (attentionFollowUps.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.EventRepeat,
                        title = "No overdue or today follow-ups",
                        description = "Scheduled outreach reminders will surface here on their due date.",
                    )
                }
            } else {
                items(attentionFollowUps.take(5), key = { it.id }) { fu ->
                    val bucket = AgencyMetricsCalculator.classifyFollowUp(
                        fu,
                        System.currentTimeMillis(),
                        snapshot.settings.timeZone,
                    )
                    SaaSCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    RecordNumberBadge(fu.targetTypeEnum.label, fu.targetNumber)
                                    StatusPill(
                                        label = if (bucket == FollowUpBucket.OVERDUE) "Overdue" else "Due Today",
                                        tone = if (bucket == FollowUpBucket.OVERDUE) PillTone.DANGER else PillTone.WARNING,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = fu.targetName,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "${fu.purpose} • ${
                                        AgencyMetricsCalculator.formatDate(
                                            fu.scheduledDateMillis,
                                            snapshot.settings.dateFormat,
                                            snapshot.settings.timeZone,
                                        )
                                    }",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(onClick = { onCompleteFollowUp(fu) }) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = "Complete follow-up", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Done")
                            }
                        }
                    }
                }
            }
        }

        // Projects needing attention
        item {
            SectionHeader(
                title = "Projects Needing Attention",
                subtitle = "Awaiting materials, payment, review, revisions, or delivery",
            )
        }
        if (attentionProjects.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Web,
                    title = "No blocked or pending-review projects",
                    description = "Projects awaiting client review, materials, payment, or delivery will appear here.",
                )
            }
        } else {
            items(attentionProjects.take(5), key = { it.id }) { proj ->
                SaaSCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onOpenProject(proj) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RecordNumberBadge("Project", proj.projectNumber)
                                StatusPill(proj.stageEnum.label, PillTone.WARNING)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(proj.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Client #${proj.clientNumber} • ${proj.clientBusinessName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Recent Activity
        item {
            SectionHeader(
                title = "Recent Activity",
                actionLabel = "Full Audit Log",
                onActionClick = onOpenActivityLog,
            )
        }
        if (snapshot.activityLogs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.History,
                    title = "No recorded activity yet",
                    description = "Every lead, client, project, and payment operation is logged here permanently.",
                )
            }
        } else {
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    val recent = snapshot.activityLogs.take(6)
                    recent.forEachIndexed { idx, log ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = log.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = AgencyMetricsCalculator.formatDateTime(
                                    log.occurredAtMillis,
                                    snapshot.settings.timeZone,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (idx < recent.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LeadsSummaryCard(
    currentLeads: List<Lead>,
    totalLeadsCount: Int,
    onViewAll: () -> Unit,
    onOpenLead: (Lead) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interestedOrWarm = remember(currentLeads) {
        currentLeads.count {
            it.statusEnum in setOf(
                LeadStatus.INTERESTED,
                LeadStatus.REQUESTED_PRICING,
                LeadStatus.NEGOTIATING,
                LeadStatus.AWAITING_PAYMENT,
            )
        }
    }
    val contacted = remember(currentLeads) {
        currentLeads.count { it.statusEnum == LeadStatus.CONTACTED || it.statusEnum == LeadStatus.AWAITING_RESPONSE }
    }
    SummarySectionCard(
        icon = Icons.Filled.Leaderboard,
        title = "Current Leads",
        countText = "${currentLeads.size} active",
        subtitle = "$interestedOrWarm warm/negotiating • $contacted awaiting • $totalLeadsCount total",
        actionLabel = "All Leads",
        onViewAll = onViewAll,
        emptyText = "No active leads yet. Tap Add Lead to record your first prospect.",
        modifier = modifier.testTag("dashboard_leads_summary_card"),
        hasItems = currentLeads.isNotEmpty(),
    ) {
        currentLeads.take(3).forEachIndexed { idx, lead ->
            SummaryRowItem(
                badgePrefix = "Lead",
                badgeNumber = lead.leadNumber,
                primaryText = lead.businessName,
                secondaryText = lead.location.ifBlank { lead.phoneNumber },
                pillLabel = lead.statusEnum.label,
                pillTone = if (lead.statusEnum == LeadStatus.WON) PillTone.SUCCESS else PillTone.ACCENT,
                onClick = { onOpenLead(lead) },
            )
            if (idx < minOf(currentLeads.size, 3) - 1) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun ClientsSummaryCard(
    currentClients: List<Client>,
    totalClientsCount: Int,
    onViewAll: () -> Unit,
    onOpenClient: (Client) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeStatusCount = remember(currentClients) {
        currentClients.count { it.statusEnum == ClientStatus.ACTIVE }
    }
    val convertedCount = remember(currentClients) {
        currentClients.count { it.originalLeadNumber != null }
    }
    SummarySectionCard(
        icon = Icons.Filled.Business,
        title = "Current Clients",
        countText = "${currentClients.size} active",
        subtitle = "$activeStatusCount in active status • $convertedCount converted from leads • $totalClientsCount total",
        actionLabel = "All Clients",
        onViewAll = onViewAll,
        emptyText = "No active clients yet. Convert a confirmed lead or add one in Pipeline.",
        modifier = modifier.testTag("dashboard_clients_summary_card"),
        hasItems = currentClients.isNotEmpty(),
    ) {
        currentClients.take(3).forEachIndexed { idx, client ->
            SummaryRowItem(
                badgePrefix = "Client",
                badgeNumber = client.clientNumber,
                primaryText = client.businessName,
                secondaryText = AgencyCalculator.formatMoney(client.agreedPriceMinor, client.currencyEnum),
                pillLabel = client.statusEnum.label,
                pillTone = if (client.statusEnum == ClientStatus.ACTIVE) PillTone.SUCCESS else PillTone.NEUTRAL,
                onClick = { onOpenClient(client) },
            )
            if (idx < minOf(currentClients.size, 3) - 1) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun ProjectsSummaryCard(
    currentProjects: List<Project>,
    attentionCount: Int,
    onViewAll: () -> Unit,
    onOpenProject: (Project) -> Unit,
    modifier: Modifier = Modifier,
) {
    val inProgress = remember(currentProjects) {
        currentProjects.filter { it.stageEnum != ProjectStage.DELIVERED }
    }
    val deliveredCount = remember(currentProjects) {
        currentProjects.count { it.stageEnum == ProjectStage.DELIVERED }
    }
    val displayProjects = remember(currentProjects, inProgress) {
        (inProgress.ifEmpty { currentProjects }).take(3)
    }
    SummarySectionCard(
        icon = Icons.Filled.FolderOpen,
        title = "Current Projects",
        countText = "${inProgress.size} in progress",
        subtitle = "$deliveredCount delivered • $attentionCount needing action • ${currentProjects.size} active",
        actionLabel = "All Projects",
        onViewAll = onViewAll,
        emptyText = "No active projects yet. Create a project under any confirmed client.",
        modifier = modifier.testTag("dashboard_projects_summary_card"),
        hasItems = currentProjects.isNotEmpty(),
    ) {
        displayProjects.forEachIndexed { idx, project ->
            SummaryRowItem(
                badgePrefix = "Project",
                badgeNumber = project.projectNumber,
                primaryText = project.title,
                secondaryText = "Client #${project.clientNumber} • ${project.clientBusinessName}",
                pillLabel = project.stageEnum.label,
                pillTone = if (project.stageEnum == ProjectStage.DELIVERED) PillTone.SUCCESS else PillTone.WARNING,
                onClick = { onOpenProject(project) },
            )
            if (idx < displayProjects.lastIndex) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun SummarySectionCard(
    icon: ImageVector,
    title: String,
    countText: String,
    subtitle: String,
    actionLabel: String,
    onViewAll: () -> Unit,
    emptyText: String,
    hasItems: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SaaSCard(
        modifier = modifier,
        onClick = onViewAll,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusPill(label = countText, tone = PillTone.ACCENT)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        if (!hasItems) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp),
                )
            }
        } else {
            content()
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onViewAll,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text(actionLabel)
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SummaryRowItem(
    badgePrefix: String,
    badgeNumber: Long,
    primaryText: String,
    secondaryText: String,
    pillLabel: String,
    pillTone: PillTone,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RecordNumberBadge(badgePrefix, badgeNumber)
                Text(
                    text = primaryText,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (secondaryText.isNotBlank()) {
                Text(
                    text = secondaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        StatusPill(label = pillLabel, tone = pillTone)
    }
}

@Composable
private fun KpiCard(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    SaaSCard(modifier = modifier, onClick = onClick) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FinancialStatCol(
    label: String,
    amount: String,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = amount,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
