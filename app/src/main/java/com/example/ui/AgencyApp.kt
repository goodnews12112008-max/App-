package com.example.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.AgencyAiService
import com.example.ai.GroundingMode
import com.example.ai.PendingConfirmationAction
import com.example.data.AgencyRepository
import com.example.logic.SearchResultItem
import com.example.model.FollowUpTargetType
import com.example.model.ProjectStage
import com.example.model.ThemeMode
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.DuplicateLeadDialog
import com.example.ui.components.GlobalSearchDialog
import com.example.ui.screens.ActivityLogScreen
import com.example.ui.screens.AssistantsScreen
import com.example.ui.screens.BackupRestoreScreen
import com.example.ui.screens.ClientDetailScreen
import com.example.ui.screens.CreativeStudioScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DomainsHostingScreen
import com.example.ui.screens.FinanceScreen
import com.example.ui.screens.FollowUpsScreen
import com.example.ui.screens.LeadDetailScreen
import com.example.ui.screens.MessageLibraryScreen
import com.example.ui.screens.PipelineScreen
import com.example.ui.screens.ProjectDetailScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WorkspaceHubScreen
import com.example.ui.screens.WorkspaceRoute
import com.example.ui.theme.AgencyManagerTheme
import com.example.ui.theme.StatusDanger
import com.google.firebase.Firebase
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

enum class TopTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Filled.Dashboard),
    PIPELINE("Pipeline", Icons.Filled.Leaderboard),
    FINANCE("Finance", Icons.Filled.AccountBalanceWallet),
    ASSISTANTS("Assistants", Icons.Filled.AutoAwesome),
    WORKSPACE("Workspace", Icons.Filled.GridView),
}

sealed interface DetailDestination {
    data class LeadDetail(val leadId: String) : DetailDestination
    data class ClientDetail(val clientId: String) : DetailDestination
    data class ProjectDetail(val projectId: String) : DetailDestination
}

@Composable
fun AgencyRootApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { Firebase.auth }
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AgencyManagerTheme(themeMode = ThemeMode.SYSTEM) {
            AuthScreen(
                onAuthSuccess = {
                    currentUser = auth.currentUser
                }
            )
        }
    } else {
        key(user.uid) {
            val repository = remember(context) { AgencyRepository(context.applicationContext) }
            val aiService = remember { AgencyAiService() }
            val viewModel: AgencyViewModel = viewModel(
                key = user.uid,
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T =
                        AgencyViewModel(
                            repository = repository,
                            aiService = aiService,
                            currentUserId = user.uid,
                        ) as T
                }
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val imageStudioState by viewModel.imageStudioState.collectAsStateWithLifecycle()
            val liveVoiceState by viewModel.liveVoiceState.collectAsStateWithLifecycle()
            val credentialManager = remember(context) { CredentialManager.create(context) }

            AgencyManagerTheme(themeMode = uiState.snapshot.settings.themeEnum) {
                AgencyMainShell(
                    uiState = uiState,
                    imageStudioState = imageStudioState,
                    liveVoiceState = liveVoiceState,
                    userEmail = user.email.orEmpty(),
                    userDisplayName = user.displayName.orEmpty(),
                    onSignOut = {
                        signOutUser(
                            credentialManager = credentialManager,
                            scope = scope,
                            onSignOutComplete = { currentUser = null },
                        )
                    },
                    onClearFeedback = viewModel::clearFeedback,
                    onClearErrorBanner = viewModel::clearErrorBanner,
                    onShowFeedback = { /* handled via snackbar below or local host */ },
                    onCreateLead = { bName, maps, phone, cat, srv, loc, notes, fUp ->
                        viewModel.submitNewLead(bName, maps, phone, cat, srv, loc, notes, fUp, forceDuplicateOverride = false)
                    },
                    onForceCreateDuplicateLead = { draft ->
                        viewModel.submitNewLead(
                            businessName = draft.businessName,
                            mapsLink = draft.mapsLink,
                            phoneNumber = draft.phoneNumber,
                            category = draft.category,
                            services = draft.services,
                            location = draft.location,
                            notes = draft.notes,
                            followUpDateMillis = draft.followUpDateMillis,
                            forceDuplicateOverride = true,
                        )
                    },
                    onDismissDuplicate = viewModel::dismissDuplicatePrompt,
                    onUpdateLead = { lead, status, note, bName, phone, maps, cat, srv, loc, notes ->
                        viewModel.updateLead(lead, status, note, bName, phone, maps, cat, srv, loc, notes)
                    },
                    onToggleLeadArchive = viewModel::setLeadArchived,
                    onConfirmConvertLead = viewModel::confirmConvertLeadToClient,
                    onCreateDirectClient = viewModel::createDirectClient,
                    onUpdateClient = viewModel::updateClient,
                    onToggleClientArchive = viewModel::setClientArchived,
                    onCreateProject = viewModel::createProject,
                    onUpdateProject = viewModel::updateProject,
                    onRecordPayment = viewModel::recordPayment,
                    onReversePayment = viewModel::reversePayment,
                    onCreateFollowUp = viewModel::createFollowUp,
                    onToggleFollowUp = viewModel::setFollowUpCompleted,
                    onSaveTemplate = viewModel::saveMessageTemplate,
                    onDeleteTemplate = viewModel::deleteMessageTemplate,
                    onAddRejected = viewModel::addRejectedProspect,
                    onSaveDomain = viewModel::saveDomainHosting,
                    onSaveSettings = viewModel::updateSettings,
                    onSelectChatThread = viewModel::selectChatThread,
                    onCreateNewChatThread = viewModel::createNewChatThread,
                    onRenameChatThread = viewModel::renameChatThread,
                    onDeleteChatThread = viewModel::deleteChatThread,
                    onSendCompanion = viewModel::sendCompanionMessage,
                    onSendRecordsManager = viewModel::sendRecordsManagerMessage,
                    onDismissPendingChatAction = viewModel::dismissPendingChatAction,
                    onSearchGlobal = viewModel::searchGlobal,
                    onBuildJson = viewModel::buildBackupJson,
                    onBuildCsv = viewModel::buildCsvExport,
                    onPreviewBackupJson = viewModel::previewBackupJson,
                    onConfirmBackupImport = viewModel::confirmBackupImport,
                    onDismissBackupPreview = viewModel::clearBackupPreview,
                    onSeedTestData = viewModel::seedSampleTestData,
                    onPurgeTestData = viewModel::purgeTestData,
                    onSelectGroundingMode = viewModel::setCompanionGroundingMode,
                    onTranscribeAudio = viewModel::transcribeVoiceNote,
                    onStartLiveVoice = viewModel::startLiveVoiceConversation,
                    onStopLiveVoice = viewModel::stopLiveVoiceConversation,
                    onGenerateBrandImage = viewModel::generateBrandImage,
                    onEditBrandImage = viewModel::editBrandImage,
                    onResetImageStudio = viewModel::resetImageStudio,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgencyMainShell(
    uiState: AgencyUiState,
    userEmail: String,
    userDisplayName: String,
    imageStudioState: ImageStudioUiState = ImageStudioUiState.Idle,
    liveVoiceState: LiveVoiceUiState = LiveVoiceUiState.Idle,
    onSignOut: () -> Unit,
    onClearFeedback: () -> Unit,
    onClearErrorBanner: () -> Unit,
    onShowFeedback: (String) -> Unit = {},
    onCreateLead: (String, String, String, String, String, String, String, Long?) -> Unit,
    onForceCreateDuplicateLead: (PendingLeadDraft) -> Unit,
    onDismissDuplicate: () -> Unit,
    onUpdateLead: (com.example.model.Lead, com.example.model.LeadStatus, String, String, String, String, String, String, String, String) -> Unit,
    onToggleLeadArchive: (com.example.model.Lead, Boolean) -> Unit,
    onConfirmConvertLead: (com.example.model.Lead, String, String, com.example.model.CurrencyCode, Long, String, String) -> Unit,
    onCreateDirectClient: (String, String, String, String, com.example.model.CurrencyCode, Long, String, String) -> Unit,
    onUpdateClient: (com.example.model.Client, String, String, String, String, com.example.model.CurrencyCode, Long, String, com.example.model.ClientStatus, String, String) -> Unit,
    onToggleClientArchive: (com.example.model.Client, Boolean) -> Unit,
    onCreateProject: (com.example.model.Client, String, String, Long, Long?, Long?, String, String) -> Unit,
    onUpdateProject: (com.example.model.Project, String, String, Long, ProjectStage, String, String, String, String, Boolean) -> Unit,
    onRecordPayment: (com.example.model.Client, com.example.model.Project?, com.example.model.PaymentTransactionType, Long, Long, String) -> Unit,
    onReversePayment: (com.example.model.PaymentRecord, String) -> Unit,
    onCreateFollowUp: (FollowUpTargetType, String, Long, String, Long, String, String) -> Unit,
    onToggleFollowUp: (com.example.model.FollowUp, Boolean) -> Unit,
    onSaveTemplate: (String?, com.example.model.MessageCategory, String, String) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onAddRejected: (String, String, String, com.example.model.RejectionReason, String, com.example.model.Lead?) -> Unit,
    onSaveDomain: (String?, com.example.model.Client?, String, String, Long?, String, Long?, Long, com.example.model.CurrencyCode, String, String) -> Unit,
    onSaveSettings: (com.example.model.UserSettings) -> Unit,
    onSelectChatThread: (com.example.model.AssistantRole, String) -> Unit,
    onCreateNewChatThread: (com.example.model.AssistantRole, String?) -> Unit,
    onRenameChatThread: (String, String) -> Unit,
    onDeleteChatThread: (com.example.model.AssistantRole, String) -> Unit,
    onSendCompanion: (String) -> Unit,
    onSendRecordsManager: (String) -> Unit,
    onDismissPendingChatAction: () -> Unit,
    onSearchGlobal: (String) -> List<SearchResultItem>,
    onBuildJson: () -> String,
    onBuildCsv: () -> String,
    onPreviewBackupJson: (String) -> Unit,
    onConfirmBackupImport: () -> Unit,
    onDismissBackupPreview: () -> Unit,
    onSeedTestData: () -> Unit,
    onPurgeTestData: () -> Unit,
    onSelectGroundingMode: (GroundingMode) -> Unit = {},
    onTranscribeAudio: (ByteArray, String, (String) -> Unit) -> Unit = { _, _, _ -> },
    onStartLiveVoice: () -> Unit = {},
    onStopLiveVoice: () -> Unit = {},
    onGenerateBrandImage: (String, AspectRatio) -> Unit = { _, _ -> },
    onEditBrandImage: (Bitmap, String, AspectRatio) -> Unit = { _, _, _ -> },
    onResetImageStudio: () -> Unit = {},
) {
    var activeTab by remember { mutableStateOf(TopTab.DASHBOARD) }
    var pipelineInitialTab by remember { mutableIntStateOf(0) }
    var pipelineTabNonce by remember { mutableIntStateOf(0) }
    var showExternalAddLeadDialog by remember { mutableStateOf(false) }
    var workspaceRoute by remember { mutableStateOf(WorkspaceRoute.HUB) }
    var creativeStudioSeedPrompt by remember { mutableStateOf("") }
    var detailDestination by remember { mutableStateOf<DetailDestination?>(null) }
    var showGlobalSearch by remember { mutableStateOf(false) }
    var localToastMessage by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()

    fun openPipelineTab(tabIndex: Int) {
        pipelineInitialTab = tabIndex
        pipelineTabNonce++
        activeTab = TopTab.PIPELINE
    }

    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            onClearFeedback()
        }
    }
    LaunchedEffect(localToastMessage) {
        localToastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            localToastMessage = null
        }
    }

    val snapshot = uiState.snapshot

    // Detail screens take full view with BackHandler
    when (val detail = detailDestination) {
        is DetailDestination.LeadDetail -> {
            val lead = snapshot.leads.firstOrNull { it.id == detail.leadId }
            if (lead == null) {
                detailDestination = null
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    LeadDetailScreen(
                        lead = lead,
                        snapshot = snapshot,
                        isTranscribingAudio = uiState.isTranscribingAudio,
                        onTranscribeCallNote = { bytes, onTranscribed ->
                            onTranscribeAudio(
                                bytes,
                                "Transcribe this sales call summary concisely with key customer takeaways and next steps.",
                                onTranscribed,
                            )
                        },
                        onShowMessage = { localToastMessage = it },
                        onBack = { detailDestination = null },
                        onUpdateLead = { st, note, bName, phone, maps, cat, srv, loc, notes ->
                            onUpdateLead(lead, st, note, bName, phone, maps, cat, srv, loc, notes)
                        },
                        onToggleArchive = { archived -> onToggleLeadArchive(lead, archived) },
                        onConfirmConvert = { contact, country, cur, minor, arr, notes ->
                            onConfirmConvertLead(lead, contact, country, cur, minor, arr, notes)
                        },
                        onMoveToRejected = { reason, notes ->
                            onAddRejected(lead.businessName, lead.phoneNumber, lead.mapsLink, reason, notes, lead)
                        },
                        onScheduleFollowUp = { dateMs, purpose, notes ->
                            onCreateFollowUp(FollowUpTargetType.LEAD, lead.id, lead.leadNumber, lead.businessName, dateMs, purpose, notes)
                        },
                        onOpenClientById = { cId ->
                            detailDestination = DetailDestination.ClientDetail(cId)
                        },
                    )
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding(),
                    )
                }
                return
            }
        }
        is DetailDestination.ClientDetail -> {
            val client = snapshot.clients.firstOrNull { it.id == detail.clientId }
            if (client == null) {
                detailDestination = null
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    ClientDetailScreen(
                        client = client,
                        snapshot = snapshot,
                        onBack = { detailDestination = null },
                        onUpdateClient = { bName, cName, phone, country, cur, minor, arr, st, notes, reason ->
                            onUpdateClient(client, bName, cName, phone, country, cur, minor, arr, st, notes, reason)
                        },
                        onToggleArchive = { archived -> onToggleClientArchive(client, archived) },
                        onOpenProject = { p -> detailDestination = DetailDestination.ProjectDetail(p.id) },
                        onScheduleFollowUp = { dateMs, purpose, notes ->
                            onCreateFollowUp(FollowUpTargetType.CLIENT, client.id, client.clientNumber, client.businessName, dateMs, purpose, notes)
                        },
                    )
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding(),
                    )
                }
                return
            }
        }
        is DetailDestination.ProjectDetail -> {
            val project = snapshot.projects.firstOrNull { it.id == detail.projectId }
            if (project == null) {
                detailDestination = null
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    ProjectDetailScreen(
                        project = project,
                        snapshot = snapshot,
                        onOpenCreativeStudio = { seedPrompt ->
                            creativeStudioSeedPrompt = seedPrompt
                            detailDestination = null
                            activeTab = TopTab.WORKSPACE
                            workspaceRoute = WorkspaceRoute.CREATIVE_STUDIO
                        },
                        onBack = { detailDestination = null },
                        onUpdateProject = { title, req, minor, stage, url, dev, rev, deliv, confirmedDel ->
                            onUpdateProject(project, title, req, minor, stage, url, dev, rev, deliv, confirmedDel)
                        },
                    )
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding(),
                    )
                }
                return
            }
        }
        null -> Unit
    }

    // Workspace secondary routes take full view with BackHandler
    if (activeTab == TopTab.WORKSPACE && workspaceRoute != WorkspaceRoute.HUB) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (workspaceRoute) {
                WorkspaceRoute.CREATIVE_STUDIO -> CreativeStudioScreen(
                    initialPrompt = creativeStudioSeedPrompt,
                    imageState = imageStudioState,
                    onGenerateImage = onGenerateBrandImage,
                    onEditImage = onEditBrandImage,
                    onReset = onResetImageStudio,
                    onShowMessage = { localToastMessage = it },
                    onBack = {
                        creativeStudioSeedPrompt = ""
                        workspaceRoute = WorkspaceRoute.HUB
                    },
                )
                WorkspaceRoute.FOLLOW_UPS -> FollowUpsScreen(
                    snapshot = snapshot,
                    onBack = { workspaceRoute = WorkspaceRoute.HUB },
                    onCreateFollowUp = onCreateFollowUp,
                    onToggleComplete = onToggleFollowUp,
                )
                WorkspaceRoute.TEMPLATES -> MessageLibraryScreen(
                    templates = uiState.templates,
                    onBack = { workspaceRoute = WorkspaceRoute.HUB },
                    onSaveTemplate = onSaveTemplate,
                    onDeleteTemplate = onDeleteTemplate,
                    onShowMessage = { localToastMessage = it; onShowFeedback(it) },
                )
                WorkspaceRoute.DOMAINS -> DomainsHostingScreen(
                    snapshot = snapshot,
                    onBack = { workspaceRoute = WorkspaceRoute.HUB },
                    onSaveDomain = onSaveDomain,
                )
                WorkspaceRoute.REPORTS -> ReportsScreen(
                    snapshot = snapshot,
                    onBack = { workspaceRoute = WorkspaceRoute.HUB },
                )
                WorkspaceRoute.ACTIVITY_LOG -> ActivityLogScreen(
                    snapshot = snapshot,
                    onBack = { workspaceRoute = WorkspaceRoute.HUB },
                )
                WorkspaceRoute.BACKUP -> BackupRestoreScreen(
                    snapshot = snapshot,
                    backupPreview = uiState.backupPreview,
                    onBuildJson = onBuildJson,
                    onBuildCsv = onBuildCsv,
                    onPreviewJson = onPreviewBackupJson,
                    onConfirmImport = onConfirmBackupImport,
                    onDismissPreview = onDismissBackupPreview,
                    onSeedTestData = onSeedTestData,
                    onPurgeTestData = onPurgeTestData,
                    onShowMessage = { localToastMessage = it },
                    onBack = { workspaceRoute = WorkspaceRoute.HUB },
                )
                WorkspaceRoute.SETTINGS -> SettingsScreen(
                    settings = snapshot.settings,
                    userEmail = userEmail,
                    userDisplayName = userDisplayName,
                    onSaveSettings = onSaveSettings,
                    onSignOut = onSignOut,
                    onBack = { workspaceRoute = WorkspaceRoute.HUB },
                )
                WorkspaceRoute.HUB -> Unit
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }
        return
    }

    if (drawerState.isOpen) {
        BackHandler { drawerScope.launch { drawerState.close() } }
    } else if (activeTab != TopTab.DASHBOARD) {
        BackHandler { activeTab = TopTab.DASHBOARD }
    }

    val activeLeadsCount = remember(snapshot.leads) { snapshot.leads.count { !it.archived } }
    val activeClientsCount = remember(snapshot.clients) { snapshot.clients.count { !it.archived } }
    val activeProjectsCount = remember(snapshot.projects) { snapshot.projects.count { !it.archived } }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .testTag("main_navigation_drawer"),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = snapshot.settings.agencyName.ifBlank { "Agency Manager" },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (userDisplayName.isNotBlank()) {
                            Text(
                                text = userDisplayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (userEmail.isNotBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "$activeLeadsCount Leads • $activeClientsCount Clients • $activeProjectsCount Projects",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        text = "OVERVIEW & PIPELINE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    NavigationDrawerItem(
                        label = { Text("Dashboard") },
                        selected = activeTab == TopTab.DASHBOARD,
                        onClick = {
                            activeTab = TopTab.DASHBOARD
                            drawerScope.launch { drawerState.close() }
                        },
                        icon = { Icon(Icons.Filled.Dashboard, contentDescription = null) },
                        modifier = Modifier
                            .padding(NavigationDrawerItemDefaults.ItemPadding)
                            .testTag("drawer_nav_dashboard"),
                    )
                    NavigationDrawerItem(
                        label = { Text("Leads") },
                        badge = { Text(activeLeadsCount.toString()) },
                        selected = activeTab == TopTab.PIPELINE && pipelineInitialTab == 0,
                        onClick = {
                            openPipelineTab(0)
                            drawerScope.launch { drawerState.close() }
                        },
                        icon = { Icon(Icons.Filled.Leaderboard, contentDescription = null) },
                        modifier = Modifier
                            .padding(NavigationDrawerItemDefaults.ItemPadding)
                            .testTag("drawer_nav_leads"),
                    )
                    NavigationDrawerItem(
                        label = { Text("Clients") },
                        badge = { Text(activeClientsCount.toString()) },
                        selected = activeTab == TopTab.PIPELINE && pipelineInitialTab == 1,
                        onClick = {
                            openPipelineTab(1)
                            drawerScope.launch { drawerState.close() }
                        },
                        icon = { Icon(Icons.Filled.Business, contentDescription = null) },
                        modifier = Modifier
                            .padding(NavigationDrawerItemDefaults.ItemPadding)
                            .testTag("drawer_nav_clients"),
                    )
                    NavigationDrawerItem(
                        label = { Text("Projects") },
                        badge = { Text(activeProjectsCount.toString()) },
                        selected = activeTab == TopTab.PIPELINE && pipelineInitialTab == 2,
                        onClick = {
                            openPipelineTab(2)
                            drawerScope.launch { drawerState.close() }
                        },
                        icon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                        modifier = Modifier
                            .padding(NavigationDrawerItemDefaults.ItemPadding)
                            .testTag("drawer_nav_projects"),
                    )
                    NavigationDrawerItem(
                        label = { Text("Finance & Ledger") },
                        selected = activeTab == TopTab.FINANCE,
                        onClick = {
                            activeTab = TopTab.FINANCE
                            drawerScope.launch { drawerState.close() }
                        },
                        icon = { Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null) },
                        modifier = Modifier
                            .padding(NavigationDrawerItemDefaults.ItemPadding)
                            .testTag("drawer_nav_finance"),
                    )
                    NavigationDrawerItem(
                        label = { Text("AI Assistants") },
                        selected = activeTab == TopTab.ASSISTANTS,
                        onClick = {
                            activeTab = TopTab.ASSISTANTS
                            drawerScope.launch { drawerState.close() }
                        },
                        icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                        modifier = Modifier
                            .padding(NavigationDrawerItemDefaults.ItemPadding)
                            .testTag("drawer_nav_assistants"),
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        text = "WORKSPACE & TOOLS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    val workspaceShortcuts = listOf(
                        Triple(WorkspaceRoute.CREATIVE_STUDIO, "Creative Studio", Icons.Filled.AutoAwesome),
                        Triple(WorkspaceRoute.FOLLOW_UPS, "Follow-Up Manager", Icons.Filled.EventRepeat),
                        Triple(WorkspaceRoute.TEMPLATES, "Message Library", Icons.AutoMirrored.Filled.Message),
                        Triple(WorkspaceRoute.DOMAINS, "Domains & Hosting", Icons.Filled.Language),
                        Triple(WorkspaceRoute.REPORTS, "Reports & Analytics", Icons.Filled.Analytics),
                        Triple(WorkspaceRoute.ACTIVITY_LOG, "Activity Audit Log", Icons.Filled.History),
                        Triple(WorkspaceRoute.BACKUP, "Backup & Data", Icons.Filled.Backup),
                        Triple(WorkspaceRoute.SETTINGS, "Settings", Icons.Filled.Settings),
                    )
                    workspaceShortcuts.forEach { (route, label, icon) ->
                        NavigationDrawerItem(
                            label = { Text(label) },
                            selected = activeTab == TopTab.WORKSPACE && workspaceRoute == route,
                            onClick = {
                                if (route == WorkspaceRoute.CREATIVE_STUDIO) {
                                    creativeStudioSeedPrompt = ""
                                }
                                activeTab = TopTab.WORKSPACE
                                workspaceRoute = route
                                drawerScope.launch { drawerState.close() }
                            },
                            icon = { Icon(icon, contentDescription = null) },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    NavigationDrawerItem(
                        label = { Text("Sign Out") },
                        selected = false,
                        onClick = {
                            drawerScope.launch { drawerState.close() }
                            onSignOut()
                        },
                        icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                    )
                }
            }
        },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 840.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.navigationBars,
                topBar = {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(
                                onClick = { drawerScope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("main_drawer_button"),
                            ) {
                                Icon(Icons.Filled.Menu, contentDescription = "Open navigation menu")
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = snapshot.settings.agencyName.ifBlank { "Agency Manager" },
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = activeTab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showGlobalSearch = true },
                                modifier = Modifier.testTag("global_search_button"),
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = "Global search")
                            }
                        },
                    )
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(modifier = Modifier.testTag("bottom_navigation_bar")) {
                            TopTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = activeTab == tab,
                                    onClick = {
                                        activeTab = tab
                                        if (tab == TopTab.WORKSPACE) workspaceRoute = WorkspaceRoute.HUB
                                    },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useRail) {
                        NavigationRail(modifier = Modifier.fillMaxHeight().testTag("desktop_navigation_rail")) {
                            Spacer(Modifier.padding(top = 8.dp))
                            TopTab.entries.forEach { tab ->
                                NavigationRailItem(
                                    selected = activeTab == tab,
                                    onClick = {
                                        activeTab = tab
                                        if (tab == TopTab.WORKSPACE) workspaceRoute = WorkspaceRoute.HUB
                                    },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("rail_${tab.name.lowercase()}"),
                                )
                            }
                        }
                        VerticalDivider(color = MaterialTheme.colorScheme.outline)
                    }

                    Box(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 1040.dp),
                        ) {
                            uiState.errorBanner?.let { err ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = StatusDanger.copy(alpha = 0.08f),
                                    border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.4f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = StatusDanger,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = onClearErrorBanner) { Text("Dismiss") }
                                    }
                                }
                            }

                            when (activeTab) {
                                TopTab.DASHBOARD -> DashboardScreen(
                                    snapshot = snapshot,
                                    onAddLeadClick = {
                                        openPipelineTab(0)
                                        showExternalAddLeadDialog = true
                                    },
                                    onOpenFollowUps = {
                                        activeTab = TopTab.WORKSPACE
                                        workspaceRoute = WorkspaceRoute.FOLLOW_UPS
                                    },
                                    onOpenProject = { p -> detailDestination = DetailDestination.ProjectDetail(p.id) },
                                    onOpenActivityLog = {
                                        activeTab = TopTab.WORKSPACE
                                        workspaceRoute = WorkspaceRoute.ACTIVITY_LOG
                                    },
                                    onCompleteFollowUp = { f -> onToggleFollowUp(f, true) },
                                    onOpenLeads = { openPipelineTab(0) },
                                    onOpenClients = { openPipelineTab(1) },
                                    onOpenProjects = { openPipelineTab(2) },
                                    onOpenLead = { l -> detailDestination = DetailDestination.LeadDetail(l.id) },
                                    onOpenClient = { c -> detailDestination = DetailDestination.ClientDetail(c.id) },
                                )
                                TopTab.PIPELINE -> PipelineScreen(
                                    snapshot = snapshot,
                                    initialTab = pipelineInitialTab,
                                    onOpenLead = { l -> detailDestination = DetailDestination.LeadDetail(l.id) },
                                    onOpenClient = { c -> detailDestination = DetailDestination.ClientDetail(c.id) },
                                    onOpenProject = { p -> detailDestination = DetailDestination.ProjectDetail(p.id) },
                                    onCreateLead = onCreateLead,
                                    onCreateClient = onCreateDirectClient,
                                    onCreateProject = { client, title, req, priceMinor, url, devNotes ->
                                        onCreateProject(client, title, req, priceMinor, null, null, url, devNotes)
                                    },
                                    onAddRejected = { bName, phone, maps, reason, notes ->
                                        onAddRejected(bName, phone, maps, reason, notes, null)
                                    },
                                    showAddLeadDialogExternal = showExternalAddLeadDialog,
                                    onDismissAddLeadExternal = { showExternalAddLeadDialog = false },
                                    tabSelectionNonce = pipelineTabNonce,
                                )
                            TopTab.FINANCE -> FinanceScreen(
                                snapshot = snapshot,
                                onRecordPayment = onRecordPayment,
                                onReversePayment = onReversePayment,
                            )
                            TopTab.ASSISTANTS -> AssistantsScreen(
                                snapshot = snapshot,
                                threads = uiState.chatThreads,
                                activeCompanionThreadId = uiState.activeCompanionThreadId,
                                activeRecordsThreadId = uiState.activeRecordsThreadId,
                                companionMessages = uiState.companionMessages,
                                recordsMessages = uiState.recordsMessages,
                                isCompanionSending = uiState.isCompanionSending,
                                isRecordsSending = uiState.isRecordsSending,
                                companionGroundingMode = uiState.companionGroundingMode,
                                isTranscribingAudio = uiState.isTranscribingAudio,
                                liveVoiceState = liveVoiceState,
                                pendingAction = uiState.pendingChatAction,
                                onSelectGroundingMode = onSelectGroundingMode,
                                onTranscribeAudio = { bytes, onTranscribed ->
                                    onTranscribeAudio(
                                        bytes,
                                        "Transcribe this voice recording verbatim and cleanly with proper punctuation. Output only the transcript text.",
                                        onTranscribed,
                                    )
                                },
                                onStartLiveVoice = onStartLiveVoice,
                                onStopLiveVoice = onStopLiveVoice,
                                onSelectThread = onSelectChatThread,
                                onCreateNewThread = onCreateNewChatThread,
                                onRenameThread = onRenameChatThread,
                                onDeleteThread = onDeleteChatThread,
                                onSendCompanion = onSendCompanion,
                                onSendRecordsManager = onSendRecordsManager,
                                onConfirmConvertLead = onConfirmConvertLead,
                                onConfirmDeliverProject = { proj ->
                                    onUpdateProject(
                                        proj,
                                        proj.title,
                                        proj.requirements,
                                        proj.agreedPriceMinor,
                                        ProjectStage.DELIVERED,
                                        proj.websiteUrl,
                                        proj.developmentNotes,
                                        proj.revisionHistory,
                                        proj.deliveryNotes,
                                        true,
                                    )
                                },
                                onConfirmRecordPayment = { client, txType, amountMinor, desc ->
                                    onRecordPayment(client, null, txType, amountMinor, System.currentTimeMillis(), desc)
                                },
                                onDismissPendingAction = onDismissPendingChatAction,
                                onShowMessage = { localToastMessage = it },
                            )
                            TopTab.WORKSPACE -> WorkspaceHubScreen(
                                snapshot = snapshot,
                                templateCount = uiState.templates.size,
                                onNavigate = { route ->
                                    if (route == WorkspaceRoute.CREATIVE_STUDIO) {
                                        creativeStudioSeedPrompt = ""
                                    }
                                    workspaceRoute = route
                                },
                            )
                        }
                    }
                }
            }
        }
    }
    }

    uiState.pendingDuplicateLead?.let { draft ->
        DuplicateLeadDialog(
            draft = draft,
            onViewExistingLead = { existingId ->
                onDismissDuplicate()
                detailDestination = DetailDestination.LeadDetail(existingId)
            },
            onCreateAnyway = {
                onForceCreateDuplicateLead(draft)
            },
            onDismiss = onDismissDuplicate,
        )
    }

    if (showGlobalSearch) {
        GlobalSearchDialog(
            onSearch = onSearchGlobal,
            onSelectResult = { item ->
                showGlobalSearch = false
                when (item) {
                    is SearchResultItem.LeadMatch -> detailDestination = DetailDestination.LeadDetail(item.lead.id)
                    is SearchResultItem.ClientMatch -> detailDestination = DetailDestination.ClientDetail(item.client.id)
                    is SearchResultItem.ProjectMatch -> detailDestination = DetailDestination.ProjectDetail(item.project.id)
                    is SearchResultItem.DomainMatch -> {
                        activeTab = TopTab.WORKSPACE
                        workspaceRoute = WorkspaceRoute.DOMAINS
                    }
                    is SearchResultItem.RejectedMatch -> {
                        pipelineInitialTab = 3
                        activeTab = TopTab.PIPELINE
                    }
                }
            },
            onDismiss = { showGlobalSearch = false },
        )
    }
}
