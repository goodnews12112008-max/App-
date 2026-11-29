package com.example.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AgencyAiService
import com.example.ai.AgencySnapshot
import com.example.ai.GroundingMode
import com.example.ai.PendingConfirmationAction
import com.example.ai.RecordsExecutionResult
import com.example.data.AgencyRepository
import com.example.logic.AgencyBackupCodec
import com.example.logic.AgencyCalculator
import com.example.logic.AgencyGlobalSearch
import com.example.logic.AgencyMetricsCalculator
import com.example.logic.BackupImportPreview
import com.example.logic.DuplicateCheckResult
import com.example.logic.DuplicateDetector
import com.example.logic.SearchResultItem
import com.example.model.ActivityLog
import com.example.model.AssistantRole
import com.example.model.ChatMessage
import com.example.model.ChatSender
import com.example.model.ChatThread
import com.example.model.Client
import com.example.model.ClientStatus
import com.example.model.CurrencyCode
import com.example.model.DomainHostingRecord
import com.example.model.FollowUp
import com.example.model.FollowUpTargetType
import com.example.model.Lead
import com.example.model.LeadStatus
import com.example.model.MessageCategory
import com.example.model.MessageTemplate
import com.example.model.PaymentRecord
import com.example.model.PaymentTransactionType
import com.example.model.Project
import com.example.model.ProjectStage
import com.example.model.RejectedProspect
import com.example.model.RejectionReason
import com.example.model.UserSettings
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.liveAudioConversationConfig
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DataStatus {
    data object Loading : DataStatus
    data object Ready : DataStatus
    data class Error(val message: String) : DataStatus
}

sealed interface ImageStudioUiState {
    data object Idle : ImageStudioUiState
    data object Loading : ImageStudioUiState
    data class Success(val bitmap: Bitmap, val prompt: String) : ImageStudioUiState
    data class Error(val message: String) : ImageStudioUiState
}

data class LiveTranscriptLine(
    val id: Long,
    val speaker: String, // "You" or "Companion"
    val text: String,
)

sealed interface LiveVoiceUiState {
    data object Idle : LiveVoiceUiState
    data object Connecting : LiveVoiceUiState
    data class Active(val transcripts: List<LiveTranscriptLine> = emptyList()) : LiveVoiceUiState
    data class Error(val message: String) : LiveVoiceUiState
}

data class PendingLeadDraft(
    val businessName: String,
    val mapsLink: String,
    val phoneNumber: String,
    val category: String,
    val services: String,
    val location: String,
    val notes: String,
    val followUpDateMillis: Long?,
    val duplicateResult: DuplicateCheckResult,
)

data class AgencyUiState(
    val status: DataStatus = DataStatus.Loading,
    val snapshot: AgencySnapshot = AgencySnapshot(),
    val templates: List<MessageTemplate> = emptyList(),
    val chatThreads: List<ChatThread> = emptyList(),
    val activeCompanionThreadId: String? = null,
    val activeRecordsThreadId: String? = null,
    val companionMessages: List<ChatMessage> = emptyList(),
    val recordsMessages: List<ChatMessage> = emptyList(),
    val isCompanionSending: Boolean = false,
    val isRecordsSending: Boolean = false,
    val companionGroundingMode: GroundingMode = GroundingMode.DATABASE_ONLY,
    val isTranscribingAudio: Boolean = false,
    val pendingChatAction: PendingConfirmationAction? = null,
    val pendingDuplicateLead: PendingLeadDraft? = null,
    val feedbackMessage: String? = null,
    val errorBanner: String? = null,
    val backupPreview: BackupImportPreview? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AgencyViewModel(
    private val repository: AgencyRepository,
    private val aiService: AgencyAiService,
    private val currentUserId: String,
) : ViewModel() {

    private val activeCompanionThreadId = MutableStateFlow<String?>(null)
    private val activeRecordsThreadId = MutableStateFlow<String?>(null)
    private val isCompanionSending = MutableStateFlow(false)
    private val isRecordsSending = MutableStateFlow(false)
    private val companionGroundingMode = MutableStateFlow(GroundingMode.DATABASE_ONLY)
    private val isTranscribingAudio = MutableStateFlow(false)
    private val pendingChatAction = MutableStateFlow<PendingConfirmationAction?>(null)
    private val pendingDuplicateLead = MutableStateFlow<PendingLeadDraft?>(null)
    private val feedbackMessage = MutableStateFlow<String?>(null)
    private val errorBanner = MutableStateFlow<String?>(null)
    private val backupPreview = MutableStateFlow<BackupImportPreview?>(null)

    private val _imageStudioState = MutableStateFlow<ImageStudioUiState>(ImageStudioUiState.Idle)
    val imageStudioState: StateFlow<ImageStudioUiState> = _imageStudioState.asStateFlow()

    private val _liveVoiceState = MutableStateFlow<LiveVoiceUiState>(LiveVoiceUiState.Idle)
    val liveVoiceState: StateFlow<LiveVoiceUiState> = _liveVoiceState.asStateFlow()

    @OptIn(PublicPreviewAPI::class)
    private var activeLiveSession: LiveSession? = null
    private var transcriptCounter = 0L

    private fun <T> safeFlow(flow: Flow<T>, defaultValue: T, label: String): Flow<T> =
        flow.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            errorBanner.value = "Failed loading $label: ${rootError.message ?: "Permission or network error"}"
            emit(defaultValue)
        }

    private val coreSnapshotFlow: Flow<AgencySnapshot> = combine(
        safeFlow(repository.observeSettings(currentUserId), null, "settings"),
        safeFlow(repository.observeLeads(currentUserId), emptyList(), "leads"),
        safeFlow(repository.observeClients(currentUserId), emptyList(), "clients"),
        safeFlow(repository.observeProjects(currentUserId), emptyList(), "projects"),
        safeFlow(repository.observePayments(currentUserId), emptyList(), "payments"),
    ) { settings, leads, clients, projects, payments ->
        AgencySnapshot(
            settings = settings ?: UserSettings(userId = currentUserId),
            leads = leads.sortedByDescending { it.leadNumber },
            clients = clients.sortedByDescending { it.clientNumber },
            projects = projects.sortedByDescending { it.projectNumber },
            payments = payments.sortedByDescending { it.paymentDateMillis },
        )
    }.combine(
        combine(
            safeFlow(repository.observeFollowUps(currentUserId), emptyList(), "followUps"),
            safeFlow(repository.observeDomainsHosting(currentUserId), emptyList(), "domains"),
            safeFlow(repository.observeRejectedProspects(currentUserId), emptyList(), "rejected"),
            safeFlow(repository.observeActivityLogs(currentUserId), emptyList(), "activityLogs"),
        ) { followUps, domains, rejected, logs ->
            Quad(followUps, domains, rejected, logs)
        }
    ) { base, extra ->
        base.copy(
            followUps = extra.a.sortedBy { it.scheduledDateMillis },
            domains = extra.b.sortedBy { it.domainName },
            rejected = extra.c.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L },
            activityLogs = extra.d.sortedByDescending { it.occurredAtMillis },
        )
    }

    private val companionMessagesFlow: Flow<List<ChatMessage>> =
        activeCompanionThreadId.flatMapLatest { threadId ->
            if (threadId.isNullOrBlank()) flowOf(emptyList())
            else safeFlow(repository.observeChatMessages(currentUserId, threadId), emptyList(), "companion chat")
        }

    private val recordsMessagesFlow: Flow<List<ChatMessage>> =
        activeRecordsThreadId.flatMapLatest { threadId ->
            if (threadId.isNullOrBlank()) flowOf(emptyList())
            else safeFlow(repository.observeChatMessages(currentUserId, threadId), emptyList(), "records chat")
        }

    private val chatStateFlow = combine(
        safeFlow(repository.observeMessageTemplates(currentUserId), emptyList(), "templates"),
        safeFlow(repository.observeChatThreads(currentUserId), emptyList(), "chat threads"),
        activeCompanionThreadId,
        activeRecordsThreadId,
        companionMessagesFlow,
    ) { templates, threads, compId, recId, compMsgs ->
        val sortedThreads = threads.sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
        val resolvedCompId = compId ?: sortedThreads.firstOrNull { it.roleEnum == AssistantRole.COMPANION }?.id
        val resolvedRecId = recId ?: sortedThreads.firstOrNull { it.roleEnum == AssistantRole.RECORDS_MANAGER }?.id
        if (compId == null && resolvedCompId != null) activeCompanionThreadId.value = resolvedCompId
        if (recId == null && resolvedRecId != null) activeRecordsThreadId.value = resolvedRecId
        Quintuple(templates, sortedThreads, resolvedCompId, resolvedRecId, compMsgs)
    }.combine(recordsMessagesFlow) { q, recMsgs ->
        Pair(q, recMsgs)
    }

    private val ephemeralUiFlow = combine(
        isCompanionSending,
        isRecordsSending,
        pendingChatAction,
        pendingDuplicateLead,
        feedbackMessage,
    ) { compSending, recSending, pendingAction, dupLead, feedback ->
        Quintuple(compSending, recSending, pendingAction, dupLead, feedback)
    }.combine(
        combine(errorBanner, backupPreview, companionGroundingMode, isTranscribingAudio) { err, prev, grounding, transcribing ->
            Quad(err, prev, grounding, transcribing)
        }
    ) { q, extra -> Pair(q, extra) }

    val uiState: StateFlow<AgencyUiState> = combine(
        coreSnapshotFlow,
        chatStateFlow,
        ephemeralUiFlow,
    ) { snapshot, chatsPair, ephPair ->
        val (chatQ, recMsgs) = chatsPair
        val (ephQ, extra) = ephPair
        AgencyUiState(
            status = DataStatus.Ready,
            snapshot = snapshot,
            templates = chatQ.a,
            chatThreads = chatQ.b,
            activeCompanionThreadId = chatQ.c,
            activeRecordsThreadId = chatQ.d,
            companionMessages = chatQ.e,
            recordsMessages = recMsgs,
            isCompanionSending = ephQ.a,
            isRecordsSending = ephQ.b,
            companionGroundingMode = extra.c,
            isTranscribingAudio = extra.d,
            pendingChatAction = ephQ.c,
            pendingDuplicateLead = ephQ.d,
            feedbackMessage = ephQ.e,
            errorBanner = extra.a,
            backupPreview = extra.b,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = AgencyUiState(),
    )

    init {
        viewModelScope.launch {
            val initResult = repository.ensureInitialOwnerSetup(currentUserId)
            initResult.onFailure { err ->
                errorBanner.value = "Initialization warning: ${err.localizedMessage ?: "Failed to initialize owner profile"}"
            }
        }
    }

    fun clearFeedback() { feedbackMessage.value = null }
    fun clearErrorBanner() { errorBanner.value = null }
    fun dismissDuplicatePrompt() { pendingDuplicateLead.value = null }
    fun dismissPendingChatAction() { pendingChatAction.value = null }
    fun clearBackupPreview() { backupPreview.value = null }
    fun setCompanionGroundingMode(mode: GroundingMode) { companionGroundingMode.value = mode }
    fun resetImageStudio() { _imageStudioState.value = ImageStudioUiState.Idle }

    fun submitNewLead(
        businessName: String,
        mapsLink: String,
        phoneNumber: String,
        category: String,
        services: String,
        location: String,
        notes: String,
        followUpDateMillis: Long?,
        forceDuplicateOverride: Boolean = false,
    ) {
        val snap = uiState.value.snapshot
        if (businessName.isBlank() || phoneNumber.isBlank()) {
            errorBanner.value = "Business name and phone number are required to save a lead."
            return
        }
        if (!forceDuplicateOverride) {
            val dupCheck = DuplicateDetector.checkLeadDuplicate(
                businessName = businessName,
                phoneNumber = phoneNumber,
                defaultCountry = snap.settings.defaultCountry,
                existingLeads = snap.leads,
                rejectedProspects = snap.rejected,
            )
            if (dupCheck != DuplicateCheckResult.NoDuplicate) {
                pendingDuplicateLead.value = PendingLeadDraft(
                    businessName = businessName,
                    mapsLink = mapsLink,
                    phoneNumber = phoneNumber,
                    category = category,
                    services = services,
                    location = location,
                    notes = notes,
                    followUpDateMillis = followUpDateMillis,
                    duplicateResult = dupCheck,
                )
                return
            }
        }
        viewModelScope.launch {
            repository.createLead(
                uid = currentUserId,
                businessName = businessName,
                mapsLink = mapsLink,
                phoneNumber = phoneNumber,
                defaultCountry = snap.settings.defaultCountry,
                category = category,
                services = services,
                location = location,
                notes = notes,
                followUpDateMillis = followUpDateMillis,
            ).onSuccess { lead ->
                pendingDuplicateLead.value = null
                feedbackMessage.value = "Saved Lead #${lead.leadNumber} (${lead.businessName}) as Contacted."
            }.onFailure { err ->
                errorBanner.value = "Failed to save lead: ${err.localizedMessage ?: "Unknown error"}"
            }
        }
    }

    fun updateLead(
        lead: Lead,
        newStatus: LeadStatus,
        newUpdateNote: String,
        businessName: String = lead.businessName,
        phoneNumber: String = lead.phoneNumber,
        mapsLink: String = lead.mapsLink,
        category: String = lead.category,
        services: String = lead.services,
        location: String = lead.location,
        notes: String = lead.notes,
        followUpDateMillis: Long? = lead.followUpDateMillis,
    ) {
        viewModelScope.launch {
            repository.updateLeadDetails(
                uid = currentUserId,
                lead = lead,
                defaultCountry = uiState.value.snapshot.settings.defaultCountry,
                newStatus = newStatus,
                newUpdateNote = newUpdateNote,
                businessName = businessName,
                phoneNumber = phoneNumber,
                mapsLink = mapsLink,
                category = category,
                services = services,
                location = location,
                notes = notes,
                followUpDateMillis = followUpDateMillis,
            ).onSuccess {
                feedbackMessage.value = "Lead #${lead.leadNumber} updated cleanly."
            }.onFailure { err ->
                errorBanner.value = "Failed to update Lead #${lead.leadNumber}: ${err.localizedMessage}"
            }
        }
    }

    fun setLeadArchived(lead: Lead, archived: Boolean) {
        viewModelScope.launch {
            repository.setLeadArchived(currentUserId, lead, archived)
                .onSuccess {
                    feedbackMessage.value = if (archived) {
                        "Lead #${lead.leadNumber} archived. Number #${lead.leadNumber} will never be reused."
                    } else {
                        "Lead #${lead.leadNumber} restored."
                    }
                }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun confirmConvertLeadToClient(
        lead: Lead,
        contactName: String,
        country: String,
        currency: CurrencyCode,
        agreedPriceMinor: Long,
        paymentArrangement: String,
        notes: String,
    ) {
        viewModelScope.launch {
            repository.convertLeadToClient(
                uid = currentUserId,
                lead = lead,
                contactName = contactName,
                country = country,
                currency = currency,
                agreedPriceMinor = agreedPriceMinor,
                paymentArrangement = paymentArrangement,
                notes = notes,
            ).onSuccess { client ->
                pendingChatAction.value = null
                feedbackMessage.value = "Lead #${lead.leadNumber} confirmed as Client #${client.clientNumber} (${client.businessName})."
            }.onFailure { err ->
                errorBanner.value = "Conversion failed: ${err.localizedMessage}"
            }
        }
    }

    fun createDirectClient(
        businessName: String,
        contactName: String,
        phoneNumber: String,
        country: String,
        currency: CurrencyCode,
        agreedPriceMinor: Long,
        paymentArrangement: String,
        notes: String,
    ) {
        viewModelScope.launch {
            repository.createDirectClient(
                uid = currentUserId,
                businessName = businessName,
                contactName = contactName,
                phoneNumber = phoneNumber,
                country = country,
                currency = currency,
                agreedPriceMinor = agreedPriceMinor,
                paymentArrangement = paymentArrangement,
                notes = notes,
            ).onSuccess { client ->
                feedbackMessage.value = "Created Client #${client.clientNumber} (${client.businessName})."
            }.onFailure { err ->
                errorBanner.value = "Failed to create client: ${err.localizedMessage}"
            }
        }
    }

    fun updateClient(
        existingClient: Client,
        businessName: String,
        contactName: String,
        phoneNumber: String,
        country: String,
        currency: CurrencyCode,
        agreedPriceMinor: Long,
        paymentArrangement: String,
        status: ClientStatus,
        notes: String,
        priceChangeReason: String,
    ) {
        viewModelScope.launch {
            repository.updateClient(
                uid = currentUserId,
                existingClient = existingClient,
                businessName = businessName,
                contactName = contactName,
                phoneNumber = phoneNumber,
                country = country,
                currency = currency,
                agreedPriceMinor = agreedPriceMinor,
                paymentArrangement = paymentArrangement,
                status = status,
                notes = notes,
                priceChangeReason = priceChangeReason,
            ).onSuccess {
                feedbackMessage.value = "Client #${existingClient.clientNumber} updated."
            }.onFailure { err ->
                errorBanner.value = "Update failed: ${err.localizedMessage}"
            }
        }
    }

    fun setClientArchived(client: Client, archived: Boolean) {
        viewModelScope.launch {
            repository.setClientArchived(currentUserId, client, archived)
                .onSuccess {
                    feedbackMessage.value = if (archived) "Client #${client.clientNumber} archived." else "Client #${client.clientNumber} restored."
                }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun createProject(
        client: Client,
        title: String,
        requirements: String,
        agreedPriceMinor: Long,
        startDateMillis: Long?,
        targetCompletionDateMillis: Long?,
        websiteUrl: String,
        developmentNotes: String,
    ) {
        viewModelScope.launch {
            repository.createProject(
                uid = currentUserId,
                client = client,
                title = title,
                requirements = requirements,
                agreedPriceMinor = agreedPriceMinor,
                startDateMillis = startDateMillis,
                targetCompletionDateMillis = targetCompletionDateMillis,
                websiteUrl = websiteUrl,
                developmentNotes = developmentNotes,
            ).onSuccess { proj ->
                feedbackMessage.value = "Created Project #${proj.projectNumber} (${proj.title})."
            }.onFailure { err ->
                errorBanner.value = "Project creation failed: ${err.localizedMessage}"
            }
        }
    }

    fun updateProject(
        project: Project,
        title: String,
        requirements: String,
        agreedPriceMinor: Long,
        stage: ProjectStage,
        websiteUrl: String,
        developmentNotes: String,
        revisionHistory: String,
        deliveryNotes: String,
        confirmedDelivery: Boolean,
    ) {
        viewModelScope.launch {
            repository.updateProject(
                uid = currentUserId,
                project = project,
                title = title,
                requirements = requirements,
                agreedPriceMinor = agreedPriceMinor,
                stage = stage,
                websiteUrl = websiteUrl,
                developmentNotes = developmentNotes,
                revisionHistory = revisionHistory,
                deliveryNotes = deliveryNotes,
                confirmedDelivery = confirmedDelivery,
            ).onSuccess {
                pendingChatAction.value = null
                feedbackMessage.value = "Project #${project.projectNumber} saved (${stage.label})."
            }.onFailure { err ->
                errorBanner.value = err.localizedMessage ?: "Failed to update project."
            }
        }
    }

    fun recordPayment(
        client: Client,
        project: Project?,
        transactionType: PaymentTransactionType,
        amountMinor: Long,
        paymentDateMillis: Long,
        description: String,
    ) {
        viewModelScope.launch {
            repository.recordPayment(
                uid = currentUserId,
                client = client,
                project = project,
                transactionType = transactionType,
                amountMinor = amountMinor,
                paymentDateMillis = paymentDateMillis,
                description = description,
                confirmed = true,
            ).onSuccess {
                pendingChatAction.value = null
                feedbackMessage.value = "Recorded ${transactionType.label} of ${AgencyCalculator.formatMoney(amountMinor, client.currencyEnum)} for Client #${client.clientNumber}."
            }.onFailure { err ->
                errorBanner.value = "Payment failed: ${err.localizedMessage}"
            }
        }
    }

    fun reversePayment(payment: PaymentRecord, reason: String) {
        viewModelScope.launch {
            repository.reversePayment(currentUserId, payment, reason)
                .onSuccess { feedbackMessage.value = "Transaction reversed and recorded in audit trail." }
                .onFailure { err -> errorBanner.value = "Reversal failed: ${err.localizedMessage}" }
        }
    }

    fun createFollowUp(
        targetType: FollowUpTargetType,
        targetId: String,
        targetNumber: Long,
        targetName: String,
        scheduledDateMillis: Long,
        purpose: String,
        notes: String,
    ) {
        viewModelScope.launch {
            repository.createFollowUp(
                uid = currentUserId,
                targetType = targetType,
                targetId = targetId,
                targetNumber = targetNumber,
                targetName = targetName,
                scheduledDateMillis = scheduledDateMillis,
                purpose = purpose,
                notes = notes,
            ).onSuccess { feedbackMessage.value = "Follow-up scheduled for $targetName." }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun setFollowUpCompleted(followUp: FollowUp, completed: Boolean) {
        viewModelScope.launch {
            repository.setFollowUpCompleted(currentUserId, followUp, completed)
                .onSuccess {
                    feedbackMessage.value = if (completed) "Follow-up marked completed." else "Follow-up reopened."
                }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun saveMessageTemplate(existingId: String?, category: MessageCategory, title: String, body: String) {
        viewModelScope.launch {
            repository.saveMessageTemplate(currentUserId, existingId, category, title, body)
                .onSuccess { feedbackMessage.value = "Message template saved with exact wording." }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun deleteMessageTemplate(templateId: String) {
        viewModelScope.launch {
            repository.deleteMessageTemplate(currentUserId, templateId)
                .onSuccess { feedbackMessage.value = "Template deleted." }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun addRejectedProspect(
        businessName: String,
        phoneNumber: String,
        mapsLink: String,
        reason: RejectionReason,
        notes: String,
        originalLead: Lead? = null,
    ) {
        viewModelScope.launch {
            repository.addRejectedProspect(
                uid = currentUserId,
                businessName = businessName,
                phoneNumber = phoneNumber,
                mapsLink = mapsLink,
                reason = reason,
                notes = notes,
                defaultCountry = uiState.value.snapshot.settings.defaultCountry,
                originalLead = originalLead,
            ).onSuccess {
                feedbackMessage.value = "Recorded '$businessName' in Rejected Prospects."
            }.onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun saveDomainHosting(
        existingId: String?,
        client: Client?,
        domainName: String,
        domainProvider: String,
        domainRenewalDateMillis: Long?,
        hostingProvider: String,
        hostingExpiryDateMillis: Long?,
        hostingCostMinor: Long,
        hostingCurrency: CurrencyCode,
        managementArrangement: String,
        notes: String,
    ) {
        viewModelScope.launch {
            repository.saveDomainHostingRecord(
                uid = currentUserId,
                existingId = existingId,
                client = client,
                domainName = domainName,
                domainProvider = domainProvider,
                domainRenewalDateMillis = domainRenewalDateMillis,
                hostingProvider = hostingProvider,
                hostingExpiryDateMillis = hostingExpiryDateMillis,
                hostingCostMinor = hostingCostMinor,
                hostingCurrency = hostingCurrency,
                managementArrangement = managementArrangement,
                notes = notes,
            ).onSuccess {
                feedbackMessage.value = "Saved domain & hosting record for $domainName."
            }.onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun updateSettings(settings: UserSettings) {
        viewModelScope.launch {
            repository.updateSettings(currentUserId, settings)
                .onSuccess { feedbackMessage.value = "Settings saved." }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun selectChatThread(role: AssistantRole, threadId: String) {
        when (role) {
            AssistantRole.COMPANION -> activeCompanionThreadId.value = threadId
            AssistantRole.RECORDS_MANAGER -> activeRecordsThreadId.value = threadId
        }
    }

    fun createNewChatThread(role: AssistantRole, title: String? = null) {
        viewModelScope.launch {
            val count = uiState.value.chatThreads.count { it.roleEnum == role } + 1
            val finalTitle = title?.takeIf { it.isNotBlank() } ?: "${role.defaultTitle} #$count"
            repository.createChatThread(currentUserId, role, finalTitle)
                .onSuccess { thread ->
                    selectChatThread(role, thread.id)
                }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun renameChatThread(threadId: String, newTitle: String) {
        viewModelScope.launch {
            repository.renameChatThread(currentUserId, threadId, newTitle)
                .onSuccess { feedbackMessage.value = "Conversation renamed." }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun deleteChatThread(role: AssistantRole, threadId: String) {
        viewModelScope.launch {
            repository.deleteChatThread(currentUserId, threadId)
                .onSuccess {
                    if (role == AssistantRole.COMPANION && activeCompanionThreadId.value == threadId) {
                        activeCompanionThreadId.value = null
                    }
                    if (role == AssistantRole.RECORDS_MANAGER && activeRecordsThreadId.value == threadId) {
                        activeRecordsThreadId.value = null
                    }
                    feedbackMessage.value = "Conversation deleted. All business records remain intact."
                }
                .onFailure { err -> errorBanner.value = err.localizedMessage }
        }
    }

    fun sendCompanionMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || isCompanionSending.value) return
        viewModelScope.launch {
            isCompanionSending.value = true
            try {
                val threadId = activeCompanionThreadId.value ?: run {
                    val created = repository.createChatThread(
                        currentUserId,
                        AssistantRole.COMPANION,
                        clean.take(36),
                    ).getOrElse { err ->
                        errorBanner.value = "Could not start conversation: ${err.localizedMessage}"
                        return@launch
                    }
                    activeCompanionThreadId.value = created.id
                    created.id
                }
                repository.appendChatMessage(currentUserId, threadId, AssistantRole.COMPANION, ChatSender.USER, clean)
                    .onFailure { err ->
                        errorBanner.value = "Failed to save message: ${err.localizedMessage}"
                        return@launch
                    }

                val snap = uiState.value.snapshot
                val history = uiState.value.companionMessages
                val grounding = companionGroundingMode.value
                val aiResult = aiService.askCompanion(clean, history, snap, grounding)
                aiResult.onSuccess { reply ->
                    repository.appendChatMessage(currentUserId, threadId, AssistantRole.COMPANION, ChatSender.ASSISTANT, reply)
                }.onFailure { err ->
                    val errMsg = "AI Companion unavailable (${err.localizedMessage ?: "network or quota error"}). Core database and Records Manager continue operating normally."
                    repository.appendChatMessage(currentUserId, threadId, AssistantRole.COMPANION, ChatSender.SYSTEM_ERROR, errMsg)
                }
            } finally {
                isCompanionSending.value = false
            }
        }
    }

    fun transcribeVoiceNote(
        audioBytes: ByteArray,
        instruction: String = "Transcribe this voice recording verbatim and cleanly with proper punctuation. Output only the transcript text.",
        onTranscribed: (String) -> Unit,
    ) {
        if (isTranscribingAudio.value) return
        viewModelScope.launch {
            isTranscribingAudio.value = true
            try {
                aiService.transcribeAudio(audioBytes = audioBytes, instruction = instruction)
                    .onSuccess { transcript ->
                        onTranscribed(transcript)
                        feedbackMessage.value = "Voice note transcribed."
                    }
                    .onFailure { err ->
                        errorBanner.value = "Audio transcription failed: ${err.localizedMessage ?: "Unknown error"}"
                    }
            } finally {
                isTranscribingAudio.value = false
            }
        }
    }

    fun generateBrandImage(prompt: String, aspectRatio: AspectRatio = AspectRatio.LANDSCAPE_16x9) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _imageStudioState.value = ImageStudioUiState.Loading
            aiService.generateConceptImage(clean, aspectRatio)
                .onSuccess { bmp ->
                    _imageStudioState.value = ImageStudioUiState.Success(bmp, clean)
                }
                .onFailure { err ->
                    _imageStudioState.value = ImageStudioUiState.Error(
                        err.localizedMessage ?: "Image generation failed."
                    )
                }
        }
    }

    fun editBrandImage(inputBitmap: Bitmap, instruction: String, aspectRatio: AspectRatio = AspectRatio.LANDSCAPE_16x9) {
        val clean = instruction.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _imageStudioState.value = ImageStudioUiState.Loading
            aiService.editConceptImage(inputBitmap, clean, aspectRatio)
                .onSuccess { bmp ->
                    _imageStudioState.value = ImageStudioUiState.Success(bmp, clean)
                }
                .onFailure { err ->
                    _imageStudioState.value = ImageStudioUiState.Error(
                        err.localizedMessage ?: "Image editing failed."
                    )
                }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    fun startLiveVoiceConversation() {
        val currentState = _liveVoiceState.value
        if (currentState is LiveVoiceUiState.Connecting || currentState is LiveVoiceUiState.Active) return
        viewModelScope.launch {
            _liveVoiceState.value = LiveVoiceUiState.Connecting
            try {
                val liveModel = aiService.createLiveVoiceModel(uiState.value.snapshot)
                val session = liveModel.connect()
                activeLiveSession = session
                _liveVoiceState.value = LiveVoiceUiState.Active(emptyList())

                session.startAudioConversation(
                    liveAudioConversationConfig {
                        enableInterruptions = true
                        transcriptHandler = { input, output ->
                            val updates = mutableListOf<LiveTranscriptLine>()
                            input?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { txt ->
                                updates += LiveTranscriptLine(++transcriptCounter, "You", txt)
                            }
                            output?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { txt ->
                                updates += LiveTranscriptLine(++transcriptCounter, "Companion", txt)
                            }
                            if (updates.isNotEmpty()) {
                                val existing = (_liveVoiceState.value as? LiveVoiceUiState.Active)?.transcripts.orEmpty()
                                _liveVoiceState.value = LiveVoiceUiState.Active((existing + updates).takeLast(40))
                            }
                        }
                        goAwayHandler = {
                            stopLiveVoiceConversation()
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("AgencyViewModel", "Live voice conversation failed", e)
                stopLiveVoiceInternal()
                _liveVoiceState.value = LiveVoiceUiState.Error(
                    e.localizedMessage ?: "Live voice session failed to connect."
                )
            }
        }
    }

    fun stopLiveVoiceConversation() {
        viewModelScope.launch {
            stopLiveVoiceInternal()
            _liveVoiceState.value = LiveVoiceUiState.Idle
        }
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun stopLiveVoiceInternal() {
        val session = activeLiveSession
        activeLiveSession = null
        if (session != null) {
            runCatching { session.stopAudioConversation() }
            runCatching { session.close() }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    override fun onCleared() {
        val session = activeLiveSession
        activeLiveSession = null
        if (session != null) {
            runCatching { session.stopAudioConversation() }
        }
        super.onCleared()
    }

    fun sendRecordsManagerMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || isRecordsSending.value) return
        viewModelScope.launch {
            isRecordsSending.value = true
            try {
                val threadId = activeRecordsThreadId.value ?: run {
                    val created = repository.createChatThread(
                        currentUserId,
                        AssistantRole.RECORDS_MANAGER,
                        clean.take(36),
                    ).getOrElse { err ->
                        errorBanner.value = "Could not start conversation: ${err.localizedMessage}"
                        return@launch
                    }
                    activeRecordsThreadId.value = created.id
                    created.id
                }
                repository.appendChatMessage(currentUserId, threadId, AssistantRole.RECORDS_MANAGER, ChatSender.USER, clean)
                    .onFailure { err ->
                        errorBanner.value = "Failed to save message: ${err.localizedMessage}"
                        return@launch
                    }

                val snap = uiState.value.snapshot
                val result = aiService.processRecordsQueryWithAi(clean, snap)
                result.onSuccess { exec ->
                    when (exec) {
                        is RecordsExecutionResult.Reply -> {
                            pendingChatAction.value = exec.pendingAction
                            repository.appendChatMessage(currentUserId, threadId, AssistantRole.RECORDS_MANAGER, ChatSender.ASSISTANT, exec.text)
                        }
                        is RecordsExecutionResult.UpdateLeadStatusRequest -> {
                            val prevLabel = exec.lead.statusEnum.label
                            repository.updateLeadDetails(
                                uid = currentUserId,
                                lead = exec.lead,
                                defaultCountry = snap.settings.defaultCountry,
                                newStatus = exec.newStatus,
                                newUpdateNote = exec.note,
                            ).onSuccess {
                                val confirmMsg = "Confirmed: Lead #${exec.lead.leadNumber} (${exec.lead.businessName}) status updated from $prevLabel to ${exec.newStatus.label}."
                                repository.appendChatMessage(currentUserId, threadId, AssistantRole.RECORDS_MANAGER, ChatSender.ASSISTANT, confirmMsg)
                            }.onFailure { err ->
                                val failMsg = "Update failed for Lead #${exec.lead.leadNumber}: ${err.localizedMessage ?: "Database write rejected."}. The record was NOT changed."
                                repository.appendChatMessage(currentUserId, threadId, AssistantRole.RECORDS_MANAGER, ChatSender.SYSTEM_ERROR, failMsg)
                            }
                        }
                    }
                }.onFailure { err ->
                    val errMsg = "Records Manager could not parse request (${err.localizedMessage ?: "AI unavailable"}). Try exact commands like 'Give me Lead 1', 'Show Client 2', 'How much has Client 1 paid?', 'Show my overdue follow-ups', or 'Update Lead 3 to Interested'."
                    repository.appendChatMessage(currentUserId, threadId, AssistantRole.RECORDS_MANAGER, ChatSender.SYSTEM_ERROR, errMsg)
                }
            } finally {
                isRecordsSending.value = false
            }
        }
    }

    fun searchGlobal(query: String): List<SearchResultItem> {
        val s = uiState.value.snapshot
        return AgencyGlobalSearch.search(
            query = query,
            leads = s.leads,
            clients = s.clients,
            projects = s.projects,
            domains = s.domains,
            rejected = s.rejected,
        )
    }

    fun buildBackupJson(): String {
        val s = uiState.value.snapshot
        return AgencyBackupCodec.exportJson(
            leads = s.leads,
            clients = s.clients,
            projects = s.projects,
            payments = s.payments,
            followUps = s.followUps,
            templates = uiState.value.templates,
            rejected = s.rejected,
            domains = s.domains,
            activityLogs = s.activityLogs,
        )
    }

    fun buildCsvExport(): String {
        val s = uiState.value.snapshot
        return AgencyBackupCodec.exportCsv(
            leads = s.leads,
            clients = s.clients,
            projects = s.projects,
            payments = s.payments,
        )
    }

    fun previewBackupJson(jsonString: String) {
        val s = uiState.value.snapshot
        backupPreview.value = AgencyBackupCodec.previewImport(
            jsonString = jsonString,
            existingLeads = s.leads,
            existingClients = s.clients,
            existingProjects = s.projects,
            defaultCountry = s.settings.defaultCountry,
        )
    }

    fun confirmBackupImport() {
        val preview = backupPreview.value ?: return
        viewModelScope.launch {
            repository.applyBackupImport(currentUserId, preview)
                .onSuccess { msg ->
                    backupPreview.value = null
                    feedbackMessage.value = msg
                }
                .onFailure { err ->
                    errorBanner.value = "Backup restore failed: ${err.localizedMessage}"
                }
        }
    }

    fun purgeTestData() {
        viewModelScope.launch {
            repository.purgeTestData(currentUserId)
                .onSuccess { count ->
                    feedbackMessage.value = if (count > 0) "Removed $count test records cleanly." else "No test records found."
                }
                .onFailure { err -> errorBanner.value = "Failed to remove test records: ${err.localizedMessage}" }
        }
    }

    fun seedSampleTestData() {
        viewModelScope.launch {
            val country = uiState.value.snapshot.settings.defaultCountry
            val lead1Res = repository.createLead(
                uid = currentUserId,
                businessName = "[TEST] Meridian Bakery",
                mapsLink = "https://maps.google.com/?q=meridian",
                phoneNumber = "+234 803 555 0101",
                defaultCountry = country,
                category = "Bakery",
                services = "Business Website",
                location = "Lagos",
                notes = "Sample test lead for verification.",
                followUpDateMillis = System.currentTimeMillis() - 86_400_000L,
                testData = true,
            )
            lead1Res.onSuccess { lead ->
                repository.createFollowUp(
                    uid = currentUserId,
                    targetType = FollowUpTargetType.LEAD,
                    targetId = lead.id,
                    targetNumber = lead.leadNumber,
                    targetName = lead.businessName,
                    scheduledDateMillis = System.currentTimeMillis() - 86_400_000L,
                    purpose = "[TEST] Follow up on proposal",
                    notes = "Sample overdue follow-up",
                    testData = true,
                )
            }
            feedbackMessage.value = "Added labeled [TEST] sample records. You can purge them anytime in Backup & Data."
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
private data class Quintuple<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
