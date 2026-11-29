package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAddAlt1
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.AgencySnapshot
import com.example.audio.VoiceAudioRecorder
import com.example.logic.AgencyCalculator
import com.example.logic.AgencyMetricsCalculator
import com.example.model.Client
import com.example.model.ClientStatus
import com.example.model.CurrencyCode
import com.example.model.FollowUpTargetType
import com.example.model.Lead
import com.example.model.LeadStatus
import com.example.model.Project
import com.example.model.ProjectStage
import com.example.model.RejectionReason
import com.example.ui.components.PillTone
import com.example.ui.components.RecordNumberBadge
import com.example.ui.components.SaaSCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusDanger

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeadDetailScreen(
    lead: Lead,
    snapshot: AgencySnapshot,
    isTranscribingAudio: Boolean = false,
    onTranscribeCallNote: (ByteArray, (String) -> Unit) -> Unit = { _, _ -> },
    onShowMessage: (String) -> Unit = {},
    onBack: () -> Unit,
    onUpdateLead: (LeadStatus, String, String, String, String, String, String, String, String) -> Unit,
    onToggleArchive: (Boolean) -> Unit,
    onConfirmConvert: (String, String, CurrencyCode, Long, String, String) -> Unit,
    onMoveToRejected: (RejectionReason, String) -> Unit,
    onScheduleFollowUp: (Long, String, String) -> Unit,
    onOpenClientById: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var selectedStatus by remember(lead.id, lead.status) { mutableStateOf(lead.statusEnum) }
    var statusExpanded by remember { mutableStateOf(false) }
    var updateNote by remember { mutableStateOf("") }
    var businessName by remember(lead.id) { mutableStateOf(lead.businessName) }
    var phone by remember(lead.id) { mutableStateOf(lead.phoneNumber) }
    var mapsLink by remember(lead.id) { mutableStateOf(lead.mapsLink) }
    var category by remember(lead.id) { mutableStateOf(lead.category) }
    var services by remember(lead.id) { mutableStateOf(lead.services) }
    var location by remember(lead.id) { mutableStateOf(lead.location) }
    var notes by remember(lead.id) { mutableStateOf(lead.notes) }

    var showConvertDialog by remember { mutableStateOf(false) }
    var showRejectDialog by remember { mutableStateOf(false) }
    var showFollowUpDialog by remember { mutableStateOf(false) }

    val recorder = remember(context) { VoiceAudioRecorder(context.applicationContext) }
    var isRecordingNote by remember { mutableStateOf(false) }
    DisposableEffect(recorder) {
        onDispose { recorder.stopAndDelete() }
    }
    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            recorder.startRecording()
                .onSuccess { isRecordingNote = true }
                .onFailure { err -> onShowMessage("Could not start microphone: ${err.localizedMessage}") }
        } else {
            onShowMessage("Microphone permission is required to dictate voice call notes.")
        }
    }

    val history = remember(snapshot.activityLogs, lead.id) {
        snapshot.activityLogs.filter { it.entityType == "LEAD" && it.entityId == lead.id }
            .sortedByDescending { it.occurredAtMillis }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RecordNumberBadge("Lead", lead.leadNumber)
                        Text(lead.businessName, maxLines = 1)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { onToggleArchive(!lead.archived) }) {
                        Icon(
                            if (lead.archived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                            contentDescription = if (lead.archived) "Restore Lead" else "Archive Lead",
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(lead.statusEnum.label, PillTone.ACCENT)
                        val added = lead.createdAt?.toDate()?.time
                        if (added != null) {
                            Text(
                                "Added ${AgencyMetricsCalculator.formatDate(added, snapshot.settings.dateFormat, snapshot.settings.timeZone)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (lead.latestUpdate.isNotBlank()) {
                        Text("Latest Update: ${lead.latestUpdate}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (lead.mapsLink.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lead.mapsLink)))
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Open Google Maps Listing")
                        }
                    }
                    lead.convertedClientId?.let { cId ->
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { onOpenClientById(cId) }) {
                            Text("Converted to Client #${lead.convertedClientNumber}")
                        }
                    }
                }
            }

            // Action bar: Convert / Schedule Follow-Up / Reject
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (lead.convertedClientNumber == null) {
                        Button(
                            onClick = { showConvertDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("convert_lead_to_client_btn"),
                        ) {
                            Icon(Icons.Filled.PersonAddAlt1, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Convert to Client")
                        }
                    }
                    OutlinedButton(
                        onClick = { showFollowUpDialog = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Follow-Up")
                    }
                    if (lead.convertedClientNumber == null) {
                        OutlinedButton(onClick = { showRejectDialog = true }) {
                            Icon(Icons.Filled.Block, contentDescription = "Reject Prospect", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Edit & Update Lead Status
            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Update Lead Profile & Status", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    ExposedDropdownMenuBox(
                        expanded = statusExpanded,
                        onExpandedChange = { statusExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = selectedStatus.label,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Lead Status") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = statusExpanded,
                            onDismissRequest = { statusExpanded = false },
                        ) {
                            LeadStatus.entries.forEach { st ->
                                DropdownMenuItem(
                                    text = { Text(st.label) },
                                    onClick = {
                                        selectedStatus = st
                                        statusExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = updateNote,
                        onValueChange = { updateNote = it },
                        label = { Text("New Conversation / Customer Response Update") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("lead_update_note_input"),
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            if (isRecordingNote) {
                                isRecordingNote = false
                                recorder.stopAndReadBytes()
                                    .onSuccess { bytes ->
                                        onTranscribeCallNote(bytes) { transcript ->
                                            updateNote = if (updateNote.isBlank()) transcript else "${updateNote.trim()}\n$transcript"
                                        }
                                    }
                                    .onFailure { err ->
                                        onShowMessage(err.localizedMessage ?: "Audio capture failed.")
                                    }
                            } else {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    recorder.startRecording()
                                        .onSuccess { isRecordingNote = true }
                                        .onFailure { err -> onShowMessage("Could not start microphone: ${err.localizedMessage}") }
                                } else {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        enabled = !isTranscribingAudio,
                        modifier = Modifier.fillMaxWidth().testTag("lead_dictate_note_btn"),
                    ) {
                        when {
                            isRecordingNote -> {
                                Icon(Icons.Filled.Stop, contentDescription = null, tint = StatusDanger, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stop & Transcribe Call Note", color = StatusDanger)
                            }
                            isTranscribingAudio -> {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Transcribing Call Note...")
                            }
                            else -> {
                                Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Dictate Call Summary (AI Transcribe)")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = businessName,
                        onValueChange = { businessName = it },
                        label = { Text("Business Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Phone Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = mapsLink,
                        onValueChange = { mapsLink = it },
                        label = { Text("Google Maps Link") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Category") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = services,
                        onValueChange = { services = it },
                        label = { Text("Services") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Location") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            onUpdateLead(selectedStatus, updateNote, businessName, phone, mapsLink, category, services, location, notes)
                            updateNote = ""
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_lead_update_btn"),
                    ) {
                        Text("Save Update (Preserves History)")
                    }
                }
            }

            // Activity History
            item {
                Text("Complete Activity History (${history.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(history, key = { it.id }) { h ->
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text(h.summary, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        AgencyMetricsCalculator.formatDateTime(h.occurredAtMillis, snapshot.settings.timeZone),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showConvertDialog) {
        ConvertLeadConfirmDialog(
            lead = lead,
            defaultCountry = snapshot.settings.defaultCountry,
            defaultCurrency = snapshot.settings.currencyEnum,
            onDismiss = { showConvertDialog = false },
            onConfirm = { contact, country, cur, minor, arr, note ->
                onConfirmConvert(contact, country, cur, minor, arr, note)
                showConvertDialog = false
            },
        )
    }

    if (showRejectDialog) {
        RejectLeadDialog(
            lead = lead,
            onDismiss = { showRejectDialog = false },
            onConfirm = { reason, note ->
                onMoveToRejected(reason, note)
                showRejectDialog = false
                onBack()
            },
        )
    }

    if (showFollowUpDialog) {
        ScheduleFollowUpDialog(
            targetLabel = "Lead #${lead.leadNumber} — ${lead.businessName}",
            onDismiss = { showFollowUpDialog = false },
            onSave = { dateMs, purpose, note ->
                onScheduleFollowUp(dateMs, purpose, note)
                showFollowUpDialog = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConvertLeadConfirmDialog(
    lead: Lead,
    defaultCountry: String,
    defaultCurrency: CurrencyCode,
    onDismiss: () -> Unit,
    onConfirm: (String, String, CurrencyCode, Long, String, String) -> Unit,
) {
    var contactName by remember { mutableStateOf("") }
    var country by remember { mutableStateOf(defaultCountry) }
    var currency by remember { mutableStateOf(defaultCurrency) }
    var curExpanded by remember { mutableStateOf(false) }
    var priceText by remember { mutableStateOf("") }
    var arrangement by remember { mutableStateOf("50% upfront, 50% on delivery") }
    var notes by remember { mutableStateOf(lead.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm Client Conversion") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Confirm that Lead #${lead.leadNumber} (${lead.businessName}) has explicitly agreed to work with your agency. Original lead #${lead.leadNumber} history will be preserved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = contactName,
                    onValueChange = { contactName = it },
                    label = { Text("Contact Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = country,
                    onValueChange = { country = it },
                    label = { Text("Country *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ExposedDropdownMenuBox(expanded = curExpanded, onExpandedChange = { curExpanded = it }) {
                    OutlinedTextField(
                        value = currency.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Currency *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = curExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = curExpanded, onDismissRequest = { curExpanded = false }) {
                        CurrencyCode.entries.forEach { c ->
                            DropdownMenuItem(
                                text = { Text(c.displayName) },
                                onClick = {
                                    currency = c
                                    curExpanded = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text("Agreed Price (${currency.name}) *") },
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
                    label = { Text("Client Notes") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            val minor = AgencyCalculator.parseMajorToMinor(priceText)
            Button(
                onClick = { if (minor != null) onConfirm(contactName, country, currency, minor, arrangement, notes) },
                enabled = minor != null && country.isNotBlank(),
                modifier = Modifier.testTag("confirm_convert_client_btn"),
            ) {
                Text("Confirm Conversion")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RejectLeadDialog(
    lead: Lead,
    onDismiss: () -> Unit,
    onConfirm: (RejectionReason, String) -> Unit,
) {
    var reason by remember { mutableStateOf(RejectionReason.NOT_INTERESTED) }
    var expanded by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to Rejected Prospects") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Lead #${lead.leadNumber} (${lead.businessName}) will be archived from active leads and preserved in Rejected Prospects.",
                    style = MaterialTheme.typography.bodySmall,
                )
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = reason.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Rejection Reason") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        RejectionReason.entries.forEach { r ->
                            DropdownMenuItem(
                                text = { Text(r.label) },
                                onClick = { reason = r; expanded = false },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Reason Notes") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(reason, notes) }) { Text("Confirm Rejection") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ScheduleFollowUpDialog(
    targetLabel: String,
    onDismiss: () -> Unit,
    onSave: (Long, String, String) -> Unit,
) {
    var daysOffsetText by remember { mutableStateOf("2") }
    var purpose by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schedule Follow-Up") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(targetLabel, style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(
                    value = daysOffsetText,
                    onValueChange = { daysOffsetText = it },
                    label = { Text("Days from today (0 = today, -1 = yesterday)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = purpose,
                    onValueChange = { purpose = it },
                    label = { Text("Follow-Up Purpose *") },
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
            Button(
                onClick = {
                    val days = daysOffsetText.toLongOrNull() ?: 1L
                    val scheduled = System.currentTimeMillis() + days * 86_400_000L
                    onSave(scheduled, purpose, notes)
                },
                enabled = purpose.isNotBlank(),
            ) {
                Text("Save Follow-Up")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClientDetailScreen(
    client: Client,
    snapshot: AgencySnapshot,
    onBack: () -> Unit,
    onUpdateClient: (String, String, String, String, CurrencyCode, Long, String, ClientStatus, String, String) -> Unit,
    onToggleArchive: (Boolean) -> Unit,
    onOpenProject: (Project) -> Unit,
    onScheduleFollowUp: (Long, String, String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val summary = remember(client, snapshot.payments) {
        AgencyCalculator.calculateClientSummary(client, snapshot.payments)
    }
    val clientProjects = remember(snapshot.projects, client.id) {
        snapshot.projects.filter { it.clientId == client.id }.sortedBy { it.projectNumber }
    }
    val clientPayments = remember(snapshot.payments, client.id) {
        snapshot.payments.filter { it.clientId == client.id }.sortedByDescending { it.paymentDateMillis }
    }

    var businessName by remember(client.id) { mutableStateOf(client.businessName) }
    var contactName by remember(client.id) { mutableStateOf(client.contactName) }
    var phone by remember(client.id) { mutableStateOf(client.phoneNumber) }
    var country by remember(client.id) { mutableStateOf(client.country) }
    var currency by remember(client.id) { mutableStateOf(client.currencyEnum) }
    var priceText by remember(client.id) { mutableStateOf((client.agreedPriceMinor / 100.0).toString()) }
    var arrangement by remember(client.id) { mutableStateOf(client.paymentArrangement) }
    var status by remember(client.id) { mutableStateOf(client.statusEnum) }
    var notes by remember(client.id) { mutableStateOf(client.notes) }
    var priceReason by remember { mutableStateOf("") }
    var statusExpanded by remember { mutableStateOf(false) }
    var showFollowUpDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RecordNumberBadge("Client", client.clientNumber)
                        Text(client.businessName, maxLines = 1)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { onToggleArchive(!client.archived) }) {
                        Icon(
                            if (client.archived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                            contentDescription = "Archive Client",
                        )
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Agreed Price", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                AgencyCalculator.formatMoney(summary.agreedPriceMinor, summary.currency),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                            )
                        }
                        Column {
                            Text("Amount Paid", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                AgencyCalculator.formatMoney(summary.netPaidMinor, summary.currency),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        Column {
                            Text("Outstanding", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                AgencyCalculator.formatMoney(summary.outstandingBalanceMinor, summary.currency),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    client.originalLeadNumber?.let {
                        Text("Original Lead: Lead #$it • Converted ${AgencyMetricsCalculator.formatDate(client.conversionDateMillis, snapshot.settings.dateFormat, snapshot.settings.timeZone)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { showFollowUpDialog = true }) {
                        Icon(Icons.Filled.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Schedule Client Follow-Up")
                    }
                }
            }

            item {
                Text("Linked Projects (${clientProjects.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(clientProjects, key = { it.id }) { p ->
                SaaSCard(modifier = Modifier.fillMaxWidth(), onClick = { onOpenProject(p) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RecordNumberBadge("Project", p.projectNumber)
                        StatusPill(p.stageEnum.label, PillTone.ACCENT)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(p.title, style = MaterialTheme.typography.titleSmall)
                }
            }

            item {
                Text("Payment History (${clientPayments.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(clientPayments, key = { it.id }) { pay ->
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(pay.typeEnum.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            AgencyCalculator.formatMoney(pay.amountMinor, pay.currencyEnum),
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                        )
                    }
                    Text(pay.description, style = MaterialTheme.typography.bodySmall)
                    if (pay.reversed) {
                        StatusPill("REVERSED: ${pay.reversalReason}", PillTone.DANGER)
                    }
                }
            }

            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Edit Client Details", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = businessName, onValueChange = { businessName = it }, label = { Text("Business Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = contactName, onValueChange = { contactName = it }, label = { Text("Contact Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = country, onValueChange = { country = it }, label = { Text("Country") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Agreed Price (${currency.name})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = priceReason,
                        onValueChange = { priceReason = it },
                        label = { Text("Reason for Price Change (if changing price)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    ExposedDropdownMenuBox(expanded = statusExpanded, onExpandedChange = { statusExpanded = it }) {
                        OutlinedTextField(
                            value = status.label,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Client Status") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = statusExpanded, onDismissRequest = { statusExpanded = false }) {
                            ClientStatus.entries.forEach { st ->
                                DropdownMenuItem(text = { Text(st.label) }, onClick = { status = st; statusExpanded = false })
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = arrangement, onValueChange = { arrangement = it }, label = { Text("Payment Arrangement") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    val parsedMinor = AgencyCalculator.parseMajorToMinor(priceText) ?: client.agreedPriceMinor
                    Button(
                        onClick = {
                            onUpdateClient(businessName, contactName, phone, country, currency, parsedMinor, arrangement, status, notes, priceReason)
                            priceReason = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save Client Changes")
                    }
                }
            }
        }
    }

    if (showFollowUpDialog) {
        ScheduleFollowUpDialog(
            targetLabel = "Client #${client.clientNumber} — ${client.businessName}",
            onDismiss = { showFollowUpDialog = false },
            onSave = { dateMs, purpose, note ->
                onScheduleFollowUp(dateMs, purpose, note)
                showFollowUpDialog = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailScreen(
    project: Project,
    snapshot: AgencySnapshot,
    onOpenCreativeStudio: (String) -> Unit = {},
    onBack: () -> Unit,
    onUpdateProject: (String, String, Long, ProjectStage, String, String, String, String, Boolean) -> Unit,
) {
    BackHandler(onBack = onBack)

    var title by remember(project.id) { mutableStateOf(project.title) }
    var requirements by remember(project.id) { mutableStateOf(project.requirements) }
    var priceText by remember(project.id) { mutableStateOf((project.agreedPriceMinor / 100.0).toString()) }
    var stage by remember(project.id, project.stage) { mutableStateOf(project.stageEnum) }
    var stageExpanded by remember { mutableStateOf(false) }
    var websiteUrl by remember(project.id) { mutableStateOf(project.websiteUrl) }
    var devNotes by remember(project.id) { mutableStateOf(project.developmentNotes) }
    var revisions by remember(project.id) { mutableStateOf(project.revisionHistory) }
    var deliveryNotes by remember(project.id) { mutableStateOf(project.deliveryNotes) }
    var showDeliveryConfirmDialog by remember { mutableStateOf(false) }

    val history = remember(snapshot.activityLogs, project.id) {
        snapshot.activityLogs.filter { it.entityType == "PROJECT" && it.entityId == project.id }
            .sortedByDescending { it.occurredAtMillis }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RecordNumberBadge("Project", project.projectNumber)
                        Text(project.title, maxLines = 1)
                    }
                },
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
                    Text(
                        "Client #${project.clientNumber} • ${project.clientBusinessName}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        "Agreed Price: ${AgencyCalculator.formatMoney(project.agreedPriceMinor, project.currencyEnum)}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(project.stageEnum.label, if (project.stageEnum == ProjectStage.DELIVERED) PillTone.SUCCESS else PillTone.ACCENT)
                        OutlinedButton(
                            onClick = {
                                val conceptPrompt = buildString {
                                    append("Modern editorial website hero visual for ${project.clientBusinessName} (${project.title}). ")
                                    if (project.requirements.isNotBlank()) {
                                        append("Style & scope: ${project.requirements.take(180)}")
                                    }
                                }
                                onOpenCreativeStudio(conceptPrompt)
                            },
                            modifier = Modifier.testTag("project_open_studio_btn"),
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Design Concept")
                        }
                    }
                }
            }

            item {
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Project Execution & Stage", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    ExposedDropdownMenuBox(expanded = stageExpanded, onExpandedChange = { stageExpanded = it }) {
                        OutlinedTextField(
                            value = stage.label,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Project Stage") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = stageExpanded) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = stageExpanded, onDismissRequest = { stageExpanded = false }) {
                            ProjectStage.entries.forEach { st ->
                                DropdownMenuItem(text = { Text(st.label) }, onClick = { stage = st; stageExpanded = false })
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Project Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Agreed Price (${project.currency})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = websiteUrl, onValueChange = { websiteUrl = it }, label = { Text("Website URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = requirements, onValueChange = { requirements = it }, label = { Text("Requirements") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = devNotes, onValueChange = { devNotes = it }, label = { Text("Development Notes") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = revisions, onValueChange = { revisions = it }, label = { Text("Revision History") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = deliveryNotes, onValueChange = { deliveryNotes = it }, label = { Text("Delivery Notes") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    val parsedMinor = AgencyCalculator.parseMajorToMinor(priceText) ?: project.agreedPriceMinor
                    Button(
                        onClick = {
                            if (stage == ProjectStage.DELIVERED && project.stageEnum != ProjectStage.DELIVERED) {
                                showDeliveryConfirmDialog = true
                            } else {
                                onUpdateProject(title, requirements, parsedMinor, stage, websiteUrl, devNotes, revisions, deliveryNotes, false)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_project_btn"),
                    ) {
                        Text(
                            if (stage == ProjectStage.DELIVERED && project.stageEnum != ProjectStage.DELIVERED) {
                                "Request Delivery Confirmation"
                            } else {
                                "Save Project Changes"
                            }
                        )
                    }
                }
            }

            item {
                Text("Project History (${history.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(history, key = { it.id }) { h ->
                SaaSCard(modifier = Modifier.fillMaxWidth()) {
                    Text(h.summary, style = MaterialTheme.typography.bodySmall)
                    Text(
                        AgencyMetricsCalculator.formatDateTime(h.occurredAtMillis, snapshot.settings.timeZone),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showDeliveryConfirmDialog) {
        val parsedMinor = AgencyCalculator.parseMajorToMinor(priceText) ?: project.agreedPriceMinor
        AlertDialog(
            onDismissRequest = { showDeliveryConfirmDialog = false },
            icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null) },
            title = { Text("Confirm Project Delivery") },
            text = {
                Text(
                    "Confirm that Project #${project.projectNumber} (${project.title}) for Client #${project.clientNumber} (${project.clientBusinessName}) is officially Delivered. This action will be recorded in the audit log."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateProject(title, requirements, parsedMinor, ProjectStage.DELIVERED, websiteUrl, devNotes, revisions, deliveryNotes, true)
                        showDeliveryConfirmDialog = false
                    },
                    modifier = Modifier.testTag("confirm_project_delivered_btn"),
                ) {
                    Text("Confirm Delivered")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeliveryConfirmDialog = false }) { Text("Cancel") }
            },
        )
    }
}
