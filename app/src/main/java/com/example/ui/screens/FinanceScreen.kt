package com.example.ui.screens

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
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.ai.AgencySnapshot
import com.example.logic.AgencyCalculator
import com.example.logic.AgencyMetricsCalculator
import com.example.model.Client
import com.example.model.PaymentRecord
import com.example.model.PaymentTransactionType
import com.example.model.Project
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PillTone
import com.example.ui.components.RecordNumberBadge
import com.example.ui.components.SaaSCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.MonoFontFamily

@Composable
fun FinanceScreen(
    snapshot: AgencySnapshot,
    onRecordPayment: (Client, Project?, PaymentTransactionType, Long, Long, String) -> Unit,
    onReversePayment: (PaymentRecord, String) -> Unit,
) {
    val currencyAggregates = remember(snapshot.clients, snapshot.payments) {
        AgencyCalculator.aggregateByCurrency(snapshot.clients, snapshot.payments)
    }
    var showAddPaymentDialog by remember { mutableStateOf(false) }
    var paymentToReverse by remember { mutableStateOf<PaymentRecord?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Financial Ledger", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Currencies NGN, USD, GBP & EUR are calculated separately",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { showAddPaymentDialog = true },
                    enabled = snapshot.clients.any { !it.archived },
                    modifier = Modifier.testTag("record_payment_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Record")
                }
            }
        }

        if (currencyAggregates.isNotEmpty()) {
            item {
                SectionHeader(title = "Currency Ledgers")
            }
            items(currencyAggregates.values.toList(), key = { it.currency.name }) { agg ->
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text(agg.currency.displayName, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Agreed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                AgencyCalculator.formatMoney(agg.totalAgreedMinor, agg.currency),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                            )
                        }
                        Column {
                            Text("Collected", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                AgencyCalculator.formatMoney(agg.totalCollectedMinor, agg.currency),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        Column {
                            Text("Outstanding", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                AgencyCalculator.formatMoney(agg.totalOutstandingMinor, agg.currency),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Transaction Audit History (${snapshot.payments.size})",
                subtitle = "Reversed transactions stay visible for audit integrity",
            )
        }

        if (snapshot.payments.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.AccountBalanceWallet,
                    title = "No financial transactions recorded",
                    description = "Record confirmed client deposits, milestone payments, refunds, or authorised adjustments here.",
                )
            }
        } else {
            items(snapshot.payments, key = { it.id }) { p ->
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RecordNumberBadge("Client", p.clientNumber)
                            StatusPill(
                                label = p.typeEnum.label,
                                tone = if (p.reversed) PillTone.DANGER else if (p.typeEnum.addsToPaid) PillTone.SUCCESS else PillTone.WARNING,
                            )
                        }
                        Text(
                            text = AgencyCalculator.formatMoney(p.amountMinor, p.currencyEnum),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(p.clientBusinessName, style = MaterialTheme.typography.titleSmall)
                    Text(p.description, style = MaterialTheme.typography.bodySmall)
                    Text(
                        AgencyMetricsCalculator.formatDate(p.paymentDateMillis, snapshot.settings.dateFormat, snapshot.settings.timeZone),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (p.reversed) {
                        Spacer(Modifier.height(6.dp))
                        StatusPill("REVERSED: ${p.reversalReason}", PillTone.DANGER)
                    } else {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { paymentToReverse = p }) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Reverse with Audit Reason")
                        }
                    }
                }
            }
        }
    }

    if (showAddPaymentDialog) {
        RecordPaymentDialog(
            clients = snapshot.clients.filter { !it.archived },
            projects = snapshot.projects.filter { !it.archived },
            onDismiss = { showAddPaymentDialog = false },
            onConfirm = { client, proj, type, minor, dateMs, desc ->
                onRecordPayment(client, proj, type, minor, dateMs, desc)
                showAddPaymentDialog = false
            },
        )
    }

    paymentToReverse?.let { target ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { paymentToReverse = null },
            title = { Text("Reverse Transaction") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Reversing ${target.typeEnum.label} of ${AgencyCalculator.formatMoney(target.amountMinor, target.currencyEnum)} for Client #${target.clientNumber} keeps the entry in the audit log while excluding it from paid totals.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Reversal Reason *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReversePayment(target, reason)
                        paymentToReverse = null
                    },
                    enabled = reason.isNotBlank(),
                ) {
                    Text("Confirm Reversal")
                }
            },
            dismissButton = {
                TextButton(onClick = { paymentToReverse = null }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordPaymentDialog(
    clients: List<Client>,
    projects: List<Project>,
    onDismiss: () -> Unit,
    onConfirm: (Client, Project?, PaymentTransactionType, Long, Long, String) -> Unit,
) {
    var selectedClient by remember { mutableStateOf(clients.firstOrNull()) }
    var clientExpanded by remember { mutableStateOf(false) }
    var selectedProject by remember { mutableStateOf<Project?>(null) }
    var projectExpanded by remember { mutableStateOf(false) }
    var txType by remember { mutableStateOf(PaymentTransactionType.DEPOSIT) }
    var typeExpanded by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var confirmChecked by remember { mutableStateOf(false) }

    val clientProjects = remember(selectedClient, projects) {
        projects.filter { it.clientId == selectedClient?.id }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Confirmed Payment") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExposedDropdownMenuBox(expanded = clientExpanded, onExpandedChange = { clientExpanded = it }) {
                    OutlinedTextField(
                        value = selectedClient?.let { "Client #${it.clientNumber} — ${it.businessName} (${it.currency})" } ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Client *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = clientExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = clientExpanded, onDismissRequest = { clientExpanded = false }) {
                        clients.forEach { c ->
                            DropdownMenuItem(
                                text = { Text("Client #${c.clientNumber} — ${c.businessName} (${c.currency})") },
                                onClick = {
                                    selectedClient = c
                                    selectedProject = null
                                    clientExpanded = false
                                },
                            )
                        }
                    }
                }

                if (clientProjects.isNotEmpty()) {
                    ExposedDropdownMenuBox(expanded = projectExpanded, onExpandedChange = { projectExpanded = it }) {
                        OutlinedTextField(
                            value = selectedProject?.let { "Project #${it.projectNumber} — ${it.title}" } ?: "Optional: Link Project",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Project (Optional)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = projectExpanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = projectExpanded, onDismissRequest = { projectExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("None") },
                                onClick = { selectedProject = null; projectExpanded = false },
                            )
                            clientProjects.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text("Project #${p.projectNumber} — ${p.title}") },
                                    onClick = { selectedProject = p; projectExpanded = false },
                                )
                            }
                        }
                    }
                }

                ExposedDropdownMenuBox(expanded = typeExpanded, onExpandedChange = { typeExpanded = it }) {
                    OutlinedTextField(
                        value = txType.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Transaction Type *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = typeExpanded, onDismissRequest = { typeExpanded = false }) {
                        PaymentTransactionType.entries.forEach { t ->
                            DropdownMenuItem(
                                text = { Text(t.label) },
                                onClick = { txType = t; typeExpanded = false },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount (${selectedClient?.currency ?: "NGN"}) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("payment_amount_input"),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description / Reference *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("payment_desc_input"),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(
                        checked = confirmChecked,
                        onCheckedChange = { confirmChecked = it },
                    )
                    Text(
                        "I confirm this payment has actually been received/verified.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            val client = selectedClient
            val minor = AgencyCalculator.parseMajorToMinor(amountText)
            Button(
                onClick = {
                    if (client != null && minor != null && minor > 0L) {
                        onConfirm(client, selectedProject, txType, minor, System.currentTimeMillis(), description)
                    }
                },
                enabled = client != null && minor != null && minor > 0L && description.isNotBlank() && confirmChecked,
                modifier = Modifier.testTag("confirm_record_payment_btn"),
            ) {
                Text("Record Transaction")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
