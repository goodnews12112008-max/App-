package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.AgencySnapshot
import com.example.ai.GroundingCitationParser
import com.example.ai.GroundingMode
import com.example.ai.PendingConfirmationAction
import com.example.audio.VoiceAudioRecorder
import com.example.logic.AgencyCalculator
import com.example.logic.AgencyMetricsCalculator
import com.example.model.AssistantRole
import com.example.model.ChatMessage
import com.example.model.ChatSender
import com.example.model.ChatThread
import com.example.model.Client
import com.example.model.CurrencyCode
import com.example.model.Lead
import com.example.model.PaymentTransactionType
import com.example.model.Project
import com.example.ui.LiveVoiceUiState
import com.example.ui.components.PillTone
import com.example.ui.components.SaaSCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusWarning

@Composable
fun AssistantsScreen(
    snapshot: AgencySnapshot,
    threads: List<ChatThread>,
    activeCompanionThreadId: String?,
    activeRecordsThreadId: String?,
    companionMessages: List<ChatMessage>,
    recordsMessages: List<ChatMessage>,
    isCompanionSending: Boolean,
    isRecordsSending: Boolean,
    companionGroundingMode: GroundingMode,
    isTranscribingAudio: Boolean,
    liveVoiceState: LiveVoiceUiState,
    pendingAction: PendingConfirmationAction?,
    onSelectGroundingMode: (GroundingMode) -> Unit,
    onTranscribeAudio: (ByteArray, (String) -> Unit) -> Unit,
    onStartLiveVoice: () -> Unit,
    onStopLiveVoice: () -> Unit,
    onSelectThread: (AssistantRole, String) -> Unit,
    onCreateNewThread: (AssistantRole, String?) -> Unit,
    onRenameThread: (String, String) -> Unit,
    onDeleteThread: (AssistantRole, String) -> Unit,
    onSendCompanion: (String) -> Unit,
    onSendRecordsManager: (String) -> Unit,
    onConfirmConvertLead: (Lead, String, String, CurrencyCode, Long, String, String) -> Unit,
    onConfirmDeliverProject: (Project) -> Unit,
    onConfirmRecordPayment: (Client, PaymentTransactionType, Long, String) -> Unit,
    onDismissPendingAction: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Companion, 1 = Records Manager
    val activeRole = if (selectedTab == 0) AssistantRole.COMPANION else AssistantRole.RECORDS_MANAGER
    val roleThreads = remember(threads, activeRole) {
        threads.filter { it.roleEnum == activeRole }
    }
    val activeThreadId = if (selectedTab == 0) activeCompanionThreadId else activeRecordsThreadId
    val activeThread = roleThreads.firstOrNull { it.id == activeThreadId }
    val messages = if (selectedTab == 0) companionMessages else recordsMessages
    val isSending = if (selectedTab == 0) isCompanionSending else isRecordsSending

    var inputText by remember(selectedTab) { mutableStateOf("") }
    var showThreadsDialog by remember { mutableStateOf(false) }
    var showLiveVoiceDialog by remember { mutableStateOf(false) }
    var threadToRename by remember { mutableStateOf<ChatThread?>(null) }
    var threadToDelete by remember { mutableStateOf<ChatThread?>(null) }
    var showConvertModalForLead by remember { mutableStateOf<Lead?>(null) }

    val recorder = remember(context) { VoiceAudioRecorder(context.applicationContext) }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var pendingAudioAction by remember { mutableStateOf<String?>(null) } // "DICTATE" or "LIVE"

    DisposableEffect(recorder) {
        onDispose {
            recorder.stopAndDelete()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingAudioAction
        pendingAudioAction = null
        if (!granted) {
            onShowMessage("Microphone permission is needed for voice input and live conversations.")
        } else if (action == "DICTATE") {
            recorder.startRecording()
                .onSuccess { isRecordingAudio = true }
                .onFailure { err -> onShowMessage("Could not start microphone: ${err.localizedMessage}") }
        } else if (action == "LIVE") {
            showLiveVoiceDialog = true
            onStartLiveVoice()
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, selectedTab) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        // Header & Role Switcher
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier.testTag("assistant_switcher_companion"),
                ) {
                    Text(snapshot.settings.companionName.ifBlank { "Companion" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = {
                        Icon(
                            Icons.Filled.Storage,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier.testTag("assistant_switcher_records"),
                ) {
                    Text(snapshot.settings.recordsManagerName.ifBlank { "Records Manager" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // Active thread bar + Role clarity pill
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StatusPill(
                                label = if (selectedTab == 0) "Read-Only Advisor" else "Live Database Manager",
                                tone = if (selectedTab == 0) PillTone.NEUTRAL else PillTone.ACCENT,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = activeThread?.title ?: "New ${activeRole.defaultTitle} Chat",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectedTab == 0) {
                            IconButton(
                                onClick = {
                                    val hasPermission = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasPermission) {
                                        showLiveVoiceDialog = true
                                        onStartLiveVoice()
                                    } else {
                                        pendingAudioAction = "LIVE"
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier.testTag("assistant_live_voice_btn"),
                            ) {
                                Icon(Icons.Filled.RecordVoiceOver, contentDescription = "Start Live Voice Call")
                            }
                        }
                        IconButton(
                            onClick = { showThreadsDialog = true },
                            modifier = Modifier.testTag("assistant_threads_btn"),
                        ) {
                            Icon(Icons.Filled.Forum, contentDescription = "Manage conversations")
                        }
                        IconButton(
                            onClick = { onCreateNewThread(activeRole, null) },
                            modifier = Modifier.testTag("assistant_new_chat_btn"),
                        ) {
                            Icon(Icons.Filled.AddComment, contentDescription = "New chat")
                        }
                    }
                }
            }

            if (selectedTab == 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GroundingMode.entries.forEach { mode ->
                        val icon = when (mode) {
                            GroundingMode.DATABASE_ONLY -> Icons.Filled.Storage
                            GroundingMode.GOOGLE_SEARCH -> Icons.Filled.Public
                            GroundingMode.GOOGLE_MAPS -> Icons.Filled.Map
                        }
                        FilterChip(
                            selected = companionGroundingMode == mode,
                            onClick = { onSelectGroundingMode(mode) },
                            leadingIcon = {
                                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("grounding_${mode.name.lowercase()}"),
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // Messages area
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SaaSCard(modifier = Modifier.widthIn(max = 460.dp)) {
                        Text(
                            text = if (selectedTab == 0) {
                                "${snapshot.settings.companionName} — Strategic Advisor"
                            } else {
                                "${snapshot.settings.recordsManagerName} — Operational Assistant"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (selectedTab == 0) {
                                "Ask for business strategy, pricing advice, outreach coaching, or revenue breakdowns across your recorded leads, clients, and projects. Companion never modifies your database."
                            } else {
                                "Ask for exact record lookups or verified updates:\n• \"Give me Lead 1\"\n• \"Show Client 2\"\n• \"How much has Client 1 paid?\"\n• \"Show my overdue follow-ups\"\n• \"Update Lead 3 to Interested\""
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(messages, key = { it.id }) { msg ->
                        ChatBubbleItem(
                            message = msg,
                            timeZoneId = snapshot.settings.timeZone,
                            onCopied = { onShowMessage("Message copied to clipboard.") },
                        )
                    }
                }
            }
        }

        // Pending high-risk confirmation card (Records Manager only)
        if (selectedTab == 1 && pendingAction != null) {
            PendingActionBanner(
                action = pendingAction,
                onReviewConvert = { showConvertModalForLead = it },
                onConfirmDeliver = onConfirmDeliverProject,
                onConfirmPayment = onConfirmRecordPayment,
                onCancel = onDismissPendingAction,
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // Input Composer + Voice Note Transcription
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isRecordingAudio || isTranscribingAudio) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (isRecordingAudio) {
                            Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = StatusDanger, modifier = Modifier.size(18.dp))
                            Text("Recording voice note... Tap Stop to transcribe.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Transcribing audio with Gemini...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (isRecordingAudio) {
                            isRecordingAudio = false
                            recorder.stopAndReadBytes()
                                .onSuccess { bytes ->
                                    onTranscribeAudio(bytes) { transcript ->
                                        inputText = if (inputText.isBlank()) transcript else "${inputText.trim()} $transcript"
                                    }
                                }
                                .onFailure { err ->
                                    onShowMessage(err.localizedMessage ?: "Audio capture failed.")
                                }
                        } else {
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPermission) {
                                recorder.startRecording()
                                    .onSuccess { isRecordingAudio = true }
                                    .onFailure { err -> onShowMessage("Could not start microphone: ${err.localizedMessage}") }
                            } else {
                                pendingAudioAction = "DICTATE"
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    enabled = !isTranscribingAudio,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("assistant_mic_btn"),
                ) {
                    Icon(
                        imageVector = if (isRecordingAudio) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (isRecordingAudio) "Stop & transcribe audio" else "Dictate voice note",
                        tint = if (isRecordingAudio) StatusDanger else MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            if (selectedTab == 0) {
                                when (companionGroundingMode) {
                                    GroundingMode.DATABASE_ONLY -> "Ask for strategy, pricing, or analysis..."
                                    GroundingMode.GOOGLE_SEARCH -> "Ask with live Google Search research..."
                                    GroundingMode.GOOGLE_MAPS -> "Ask about local businesses & Maps data..."
                                }
                            } else {
                                "Ask for a record or command (e.g. Give me Lead 1)..."
                            }
                        )
                    },
                    maxLines = 4,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("assistant_input_field"),
                )
                Button(
                    onClick = {
                        val toSend = inputText.trim()
                        if (toSend.isNotEmpty()) {
                            inputText = ""
                            if (selectedTab == 0) onSendCompanion(toSend) else onSendRecordsManager(toSend)
                        }
                    },
                    enabled = inputText.isNotBlank() && !isSending && !isRecordingAudio,
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("assistant_send_btn"),
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                    }
                }
            }
        }
    }

    if (showLiveVoiceDialog) {
        LiveVoiceSessionDialog(
            state = liveVoiceState,
            onEndCall = {
                onStopLiveVoice()
                showLiveVoiceDialog = false
            },
        )
    }

    // Threads Management Dialog
    if (showThreadsDialog) {
        AlertDialog(
            onDismissRequest = { showThreadsDialog = false },
            title = { Text("${activeRole.defaultTitle} Chats") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Manage conversations independently. Deleting a chat never removes any leads, clients, projects, or financial records.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (roleThreads.isEmpty()) {
                        Text("No saved conversations yet.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(roleThreads, key = { it.id }) { thread ->
                                val isCurrent = thread.id == activeThreadId
                                Surface(
                                    onClick = {
                                        onSelectThread(activeRole, thread.id)
                                        showThreadsDialog = false
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                thread.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (thread.lastMessagePreview.isNotBlank()) {
                                                Text(
                                                    thread.lastMessagePreview,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        IconButton(onClick = { threadToRename = thread }) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Rename chat", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { threadToDelete = thread }) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete chat", tint = StatusDanger, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateNewThread(activeRole, null)
                    showThreadsDialog = false
                }) {
                    Text("New Chat")
                }
            },
            dismissButton = {
                TextButton(onClick = { showThreadsDialog = false }) { Text("Close") }
            },
        )
    }

    threadToRename?.let { thread ->
        var newTitle by remember(thread.id) { mutableStateOf(thread.title) }
        AlertDialog(
            onDismissRequest = { threadToRename = null },
            title = { Text("Rename Conversation") },
            text = {
                OutlinedTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    label = { Text("Conversation Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameThread(thread.id, newTitle)
                        threadToRename = null
                    },
                    enabled = newTitle.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { threadToRename = null }) { Text("Cancel") }
            },
        )
    }

    threadToDelete?.let { thread ->
        AlertDialog(
            onDismissRequest = { threadToDelete = null },
            title = { Text("Delete Conversation?") },
            text = {
                Text("Delete \"${thread.title}\"? Only chat messages in this conversation will be deleted. All business records remain completely safe.")
            },
            confirmButton = {
                Button(onClick = {
                    onDeleteThread(activeRole, thread.id)
                    threadToDelete = null
                }) { Text("Delete Chat") }
            },
            dismissButton = {
                TextButton(onClick = { threadToDelete = null }) { Text("Cancel") }
            },
        )
    }

    showConvertModalForLead?.let { lead ->
        ConvertLeadConfirmDialog(
            lead = lead,
            defaultCountry = snapshot.settings.defaultCountry,
            defaultCurrency = snapshot.settings.currencyEnum,
            onDismiss = { showConvertModalForLead = null },
            onConfirm = { contact, country, cur, minor, arr, note ->
                onConfirmConvertLead(lead, contact, country, cur, minor, arr, note)
                showConvertModalForLead = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatBubbleItem(
    message: ChatMessage,
    timeZoneId: String,
    onCopied: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val isUser = message.senderEnum == ChatSender.USER
    val isError = message.senderEnum == ChatSender.SYSTEM_ERROR
    val citations = remember(message.text) {
        if (!isUser && !isError) GroundingCitationParser.extractCitations(message.text) else emptyList()
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 540.dp),
            shape = RoundedCornerShape(12.dp),
            color = when {
                isUser -> MaterialTheme.colorScheme.primary
                isError -> StatusDanger.copy(alpha = 0.08f)
                else -> MaterialTheme.colorScheme.surface
            },
            border = when {
                isUser -> null
                isError -> BorderStroke(1.dp, StatusDanger.copy(alpha = 0.35f))
                else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            },
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        isUser -> MaterialTheme.colorScheme.onPrimary
                        isError -> StatusDanger
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
                if (citations.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        citations.take(6).forEach { cite ->
                            AssistChip(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cite.url)))
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        if (cite.kind == "Maps") Icons.Filled.Map else Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        cite.title.take(28),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ts = message.timestampMillis.takeIf { it > 0L }
                        ?: message.createdAt?.toDate()?.time
                        ?: System.currentTimeMillis()
                    Text(
                        text = AgencyMetricsCalculator.formatDateTime(ts, timeZoneId),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    if (!isUser) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(message.text))
                                    onCopied()
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = "Copy message",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        putExtra(Intent.EXTRA_TEXT, message.text)
                                        type = "text/plain"
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(sendIntent, "Share response"))
                                    }
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Share,
                                    contentDescription = "Share message",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun LiveVoiceSessionDialog(
    state: LiveVoiceUiState,
    onEndCall: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onEndCall,
        icon = {
            Icon(
                Icons.Filled.RecordVoiceOver,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("Live Voice Advisor") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (state) {
                    is LiveVoiceUiState.Idle, is LiveVoiceUiState.Connecting -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Connecting real-time audio session...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    is LiveVoiceUiState.Active -> {
                        StatusPill("Live Audio Connected — Speak Naturally", PillTone.SUCCESS)
                        if (state.transcripts.isEmpty()) {
                            Text(
                                "Ask about your leads, client balances, follow-ups, or pricing strategy out loud.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(state.transcripts, key = { it.id }) { line ->
                                    Text(
                                        text = "${line.speaker}: ${line.text}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (line.speaker == "You") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                    is LiveVoiceUiState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusDanger,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onEndCall,
                colors = ButtonDefaults.buttonColors(containerColor = StatusDanger),
                modifier = Modifier.testTag("live_voice_end_btn"),
            ) {
                Icon(Icons.Filled.CallEnd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("End Voice Session")
            }
        },
    )
}

@Composable
private fun PendingActionBanner(
    action: PendingConfirmationAction,
    onReviewConvert: (Lead) -> Unit,
    onConfirmDeliver: (Project) -> Unit,
    onConfirmPayment: (Client, PaymentTransactionType, Long, String) -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = StatusWarning.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.5f)),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (action) {
                is PendingConfirmationAction.ConvertLead -> {
                    Text(
                        "Explicit Confirmation Required: Convert Lead #${action.lead.leadNumber} (${action.lead.businessName})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onReviewConvert(action.lead) }) {
                            Text("Enter Price & Confirm")
                        }
                        OutlinedButton(onClick = onCancel) { Text("Cancel") }
                    }
                }
                is PendingConfirmationAction.DeliverProject -> {
                    Text(
                        "Explicit Confirmation Required: Mark Project #${action.project.projectNumber} (${action.project.title}) Delivered",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onConfirmDeliver(action.project) }) {
                            Text("Confirm Delivered")
                        }
                        OutlinedButton(onClick = onCancel) { Text("Cancel") }
                    }
                }
                is PendingConfirmationAction.RecordPayment -> {
                    Text(
                        "Confirm ${action.transactionType.label} of ${AgencyCalculator.formatMoney(action.amountMinor, action.client.currencyEnum)} for Client #${action.client.clientNumber}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onConfirmPayment(action.client, action.transactionType, action.amountMinor, action.description)
                            }
                        ) {
                            Text("Confirm Payment")
                        }
                        OutlinedButton(onClick = onCancel) { Text("Cancel") }
                    }
                }
            }
        }
    }
}
