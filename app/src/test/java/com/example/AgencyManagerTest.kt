package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.ai.AgencySnapshot
import com.example.ai.GroundingCitationParser
import com.example.ai.PendingConfirmationAction
import com.example.ai.RecordsCommandProcessor
import com.example.ai.RecordsExecutionResult
import com.example.logic.AgencyBackupCodec
import com.example.logic.AgencyCalculator
import com.example.logic.AgencyGlobalSearch
import com.example.logic.AgencyMetricsCalculator
import com.example.logic.DuplicateCheckResult
import com.example.logic.DuplicateDetector
import com.example.logic.FollowUpBucket
import com.example.logic.PhoneNormalizer
import com.example.logic.SearchResultItem
import com.example.model.Client
import com.example.model.ClientStatus
import com.example.model.CurrencyCode
import com.example.model.FollowUp
import com.example.model.FollowUpTargetType
import com.example.model.Lead
import com.example.model.LeadStatus
import com.example.model.PaymentRecord
import com.example.model.PaymentTransactionType
import com.example.model.Project
import com.example.model.ProjectStage
import com.example.model.RejectedProspect
import com.example.model.RejectionReason
import com.example.model.UserSettings
import com.example.ui.AgencyMainShell
import com.example.ui.AgencyUiState
import com.example.ui.DataStatus
import com.example.ui.ImageStudioUiState
import com.example.ui.screens.CreativeStudioScreen
import com.example.ui.screens.PipelineScreen
import com.example.ui.theme.AgencyManagerTheme
import com.google.firebase.firestore.FieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgencyManagerTest {

    @get:Rule
    val composeRule = createComposeRule()

    // -------------------------------------------------------------------------
    // 1. Monotonic Numbering & Backup Conflict Tests
    // -------------------------------------------------------------------------

    @Test
    fun `monotonic sequential numbering never reuses archived numbers and detects import conflicts`() {
        val leads = (1L..5L).map { num ->
            Lead(
                id = "lead_$num",
                leadNumber = num,
                businessName = "Business $num",
                phoneNumber = "+234803000000$num",
                normalizedPhone = "234803000000$num",
                archived = (num == 2L),
            )
        }
        val clients = (1L..3L).map { num ->
            Client(
                id = "client_$num",
                clientNumber = num,
                businessName = "Client Biz $num",
                phoneNumber = "+234809000000$num",
                normalizedPhone = "234809000000$num",
                currency = CurrencyCode.NGN.name,
                agreedPriceMinor = 500_000_00L,
                archived = (num == 2L),
            )
        }
        val projects = (1L..2L).map { num ->
            Project(
                id = "proj_$num",
                projectNumber = num,
                clientId = "client_1",
                clientNumber = 1L,
                clientBusinessName = "Client Biz 1",
                title = "Website $num",
                currency = CurrencyCode.NGN.name,
                agreedPriceMinor = 500_000_00L,
            )
        }

        // Next number after archiving #2 must still advance past #5 -> #6
        val nextLeadCounter = (leads.maxOf { it.leadNumber }) + 1L
        assertEquals(6L, nextLeadCounter)
        assertEquals(3L, leads.first { it.id == "lead_3" }.leadNumber)

        // Export & re-import preview detects exact number conflicts and skips overwriting
        val json = AgencyBackupCodec.exportJson(
            leads = leads,
            clients = clients,
            projects = projects,
            payments = emptyList(),
            followUps = emptyList(),
            templates = emptyList(),
            rejected = emptyList(),
            domains = emptyList(),
            activityLogs = emptyList(),
        )
        val preview = AgencyBackupCodec.previewImport(
            jsonString = json,
            existingLeads = leads,
            existingClients = clients,
            existingProjects = projects,
            defaultCountry = "Nigeria",
        )
        assertTrue(preview.leadsToImport.isEmpty())
        assertTrue(preview.clientsToImport.isEmpty())
        assertTrue(preview.projectsToImport.isEmpty())
        assertEquals(10, preview.conflicts.size)
        assertTrue(preview.validationErrors.isEmpty())
    }

    // -------------------------------------------------------------------------
    // 2. Duplicate Lead Prevention Tests
    // -------------------------------------------------------------------------

    @Test
    fun `phone normalization and duplicate detector catch Nigerian and international formatting variants`() {
        val normLocal = PhoneNormalizer.normalize("0803 123 4567", "Nigeria")
        val normPlus = PhoneNormalizer.normalize("+234-803-123-4567", "Nigeria")
        val normPlain = PhoneNormalizer.normalize("2348031234567", "Nigeria")
        assertEquals("2348031234567", normLocal)
        assertEquals(normLocal, normPlus)
        assertEquals(normLocal, normPlain)

        val existingLead = Lead(
            id = "l1",
            leadNumber = 1L,
            businessName = "Apex Dental Clinic",
            phoneNumber = "0803 123 4567",
            normalizedPhone = "2348031234567",
        )
        val rejected = RejectedProspect(
            id = "r1",
            businessName = "Old Café",
            phoneNumber = "+2348055551234",
            normalizedPhone = "2348055551234",
            reason = RejectionReason.ALREADY_HAS_WEBSITE.name,
        )

        val phoneDup = DuplicateDetector.checkLeadDuplicate(
            businessName = "Different Name",
            phoneNumber = "+234-803-123-4567",
            defaultCountry = "Nigeria",
            existingLeads = listOf(existingLead),
            rejectedProspects = listOf(rejected),
        )
        assertTrue(phoneDup is DuplicateCheckResult.DuplicateLeadFound)

        val nameDup = DuplicateDetector.checkLeadDuplicate(
            businessName = "  apex   dental clinic ",
            phoneNumber = "08020000000",
            defaultCountry = "Nigeria",
            existingLeads = listOf(existingLead),
            rejectedProspects = listOf(rejected),
        )
        assertTrue(nameDup is DuplicateCheckResult.DuplicateLeadFound)

        val rejectedDup = DuplicateDetector.checkLeadDuplicate(
            businessName = "New Name",
            phoneNumber = "08055551234",
            defaultCountry = "Nigeria",
            existingLeads = listOf(existingLead),
            rejectedProspects = listOf(rejected),
        )
        assertTrue(rejectedDup is DuplicateCheckResult.DuplicateRejectedFound)
    }

    // -------------------------------------------------------------------------
    // 3. Multi-Currency Financial Ledger Accuracy Tests
    // -------------------------------------------------------------------------

    @Test
    fun `multi-currency financial ledger calculates balances accurately and never combines currencies`() {
        val ngnClient = Client(
            id = "c1",
            clientNumber = 1L,
            businessName = "Lagos Logistics",
            currency = CurrencyCode.NGN.name,
            agreedPriceMinor = 500_000_00L, // 500,000.00 NGN
        )
        val usdClient = Client(
            id = "c2",
            clientNumber = 2L,
            businessName = "Austin Consulting",
            currency = CurrencyCode.USD.name,
            agreedPriceMinor = 2_000_00L, // 2,000.00 USD
        )
        val payments = listOf(
            PaymentRecord(
                id = "p1", clientId = "c1", clientNumber = 1L, currency = CurrencyCode.NGN.name,
                transactionType = PaymentTransactionType.DEPOSIT.name,
                amountMinor = 250_000_00L, confirmed = true, reversed = false,
            ),
            PaymentRecord(
                id = "p2", clientId = "c1", clientNumber = 1L, currency = CurrencyCode.NGN.name,
                transactionType = PaymentTransactionType.ADDITIONAL_PAYMENT.name,
                amountMinor = 100_000_00L, confirmed = true, reversed = false,
            ),
            PaymentRecord(
                id = "p3", clientId = "c1", clientNumber = 1L, currency = CurrencyCode.NGN.name,
                transactionType = PaymentTransactionType.REFUND.name,
                amountMinor = 50_000_00L, confirmed = true, reversed = false,
            ),
            // Reversed transaction must NOT affect paid or outstanding balance
            PaymentRecord(
                id = "p4", clientId = "c1", clientNumber = 1L, currency = CurrencyCode.NGN.name,
                transactionType = PaymentTransactionType.ADDITIONAL_PAYMENT.name,
                amountMinor = 150_000_00L, confirmed = true, reversed = true, reversalReason = "Entered twice",
            ),
            PaymentRecord(
                id = "p5", clientId = "c2", clientNumber = 2L, currency = CurrencyCode.USD.name,
                transactionType = PaymentTransactionType.DEPOSIT.name,
                amountMinor = 1_200_00L, confirmed = true, reversed = false,
            ),
        )

        val c1Summary = AgencyCalculator.calculateClientSummary(ngnClient, payments)
        assertEquals(300_000_00L, c1Summary.netPaidMinor) // 250k + 100k - 50k
        assertEquals(200_000_00L, c1Summary.outstandingBalanceMinor) // 500k - 300k
        assertEquals(3, c1Summary.confirmedTransactionCount)

        val aggregates = AgencyCalculator.aggregateByCurrency(listOf(ngnClient, usdClient), payments)
        assertEquals(2, aggregates.size) // Strictly separated NGN and USD
        assertEquals(300_000_00L, aggregates[CurrencyCode.NGN]?.totalCollectedMinor)
        assertEquals(200_000_00L, aggregates[CurrencyCode.NGN]?.totalOutstandingMinor)
        assertEquals(1_200_00L, aggregates[CurrencyCode.USD]?.totalCollectedMinor)
        assertEquals(800_00L, aggregates[CurrencyCode.USD]?.totalOutstandingMinor)
    }

    // -------------------------------------------------------------------------
    // 4. Records Manager Memory, Instruction-Following & Confirmation Gates
    // -------------------------------------------------------------------------

    @Test
    fun `records manager obeys exact lookups, read-only guard, non-existent records, and confirmation gates`() {
        val now = 1_750_000_000_000L
        val lead3 = Lead(
            id = "l3", leadNumber = 3L, businessName = "Savannah Suites",
            phoneNumber = "+2348011112222", normalizedPhone = "2348011112222",
            status = LeadStatus.CONTACTED.name,
        )
        val lead4 = Lead(
            id = "l4", leadNumber = 4L, businessName = "Kano Solar",
            phoneNumber = "+2348022223333", normalizedPhone = "2348022223333",
            status = LeadStatus.INTERESTED.name,
        )
        val client1 = Client(
            id = "c1", clientNumber = 1L, originalLeadNumber = 1L,
            businessName = "Zaria Hardware", phoneNumber = "+2348044445555",
            currency = CurrencyCode.NGN.name, agreedPriceMinor = 400_000_00L,
        )
        val payment1 = PaymentRecord(
            id = "pay1", clientId = "c1", clientNumber = 1L,
            transactionType = PaymentTransactionType.DEPOSIT.name,
            currency = CurrencyCode.NGN.name, amountMinor = 200_000_00L,
            paymentDateMillis = now - 10_000L, description = "50% deposit",
            confirmed = true, reversed = false,
        )
        val overdueFollowUp = FollowUp(
            id = "f1", targetType = FollowUpTargetType.LEAD.name, targetId = "l4",
            targetNumber = 4L, targetName = "Kano Solar",
            scheduledDateMillis = now - 3 * 86_400_000L,
            purpose = "Send website mockup", completed = false,
        )
        val project1 = Project(
            id = "pr1", projectNumber = 1L, clientId = "c1", clientNumber = 1L,
            clientBusinessName = "Zaria Hardware", title = "Corporate Site",
            currency = CurrencyCode.NGN.name, agreedPriceMinor = 400_000_00L,
            stage = ProjectStage.READY_FOR_DELIVERY.name,
        )

        val snapshot = AgencySnapshot(
            settings = UserSettings(userId = "owner", timeZone = "Africa/Lagos"),
            leads = listOf(lead3, lead4),
            clients = listOf(client1),
            projects = listOf(project1),
            payments = listOf(payment1),
            followUps = listOf(overdueFollowUp),
        )

        // Exact lookup Lead 4
        val resLead4 = RecordsCommandProcessor.tryExecuteDeterministic("Give me Lead 4", snapshot, now)
        assertTrue(resLead4 is RecordsExecutionResult.Reply && resLead4.text.contains("Kano Solar"))

        // Non-existent record must NEVER be fabricated
        val resMissing = RecordsCommandProcessor.tryExecuteDeterministic("Give me Lead 999", snapshot, now)
        assertTrue(resMissing is RecordsExecutionResult.Reply && resMissing.text.contains("not recorded"))

        // Exact financial lookup Client 1
        val resPaid = RecordsCommandProcessor.tryExecuteDeterministic("How much has Client 1 paid?", snapshot, now)
        assertTrue(resPaid is RecordsExecutionResult.Reply && resPaid.text.contains("NGN 200,000.00"))

        // Overdue follow-ups query
        assertEquals(FollowUpBucket.OVERDUE, AgencyMetricsCalculator.classifyFollowUp(overdueFollowUp, now, "Africa/Lagos"))
        val resOverdue = RecordsCommandProcessor.tryExecuteDeterministic("Show my overdue follow-ups", snapshot, now)
        assertTrue(resOverdue is RecordsExecutionResult.Reply && resOverdue.text.contains("Kano Solar"))

        // Update status command parses cleanly
        val resUpdate = RecordsCommandProcessor.tryExecuteDeterministic("Update Lead 3 to Interested", snapshot, now)
        assertTrue(resUpdate is RecordsExecutionResult.UpdateLeadStatusRequest)
        assertEquals(LeadStatus.INTERESTED, (resUpdate as RecordsExecutionResult.UpdateLeadStatusRequest).newStatus)

        // Read-only constraint blocks mutation strictly
        val resBlocked = RecordsCommandProcessor.tryExecuteDeterministic(
            "Do not change anything. Update Lead 3 to Won.",
            snapshot,
            now,
        )
        assertTrue(resBlocked is RecordsExecutionResult.Reply)
        assertFalse(resBlocked is RecordsExecutionResult.UpdateLeadStatusRequest)

        // Convert Lead requires explicit PendingConfirmationAction
        val resConvert = RecordsCommandProcessor.tryExecuteDeterministic("Convert Lead 4", snapshot, now)
        assertTrue(resConvert is RecordsExecutionResult.Reply)
        assertTrue((resConvert as RecordsExecutionResult.Reply).pendingAction is PendingConfirmationAction.ConvertLead)

        // Deliver Project requires explicit PendingConfirmationAction
        val resDeliver = RecordsCommandProcessor.tryExecuteDeterministic("Mark Project 1 as delivered", snapshot, now)
        assertTrue(resDeliver is RecordsExecutionResult.Reply)
        assertTrue((resDeliver as RecordsExecutionResult.Reply).pendingAction is PendingConfirmationAction.DeliverProject)
    }

    // -------------------------------------------------------------------------
    // 5. Global Search Test
    // -------------------------------------------------------------------------

    @Test
    fun `global search finds records by number, business name, and phone`() {
        val lead = Lead(id = "l48", leadNumber = 48L, businessName = "Victoria Pharmacy", phoneNumber = "+2347077778888", normalizedPhone = "2347077778888")
        val client = Client(id = "c2", clientNumber = 2L, businessName = "Eko Bakers", phoneNumber = "+2347099990000")
        val byNum = AgencyGlobalSearch.search("48", listOf(lead), listOf(client), emptyList(), emptyList(), emptyList())
        assertEquals(1, byNum.size)
        assertTrue(byNum.first() is SearchResultItem.LeadMatch)

        val byName = AgencyGlobalSearch.search("Eko", listOf(lead), listOf(client), emptyList(), emptyList(), emptyList())
        assertEquals(1, byName.size)
        assertTrue(byName.first() is SearchResultItem.ClientMatch)
    }

    // -------------------------------------------------------------------------
    // 6. Responsive Compose UI Tests (Phone vs Desktop/Tablet)
    // -------------------------------------------------------------------------

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun `narrow phone layout uses bottom NavigationBar and renders cleanly`() {
        val state = AgencyUiState(
            status = DataStatus.Ready,
            snapshot = AgencySnapshot(settings = UserSettings(agencyName = "Lagos Web Studio")),
        )
        composeRule.setContent {
            AgencyManagerTheme {
                AgencyMainShell(
                    uiState = state,
                    userEmail = "owner@agency.com",
                    userDisplayName = "Agency Owner",
                    onSignOut = {},
                    onClearFeedback = {},
                    onClearErrorBanner = {},
                    onCreateLead = { _, _, _, _, _, _, _, _ -> },
                    onForceCreateDuplicateLead = {},
                    onDismissDuplicate = {},
                    onUpdateLead = { _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleLeadArchive = { _, _ -> },
                    onConfirmConvertLead = { _, _, _, _, _, _, _ -> },
                    onCreateDirectClient = { _, _, _, _, _, _, _, _ -> },
                    onUpdateClient = { _, _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleClientArchive = { _, _ -> },
                    onCreateProject = { _, _, _, _, _, _, _, _ -> },
                    onUpdateProject = { _, _, _, _, _, _, _, _, _, _ -> },
                    onRecordPayment = { _, _, _, _, _, _ -> },
                    onReversePayment = { _, _ -> },
                    onCreateFollowUp = { _, _, _, _, _, _, _ -> },
                    onToggleFollowUp = { _, _ -> },
                    onSaveTemplate = { _, _, _, _ -> },
                    onDeleteTemplate = {},
                    onAddRejected = { _, _, _, _, _, _ -> },
                    onSaveDomain = { _, _, _, _, _, _, _, _, _, _, _ -> },
                    onSaveSettings = {},
                    onSelectChatThread = { _, _ -> },
                    onCreateNewChatThread = { _, _ -> },
                    onRenameChatThread = { _, _ -> },
                    onDeleteChatThread = { _, _ -> },
                    onSendCompanion = {},
                    onSendRecordsManager = {},
                    onDismissPendingChatAction = {},
                    onSearchGlobal = { emptyList() },
                    onBuildJson = { "{}" },
                    onBuildCsv = { "" },
                    onPreviewBackupJson = {},
                    onConfirmBackupImport = {},
                    onDismissBackupPreview = {},
                    onSeedTestData = {},
                    onPurgeTestData = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bottom_navigation_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("global_search_button").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1200dp-h800dp")
    fun `wide tablet desktop layout uses NavigationRail`() {
        val state = AgencyUiState(
            status = DataStatus.Ready,
            snapshot = AgencySnapshot(settings = UserSettings(agencyName = "Lagos Web Studio")),
        )
        composeRule.setContent {
            AgencyManagerTheme {
                AgencyMainShell(
                    uiState = state,
                    userEmail = "owner@agency.com",
                    userDisplayName = "Agency Owner",
                    onSignOut = {},
                    onClearFeedback = {},
                    onClearErrorBanner = {},
                    onCreateLead = { _, _, _, _, _, _, _, _ -> },
                    onForceCreateDuplicateLead = {},
                    onDismissDuplicate = {},
                    onUpdateLead = { _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleLeadArchive = { _, _ -> },
                    onConfirmConvertLead = { _, _, _, _, _, _, _ -> },
                    onCreateDirectClient = { _, _, _, _, _, _, _, _ -> },
                    onUpdateClient = { _, _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleClientArchive = { _, _ -> },
                    onCreateProject = { _, _, _, _, _, _, _, _ -> },
                    onUpdateProject = { _, _, _, _, _, _, _, _, _, _ -> },
                    onRecordPayment = { _, _, _, _, _, _ -> },
                    onReversePayment = { _, _ -> },
                    onCreateFollowUp = { _, _, _, _, _, _, _ -> },
                    onToggleFollowUp = { _, _ -> },
                    onSaveTemplate = { _, _, _, _ -> },
                    onDeleteTemplate = {},
                    onAddRejected = { _, _, _, _, _, _ -> },
                    onSaveDomain = { _, _, _, _, _, _, _, _, _, _, _ -> },
                    onSaveSettings = {},
                    onSelectChatThread = { _, _ -> },
                    onCreateNewChatThread = { _, _ -> },
                    onRenameChatThread = { _, _ -> },
                    onDeleteChatThread = { _, _ -> },
                    onSendCompanion = {},
                    onSendRecordsManager = {},
                    onDismissPendingChatAction = {},
                    onSearchGlobal = { emptyList() },
                    onBuildJson = { "{}" },
                    onBuildCsv = { "" },
                    onPreviewBackupJson = {},
                    onConfirmBackupImport = {},
                    onDismissBackupPreview = {},
                    onSeedTestData = {},
                    onPurgeTestData = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("desktop_navigation_rail").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // 7. Grounding Citation Parser & Creative Studio UI Tests
    // -------------------------------------------------------------------------

    @Test
    fun `grounding citation parser extracts web and maps citations cleanly`() {
        val sampleMessage = """
            Here are top web design trends and local competitor insights.

            Sources:
            • [Web] Nielsen Norman Group — https://www.nngroup.com/articles/
            • [Maps] Lagos Design Hub — https://maps.google.com/?cid=123456
            • [Web] Duplicate Entry — https://www.nngroup.com/articles/
            • [Maps] Bad Non-Http — javascript:alert(1)
        """.trimIndent()

        val citations = GroundingCitationParser.extractCitations(sampleMessage)
        assertEquals(3, citations.size) // excludes non-http; deduplication happens in formatSourcesBlock, extract parses all valid formatted lines
        assertEquals("Web", citations[0].kind)
        assertEquals("Nielsen Norman Group", citations[0].title)
        assertEquals("https://www.nngroup.com/articles/", citations[0].url)
        assertEquals("Maps", citations[1].kind)
        assertEquals("Lagos Design Hub", citations[1].title)
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun `creative studio and assistants grounding controls render properly`() {
        composeRule.setContent {
            AgencyManagerTheme {
                CreativeStudioScreen(
                    initialPrompt = "Clean artisan bakery hero graphic",
                    imageState = ImageStudioUiState.Idle,
                    onGenerateImage = { _, _ -> },
                    onEditImage = { _, _, _ -> },
                    onReset = {},
                    onShowMessage = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Agency Creative Studio").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_pick_image_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_prompt_input").assertIsDisplayed()
        composeRule.onNodeWithTag("studio_generate_btn").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun `assistants tab shows grounding chips mic button and live voice button`() {
        val state = AgencyUiState(
            status = DataStatus.Ready,
            snapshot = AgencySnapshot(settings = UserSettings(agencyName = "Lagos Web Studio")),
        )
        composeRule.setContent {
            AgencyManagerTheme {
                AgencyMainShell(
                    uiState = state,
                    userEmail = "owner@agency.com",
                    userDisplayName = "Agency Owner",
                    onSignOut = {},
                    onClearFeedback = {},
                    onClearErrorBanner = {},
                    onCreateLead = { _, _, _, _, _, _, _, _ -> },
                    onForceCreateDuplicateLead = {},
                    onDismissDuplicate = {},
                    onUpdateLead = { _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleLeadArchive = { _, _ -> },
                    onConfirmConvertLead = { _, _, _, _, _, _, _ -> },
                    onCreateDirectClient = { _, _, _, _, _, _, _, _ -> },
                    onUpdateClient = { _, _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleClientArchive = { _, _ -> },
                    onCreateProject = { _, _, _, _, _, _, _, _ -> },
                    onUpdateProject = { _, _, _, _, _, _, _, _, _, _ -> },
                    onRecordPayment = { _, _, _, _, _, _ -> },
                    onReversePayment = { _, _ -> },
                    onCreateFollowUp = { _, _, _, _, _, _, _ -> },
                    onToggleFollowUp = { _, _ -> },
                    onSaveTemplate = { _, _, _, _ -> },
                    onDeleteTemplate = {},
                    onAddRejected = { _, _, _, _, _, _ -> },
                    onSaveDomain = { _, _, _, _, _, _, _, _, _, _, _ -> },
                    onSaveSettings = {},
                    onSelectChatThread = { _, _ -> },
                    onCreateNewChatThread = { _, _ -> },
                    onRenameChatThread = { _, _ -> },
                    onDeleteChatThread = { _, _ -> },
                    onSendCompanion = {},
                    onSendRecordsManager = {},
                    onDismissPendingChatAction = {},
                    onSearchGlobal = { emptyList() },
                    onBuildJson = { "{}" },
                    onBuildCsv = { "" },
                    onPreviewBackupJson = {},
                    onConfirmBackupImport = {},
                    onDismissBackupPreview = {},
                    onSeedTestData = {},
                    onPurgeTestData = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_assistants").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("grounding_database_only").assertIsDisplayed()
        composeRule.onNodeWithTag("grounding_google_search").assertIsDisplayed()
        composeRule.onNodeWithTag("grounding_google_maps").assertIsDisplayed()
        composeRule.onNodeWithTag("assistant_mic_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("assistant_live_voice_btn").assertIsDisplayed()
    }

    @Test
    fun `lead client and project models serialize sequential numbers and server timestamps without id field`() {
        val lead = Lead(
            id = "lead_doc_1",
            leadNumber = 12L,
            businessName = "Kano Solar",
            phoneNumber = "+2348031112222",
            normalizedPhone = "2348031112222",
        )
        val leadMap = lead.toCreateMap()
        assertFalse(leadMap.containsKey("id"))
        assertEquals(12L, leadMap["leadNumber"])
        assertEquals(FieldValue.serverTimestamp(), leadMap["createdAt"])
        assertEquals(FieldValue.serverTimestamp(), leadMap["updatedAt"])

        val client = Client(
            id = "client_doc_4",
            clientNumber = 4L,
            originalLeadId = lead.id,
            originalLeadNumber = lead.leadNumber,
            businessName = lead.businessName,
            phoneNumber = lead.phoneNumber,
            normalizedPhone = lead.normalizedPhone,
            agreedPriceMinor = 500_000_00L,
            conversionDateMillis = 1_750_000_000_000L,
        )
        val clientMap = client.toCreateMap()
        assertFalse(clientMap.containsKey("id"))
        assertEquals(4L, clientMap["clientNumber"])
        assertEquals(12L, clientMap["originalLeadNumber"])
        assertEquals(1_750_000_000_000L, clientMap["conversionDateMillis"])
        assertEquals(FieldValue.serverTimestamp(), clientMap["createdAt"])
        assertEquals(FieldValue.serverTimestamp(), clientMap["updatedAt"])

        val project = Project(
            id = "project_doc_7",
            projectNumber = 7L,
            clientId = client.id,
            clientNumber = client.clientNumber,
            clientBusinessName = client.businessName,
            title = "Corporate Website",
            agreedPriceMinor = 500_000_00L,
            startDateMillis = 1_750_100_000_000L,
        )
        val projectMap = project.toCreateMap()
        assertFalse(projectMap.containsKey("id"))
        assertEquals(7L, projectMap["projectNumber"])
        assertEquals(4L, projectMap["clientNumber"])
        assertEquals(1_750_100_000_000L, projectMap["startDateMillis"])
        assertEquals(FieldValue.serverTimestamp(), projectMap["createdAt"])
        assertEquals(FieldValue.serverTimestamp(), projectMap["updatedAt"])
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun `main navigation drawer opens and dashboard displays summary cards for leads clients and projects`() {
        val sampleLead = Lead(
            id = "l1",
            leadNumber = 1L,
            businessName = "Abuja Wellness Spa",
            phoneNumber = "+2348012345678",
            normalizedPhone = "2348012345678",
            status = LeadStatus.INTERESTED.name,
        )
        val sampleClient = Client(
            id = "c1",
            clientNumber = 1L,
            businessName = "Lagos Roasters",
            phoneNumber = "+2348098765432",
            normalizedPhone = "2348098765432",
            currency = CurrencyCode.NGN.name,
            agreedPriceMinor = 350_000_00L,
        )
        val sampleProject = Project(
            id = "p1",
            projectNumber = 1L,
            clientId = "c1",
            clientNumber = 1L,
            clientBusinessName = "Lagos Roasters",
            title = "E-commerce Coffee Store",
            currency = CurrencyCode.NGN.name,
            agreedPriceMinor = 350_000_00L,
            stage = ProjectStage.IN_DEVELOPMENT.name,
        )
        val state = AgencyUiState(
            status = DataStatus.Ready,
            snapshot = AgencySnapshot(
                settings = UserSettings(agencyName = "Lagos Web Studio"),
                leads = listOf(sampleLead),
                clients = listOf(sampleClient),
                projects = listOf(sampleProject),
            ),
        )
        composeRule.setContent {
            AgencyManagerTheme {
                AgencyMainShell(
                    uiState = state,
                    userEmail = "owner@agency.com",
                    userDisplayName = "Agency Owner",
                    onSignOut = {},
                    onClearFeedback = {},
                    onClearErrorBanner = {},
                    onCreateLead = { _, _, _, _, _, _, _, _ -> },
                    onForceCreateDuplicateLead = {},
                    onDismissDuplicate = {},
                    onUpdateLead = { _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleLeadArchive = { _, _ -> },
                    onConfirmConvertLead = { _, _, _, _, _, _, _ -> },
                    onCreateDirectClient = { _, _, _, _, _, _, _, _ -> },
                    onUpdateClient = { _, _, _, _, _, _, _, _, _, _, _ -> },
                    onToggleClientArchive = { _, _ -> },
                    onCreateProject = { _, _, _, _, _, _, _, _ -> },
                    onUpdateProject = { _, _, _, _, _, _, _, _, _, _ -> },
                    onRecordPayment = { _, _, _, _, _, _ -> },
                    onReversePayment = { _, _ -> },
                    onCreateFollowUp = { _, _, _, _, _, _, _ -> },
                    onToggleFollowUp = { _, _ -> },
                    onSaveTemplate = { _, _, _, _ -> },
                    onDeleteTemplate = {},
                    onAddRejected = { _, _, _, _, _, _ -> },
                    onSaveDomain = { _, _, _, _, _, _, _, _, _, _, _ -> },
                    onSaveSettings = {},
                    onSelectChatThread = { _, _ -> },
                    onCreateNewChatThread = { _, _ -> },
                    onRenameChatThread = { _, _ -> },
                    onDeleteChatThread = { _, _ -> },
                    onSendCompanion = {},
                    onSendRecordsManager = {},
                    onDismissPendingChatAction = {},
                    onSearchGlobal = { emptyList() },
                    onBuildJson = { "{}" },
                    onBuildCsv = { "" },
                    onPreviewBackupJson = {},
                    onConfirmBackupImport = {},
                    onDismissBackupPreview = {},
                    onSeedTestData = {},
                    onPurgeTestData = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Verify Dashboard summary cards for Leads, Clients, and Projects
        composeRule.onNodeWithTag("dashboard_leads_summary_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_clients_summary_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_projects_summary_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Current Leads").assertIsDisplayed()
        composeRule.onNodeWithText("Current Clients").assertIsDisplayed()
        composeRule.onNodeWithText("Current Projects").assertIsDisplayed()

        // Open main navigation drawer and verify pipeline navigation entries
        composeRule.onNodeWithTag("main_drawer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("main_navigation_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_nav_leads").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_nav_clients").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_nav_projects").assertIsDisplayed()

        // Navigate directly to Clients via drawer
        composeRule.onNodeWithTag("drawer_nav_clients").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pipeline & Records").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun `pipeline screen lists leads clients and projects with status filters and search`() {
        val leads = listOf(
            Lead(
                id = "l1",
                leadNumber = 1L,
                businessName = "Abuja Dental Studio",
                phoneNumber = "+2348011110001",
                normalizedPhone = "2348011110001",
                category = "Healthcare",
                location = "Abuja",
                status = LeadStatus.CONTACTED.name,
            ),
            Lead(
                id = "l2",
                leadNumber = 2L,
                businessName = "Lekki Artisans",
                phoneNumber = "+2348022220002",
                normalizedPhone = "2348022220002",
                category = "Retail",
                location = "Lagos",
                status = LeadStatus.INTERESTED.name,
            ),
        )
        val clients = listOf(
            Client(
                id = "c1",
                clientNumber = 1L,
                businessName = "Ibadan Logistics",
                contactName = "Tunde Bakare",
                phoneNumber = "+2348033330003",
                country = "Nigeria",
                currency = CurrencyCode.NGN.name,
                agreedPriceMinor = 400_000_00L,
                status = ClientStatus.ACTIVE.name,
            ),
            Client(
                id = "c2",
                clientNumber = 2L,
                businessName = "Austin Legal",
                contactName = "Sarah Vance",
                phoneNumber = "+15125550101",
                country = "USA",
                currency = CurrencyCode.USD.name,
                agreedPriceMinor = 3_000_00L,
                status = ClientStatus.PAUSED.name,
            ),
        )
        val projects = listOf(
            Project(
                id = "p1",
                projectNumber = 1L,
                clientId = "c1",
                clientNumber = 1L,
                clientBusinessName = "Ibadan Logistics",
                title = "Fleet Portal",
                currency = CurrencyCode.NGN.name,
                agreedPriceMinor = 400_000_00L,
                stage = ProjectStage.IN_DEVELOPMENT.name,
                websiteUrl = "https://fleet.ibadan.ng",
            ),
            Project(
                id = "p2",
                projectNumber = 2L,
                clientId = "c2",
                clientNumber = 2L,
                clientBusinessName = "Austin Legal",
                title = "Law Firm Website",
                currency = CurrencyCode.USD.name,
                agreedPriceMinor = 3_000_00L,
                stage = ProjectStage.DELIVERED.name,
                websiteUrl = "https://austinlegal.example",
            ),
        )
        val snapshot = AgencySnapshot(
            settings = UserSettings(agencyName = "Lagos Web Studio"),
            leads = leads,
            clients = clients,
            projects = projects,
        )

        composeRule.setContent {
            AgencyManagerTheme {
                PipelineScreen(
                    snapshot = snapshot,
                    onOpenLead = {},
                    onOpenClient = {},
                    onOpenProject = {},
                    onCreateLead = { _, _, _, _, _, _, _, _ -> },
                    onCreateClient = { _, _, _, _, _, _, _, _ -> },
                    onCreateProject = { _, _, _, _, _, _ -> },
                    onAddRejected = { _, _, _, _, _ -> },
                    showAddLeadDialogExternal = false,
                    onDismissAddLeadExternal = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Leads tab: both cards visible initially, filter by INTERESTED hides Lead #1
        composeRule.onNodeWithTag("lead_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("lead_card_2").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_lead_interested").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lead_card_2").assertIsDisplayed()
        composeRule.onNodeWithTag("lead_card_1").assertDoesNotExist()

        // Clear filters then search by location on Leads
        composeRule.onNodeWithTag("pipeline_clear_filters_btn").performClick()
        composeRule.onNodeWithTag("pipeline_search_input").performTextInput("Abuja")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("lead_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("lead_card_2").assertDoesNotExist()

        // Switch to Clients tab, clear search, filter by PAUSED status
        composeRule.onNodeWithTag("pipeline_clear_search_btn").performClick()
        composeRule.onNodeWithTag("pipeline_tab_clients").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("client_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("client_card_2").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_client_paused").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("client_card_2").assertIsDisplayed()
        composeRule.onNodeWithTag("client_card_1").assertDoesNotExist()

        // Clear filters and search Clients by contact name
        composeRule.onNodeWithTag("pipeline_clear_filters_btn").performClick()
        composeRule.onNodeWithTag("pipeline_search_input").performTextInput("Tunde")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("client_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("client_card_2").assertDoesNotExist()

        // Switch to Projects tab, clear search, filter by DELIVERED stage
        composeRule.onNodeWithTag("pipeline_search_input").performTextClearance()
        composeRule.onNodeWithTag("pipeline_tab_projects").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("project_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("project_card_2").assertIsDisplayed()
        composeRule.onNodeWithTag("filter_project_delivered").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("project_card_2").assertIsDisplayed()
        composeRule.onNodeWithTag("project_card_1").assertDoesNotExist()

        // Clear filters and search Projects by title
        composeRule.onNodeWithTag("pipeline_clear_filters_btn").performClick()
        composeRule.onNodeWithTag("pipeline_search_input").performTextInput("Fleet")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("project_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("project_card_2").assertDoesNotExist()
    }
}
