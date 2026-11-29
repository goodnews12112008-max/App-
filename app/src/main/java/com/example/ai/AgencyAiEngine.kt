package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.logic.AgencyCalculator
import com.example.logic.AgencyMetricsCalculator
import com.example.logic.FollowUpBucket
import com.example.logic.PhoneNormalizer
import com.example.model.ActivityLog
import com.example.model.AssistantRole
import com.example.model.ChatMessage
import com.example.model.Client
import com.example.model.CurrencyCode
import com.example.model.DomainHostingRecord
import com.example.model.FollowUp
import com.example.model.Lead
import com.example.model.LeadStatus
import com.example.model.PaymentRecord
import com.example.model.PaymentTransactionType
import com.example.model.Project
import com.example.model.RejectedProspect
import com.example.model.UserSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.LiveGenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.GroundingMetadata
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class GroundingMode(val label: String, val subtitle: String) {
    DATABASE_ONLY("Database Only", "Strict snapshot"),
    GOOGLE_SEARCH("Google Search", "Live web research"),
    GOOGLE_MAPS("Google Maps", "Places & area data"),
}

data class GroundingCitation(
    val title: String,
    val url: String,
    val kind: String, // "Web" or "Maps"
)

object GroundingCitationParser {
    private val sourceLineRegex = Regex("""^•\s+\[(Web|Maps)]\s+(.+?)\s+—\s+(https?://\S+)$""")

    fun formatSourcesBlock(metadata: GroundingMetadata?): String {
        if (metadata == null) return ""
        val seenUrls = linkedSetOf<String>()
        val lines = mutableListOf<String>()
        metadata.groundingChunks.forEach { chunk ->
            chunk.web?.let { web ->
                val url = web.uri?.trim().orEmpty()
                if (url.startsWith("http") && seenUrls.add(url)) {
                    val label = web.title?.takeIf { it.isNotBlank() }
                        ?: web.domain?.takeIf { it.isNotBlank() }
                        ?: "Web Source"
                    lines += "• [Web] $label — $url"
                }
            }
            chunk.maps?.let { maps ->
                val url = maps.uri?.trim().orEmpty()
                if (url.startsWith("http") && seenUrls.add(url)) {
                    val label = maps.title?.takeIf { it.isNotBlank() } ?: "Google Maps Place"
                    lines += "• [Maps] $label — $url"
                }
            }
        }
        return if (lines.isEmpty()) "" else "\n\nSources:\n${lines.joinToString("\n")}"
    }

    fun extractCitations(messageText: String): List<GroundingCitation> {
        return messageText.lineSequence()
            .mapNotNull { line ->
                val match = sourceLineRegex.matchEntire(line.trim()) ?: return@mapNotNull null
                GroundingCitation(
                    kind = match.groupValues[1],
                    title = match.groupValues[2].trim(),
                    url = match.groupValues[3].trim(),
                )
            }
            .toList()
    }
}

data class AgencySnapshot(
    val settings: UserSettings = UserSettings(),
    val leads: List<Lead> = emptyList(),
    val clients: List<Client> = emptyList(),
    val projects: List<Project> = emptyList(),
    val payments: List<PaymentRecord> = emptyList(),
    val followUps: List<FollowUp> = emptyList(),
    val domains: List<DomainHostingRecord> = emptyList(),
    val rejected: List<RejectedProspect> = emptyList(),
    val activityLogs: List<ActivityLog> = emptyList(),
)

sealed class PendingConfirmationAction {
    data class ConvertLead(
        val lead: Lead,
        val suggestedCurrency: CurrencyCode,
    ) : PendingConfirmationAction()

    data class DeliverProject(
        val project: Project,
    ) : PendingConfirmationAction()

    data class RecordPayment(
        val client: Client,
        val transactionType: PaymentTransactionType,
        val amountMinor: Long,
        val description: String,
    ) : PendingConfirmationAction()
}

sealed class RecordsExecutionResult {
    data class Reply(
        val text: String,
        val pendingAction: PendingConfirmationAction? = null,
    ) : RecordsExecutionResult()

    data class UpdateLeadStatusRequest(
        val lead: Lead,
        val newStatus: LeadStatus,
        val note: String,
    ) : RecordsExecutionResult()
}

object RecordsCommandProcessor {
    private val readOnlyPhrases = listOf(
        "do not change anything",
        "don't change anything",
        "just show me",
        "read only",
        "only show",
    )

    fun isReadOnlyConstraint(input: String): Boolean {
        val lower = input.lowercase(Locale.ROOT)
        return readOnlyPhrases.any { lower.contains(it) }
    }

    fun tryExecuteDeterministic(
        input: String,
        snapshot: AgencySnapshot,
        nowMillis: Long = System.currentTimeMillis(),
    ): RecordsExecutionResult? {
        val trimmed = input.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val readOnly = isReadOnlyConstraint(trimmed)

        // 1. Update Lead X to <Status> (blocked if user explicitly requested read-only)
        val updateLeadRegex = Regex(
            """update\s+lead\s+#?(\d+)\s+(?:status\s+)?to\s+([a-zA-Z\s\-_]+)""",
            RegexOption.IGNORE_CASE
        )
        updateLeadRegex.find(trimmed)?.let { match ->
            if (readOnly) {
                return RecordsExecutionResult.Reply(
                    "Read-only instruction respected: no records were modified."
                )
            }
            val leadNum = match.groupValues[1].toLongOrNull()
            val statusRaw = match.groupValues[2].trim().trimEnd('.', '!')
            if (leadNum == null) return null
            val lead = snapshot.leads.firstOrNull { it.leadNumber == leadNum }
                ?: return RecordsExecutionResult.Reply("Lead $leadNum is not recorded in the database. No changes were made.")
            val targetStatus = parseExactLeadStatus(statusRaw)
                ?: return RecordsExecutionResult.Reply(
                    "Status '$statusRaw' is not a recognized lead status. Valid statuses: ${
                        LeadStatus.entries.joinToString(", ") { it.label }
                    }."
                )
            return RecordsExecutionResult.UpdateLeadStatusRequest(
                lead = lead,
                newStatus = targetStatus,
                note = "Status updated to ${targetStatus.label} via Records Manager."
            )
        }

        // 2. Direct Lead retrieval: "Give me Lead 48", "Show Lead 1", "Lead 48"
        val getLeadRegex = Regex(
            """(?:give\s+me|show(?:\s+me)?|get|find|open|view)?\s*lead\s+#?(\d+)\b""",
            RegexOption.IGNORE_CASE
        )
        getLeadRegex.find(trimmed)?.let { match ->
            // Avoid intercepting "convert lead 4" or "update lead 4"
            if (!lower.contains("convert") && !lower.contains("update") && !lower.contains("archive")) {
                val leadNum = match.groupValues[1].toLongOrNull() ?: return null
                val lead = snapshot.leads.firstOrNull { it.leadNumber == leadNum }
                return if (lead == null) {
                    RecordsExecutionResult.Reply("Lead $leadNum is not recorded in the database.")
                } else {
                    RecordsExecutionResult.Reply(formatLeadRecord(lead, snapshot))
                }
            }
        }

        // 3. How much has Client X paid? / Client X balance
        val clientPaidRegex = Regex(
            """how\s+much\s+has\s+client\s+#?(\d+)\s+paid|client\s+#?(\d+)\s+(?:balance|payments?|paid)""",
            RegexOption.IGNORE_CASE
        )
        clientPaidRegex.find(trimmed)?.let { match ->
            val clientNum = (match.groupValues[1].ifBlank { match.groupValues[2] }).toLongOrNull() ?: return null
            val client = snapshot.clients.firstOrNull { it.clientNumber == clientNum }
                ?: return RecordsExecutionResult.Reply("Client $clientNum is not recorded in the database.")
            val summary = AgencyCalculator.calculateClientSummary(client, snapshot.payments)
            val txList = snapshot.payments
                .filter { it.clientId == client.id }
                .sortedByDescending { it.paymentDateMillis }
            val sb = StringBuilder()
            sb.appendLine("Client #${client.clientNumber} (${client.businessName}) Financial Summary")
            sb.appendLine("Currency: ${summary.currency.name}")
            sb.appendLine("Agreed Price: ${AgencyCalculator.formatMoney(summary.agreedPriceMinor, summary.currency)}")
            sb.appendLine("Net Confirmed Paid: ${AgencyCalculator.formatMoney(summary.netPaidMinor, summary.currency)}")
            sb.appendLine("Outstanding Balance: ${AgencyCalculator.formatMoney(summary.outstandingBalanceMinor, summary.currency)}")
            sb.appendLine("Confirmed Transactions: ${summary.confirmedTransactionCount}")
            if (txList.isNotEmpty()) {
                sb.appendLine("Recorded Transactions:")
                txList.forEach { p ->
                    val statusTag = when {
                        p.reversed -> " [REVERSED: ${p.reversalReason}]"
                        !p.confirmed -> " [UNCONFIRMED]"
                        else -> ""
                    }
                    sb.appendLine("- ${AgencyMetricsCalculator.formatDate(p.paymentDateMillis, snapshot.settings.dateFormat, snapshot.settings.timeZone)}: ${p.typeEnum.label} ${AgencyCalculator.formatMoney(p.amountMinor, p.currencyEnum)} — ${p.description}$statusTag")
                }
            } else {
                sb.appendLine("No payments have been recorded for Client #${client.clientNumber}.")
            }
            return RecordsExecutionResult.Reply(sb.toString().trim())
        }

        // 4. Direct Client retrieval: "Show me Client 3", "Client 2"
        val getClientRegex = Regex(
            """(?:give\s+me|show(?:\s+me)?|get|find|open|view)?\s*client\s+#?(\d+)\b""",
            RegexOption.IGNORE_CASE
        )
        getClientRegex.find(trimmed)?.let { match ->
            if (!lower.contains("record payment") && !lower.contains("add payment")) {
                val clientNum = match.groupValues[1].toLongOrNull() ?: return null
                val client = snapshot.clients.firstOrNull { it.clientNumber == clientNum }
                return if (client == null) {
                    RecordsExecutionResult.Reply("Client $clientNum is not recorded in the database.")
                } else {
                    RecordsExecutionResult.Reply(formatClientRecord(client, snapshot))
                }
            }
        }

        // 5. Direct Project retrieval: "Show Project 1"
        val getProjectRegex = Regex(
            """(?:give\s+me|show(?:\s+me)?|get|find|open|view)?\s*project\s+#?(\d+)\b""",
            RegexOption.IGNORE_CASE
        )
        getProjectRegex.find(trimmed)?.let { match ->
            if (!lower.contains("deliver") && !lower.contains("mark")) {
                val projNum = match.groupValues[1].toLongOrNull() ?: return null
                val project = snapshot.projects.firstOrNull { it.projectNumber == projNum }
                return if (project == null) {
                    RecordsExecutionResult.Reply("Project $projNum is not recorded in the database.")
                } else {
                    RecordsExecutionResult.Reply(formatProjectRecord(project, snapshot))
                }
            }
        }

        // 6. Follow-ups queries: overdue / due today / upcoming
        if (lower.contains("overdue") && lower.contains("follow")) {
            val overdue = snapshot.followUps.filter {
                AgencyMetricsCalculator.classifyFollowUp(it, nowMillis, snapshot.settings.timeZone) == FollowUpBucket.OVERDUE
            }.sortedBy { it.scheduledDateMillis }
            return if (overdue.isEmpty()) {
                RecordsExecutionResult.Reply("You have 0 overdue follow-ups recorded.")
            } else {
                val sb = StringBuilder("Overdue Follow-ups (${overdue.size}):\n")
                overdue.forEach { f ->
                    sb.appendLine("- ${f.targetTypeEnum.label} #${f.targetNumber} (${f.targetName}) | Due: ${AgencyMetricsCalculator.formatDate(f.scheduledDateMillis, snapshot.settings.dateFormat, snapshot.settings.timeZone)} | Purpose: ${f.purpose}")
                }
                RecordsExecutionResult.Reply(sb.toString().trim())
            }
        }

        if ((lower.contains("due today") || lower.contains("today's follow")) && lower.contains("follow")) {
            val dueToday = snapshot.followUps.filter {
                AgencyMetricsCalculator.classifyFollowUp(it, nowMillis, snapshot.settings.timeZone) == FollowUpBucket.DUE_TODAY
            }.sortedBy { it.scheduledDateMillis }
            return if (dueToday.isEmpty()) {
                RecordsExecutionResult.Reply("You have 0 follow-ups due today.")
            } else {
                val sb = StringBuilder("Follow-ups Due Today (${dueToday.size}):\n")
                dueToday.forEach { f ->
                    sb.appendLine("- ${f.targetTypeEnum.label} #${f.targetNumber} (${f.targetName}) | Purpose: ${f.purpose}")
                }
                RecordsExecutionResult.Reply(sb.toString().trim())
            }
        }

        // 7. Find lead by phone number
        if (lower.contains("phone") && (lower.contains("find") || lower.contains("search") || lower.contains("lead"))) {
            val phoneCandidate = trimmed.filter { it.isDigit() || it == '+' }
            if (phoneCandidate.length >= 6) {
                val norm = PhoneNormalizer.normalize(phoneCandidate, snapshot.settings.defaultCountry)
                val matchingLeads = snapshot.leads.filter {
                    it.normalizedPhone == norm || it.phoneNumber.contains(phoneCandidate)
                }
                return if (matchingLeads.isEmpty()) {
                    RecordsExecutionResult.Reply("No saved lead matches phone number $phoneCandidate.")
                } else {
                    RecordsExecutionResult.Reply(
                        matchingLeads.joinToString("\n\n") { formatLeadRecord(it, snapshot) }
                    )
                }
            }
        }

        // 8. Lead filtered lists: "Show all interested leads", "leads awaiting payment", "leads contacted this month"
        if (lower.contains("interested leads") || (lower.contains("interested") && lower.contains("lead"))) {
            val matches = snapshot.leads.filter { !it.archived && it.statusEnum == LeadStatus.INTERESTED }
                .sortedBy { it.leadNumber }
            return formatLeadList("Interested Leads", matches)
        }
        if (lower.contains("awaiting payment") && lower.contains("lead")) {
            val matches = snapshot.leads.filter { !it.archived && it.statusEnum == LeadStatus.AWAITING_PAYMENT }
                .sortedBy { it.leadNumber }
            return formatLeadList("Leads Awaiting Payment", matches)
        }
        if (lower.contains("contacted this month") && lower.contains("lead")) {
            val tz = TimeZone.getTimeZone(snapshot.settings.timeZone.ifBlank { "UTC" })
            val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
            val currentYear = cal.get(Calendar.YEAR)
            val currentMonth = cal.get(Calendar.MONTH)
            val matches = snapshot.leads.filter { lead ->
                if (lead.archived) return@filter false
                val ts = lead.createdAt?.toDate()?.time ?: return@filter false
                val c = Calendar.getInstance(tz).apply { timeInMillis = ts }
                c.get(Calendar.YEAR) == currentYear && c.get(Calendar.MONTH) == currentMonth
            }.sortedBy { it.leadNumber }
            return formatLeadList("Leads Contacted This Month", matches)
        }

        // 9. Confirmation-gated high-risk requests
        val convertRegex = Regex("""convert\s+lead\s+#?(\d+)""", RegexOption.IGNORE_CASE)
        convertRegex.find(trimmed)?.let { match ->
            if (readOnly) {
                return RecordsExecutionResult.Reply("Read-only instruction respected: Lead was not converted.")
            }
            val leadNum = match.groupValues[1].toLongOrNull() ?: return null
            val lead = snapshot.leads.firstOrNull { it.leadNumber == leadNum }
                ?: return RecordsExecutionResult.Reply("Lead $leadNum is not recorded in the database.")
            if (lead.convertedClientNumber != null) {
                return RecordsExecutionResult.Reply("Lead #$leadNum (${lead.businessName}) is already converted to Client #${lead.convertedClientNumber}.")
            }
            return RecordsExecutionResult.Reply(
                text = "Converting Lead #$leadNum (${lead.businessName}) into a Client requires your explicit confirmation with agreed pricing and currency. Use the confirmation prompt below to proceed.",
                pendingAction = PendingConfirmationAction.ConvertLead(
                    lead = lead,
                    suggestedCurrency = snapshot.settings.currencyEnum,
                )
            )
        }

        val deliverRegex = Regex("""(?:mark|set)\s+project\s+#?(\d+)\s+(?:as\s+)?delivered""", RegexOption.IGNORE_CASE)
        deliverRegex.find(trimmed)?.let { match ->
            if (readOnly) {
                return RecordsExecutionResult.Reply("Read-only instruction respected: Project was not marked delivered.")
            }
            val projNum = match.groupValues[1].toLongOrNull() ?: return null
            val project = snapshot.projects.firstOrNull { it.projectNumber == projNum }
                ?: return RecordsExecutionResult.Reply("Project $projNum is not recorded in the database.")
            return RecordsExecutionResult.Reply(
                text = "Marking Project #$projNum (${project.title}) for Client #${project.clientNumber} as Delivered requires explicit owner confirmation. Confirm below to proceed.",
                pendingAction = PendingConfirmationAction.DeliverProject(project)
            )
        }

        return null
    }

    private fun parseExactLeadStatus(raw: String): LeadStatus? {
        val normalized = raw.trim().lowercase(Locale.ROOT)
        return LeadStatus.entries.firstOrNull {
            it.label.lowercase(Locale.ROOT) == normalized ||
                it.name.lowercase(Locale.ROOT).replace("_", " ") == normalized
        }
    }

    private fun formatLeadList(title: String, leads: List<Lead>): RecordsExecutionResult.Reply {
        if (leads.isEmpty()) {
            return RecordsExecutionResult.Reply("$title: 0 matching records.")
        }
        val sb = StringBuilder("$title (${leads.size}):\n")
        leads.forEach { l ->
            sb.appendLine("- Lead #${l.leadNumber}: ${l.businessName} | Phone: ${l.phoneNumber} | Status: ${l.statusEnum.label}")
        }
        return RecordsExecutionResult.Reply(sb.toString().trim())
    }

    fun formatLeadRecord(lead: Lead, snapshot: AgencySnapshot): String {
        val sb = StringBuilder()
        sb.appendLine("Lead #${lead.leadNumber} — ${lead.businessName}")
        sb.appendLine("Status: ${lead.statusEnum.label}${if (lead.archived) " (Archived)" else ""}")
        sb.appendLine("Phone: ${lead.phoneNumber}")
        if (lead.mapsLink.isNotBlank()) sb.appendLine("Google Maps: ${lead.mapsLink}")
        if (lead.category.isNotBlank()) sb.appendLine("Category: ${lead.category}")
        if (lead.services.isNotBlank()) sb.appendLine("Services: ${lead.services}")
        if (lead.location.isNotBlank()) sb.appendLine("Location: ${lead.location}")
        val addedMs = lead.createdAt?.toDate()?.time
        if (addedMs != null) {
            sb.appendLine("Date Added: ${AgencyMetricsCalculator.formatDate(addedMs, snapshot.settings.dateFormat, snapshot.settings.timeZone)}")
        }
        if (lead.latestUpdate.isNotBlank()) sb.appendLine("Latest Update: ${lead.latestUpdate}")
        lead.followUpDateMillis?.let {
            sb.appendLine("Follow-up Date: ${AgencyMetricsCalculator.formatDate(it, snapshot.settings.dateFormat, snapshot.settings.timeZone)}")
        }
        lead.convertedClientNumber?.let {
            sb.appendLine("Converted To: Client #$it")
        }
        if (lead.notes.isNotBlank()) sb.appendLine("Notes: ${lead.notes}")

        val history = snapshot.activityLogs
            .filter { it.entityType == "LEAD" && it.entityId == lead.id }
            .sortedByDescending { it.occurredAtMillis }
        if (history.isNotEmpty()) {
            sb.appendLine("Activity History:")
            history.take(8).forEach { h ->
                sb.appendLine("- [${AgencyMetricsCalculator.formatDateTime(h.occurredAtMillis, snapshot.settings.timeZone)}] ${h.summary}")
            }
        }
        return sb.toString().trim()
    }

    fun formatClientRecord(client: Client, snapshot: AgencySnapshot): String {
        val summary = AgencyCalculator.calculateClientSummary(client, snapshot.payments)
        val projects = snapshot.projects.filter { it.clientId == client.id }.sortedBy { it.projectNumber }
        val sb = StringBuilder()
        sb.appendLine("Client #${client.clientNumber} — ${client.businessName}")
        client.originalLeadNumber?.let { sb.appendLine("Original Lead: Lead #$it") }
        if (client.contactName.isNotBlank()) sb.appendLine("Contact Name: ${client.contactName}")
        sb.appendLine("Phone: ${client.phoneNumber}")
        sb.appendLine("Country: ${client.country} | Currency: ${client.currencyEnum.name}")
        sb.appendLine("Status: ${client.statusEnum.label}")
        sb.appendLine("Agreed Price: ${AgencyCalculator.formatMoney(summary.agreedPriceMinor, summary.currency)}")
        sb.appendLine("Amount Paid: ${AgencyCalculator.formatMoney(summary.netPaidMinor, summary.currency)}")
        sb.appendLine("Outstanding Balance: ${AgencyCalculator.formatMoney(summary.outstandingBalanceMinor, summary.currency)}")
        if (client.paymentArrangement.isNotBlank()) sb.appendLine("Payment Arrangement: ${client.paymentArrangement}")
        sb.appendLine("Conversion Date: ${AgencyMetricsCalculator.formatDate(client.conversionDateMillis, snapshot.settings.dateFormat, snapshot.settings.timeZone)}")
        if (client.notes.isNotBlank()) sb.appendLine("Notes: ${client.notes}")
        if (projects.isNotEmpty()) {
            sb.appendLine("Linked Projects: ${projects.joinToString(", ") { "Project #${it.projectNumber} (${it.title} - ${it.stageEnum.label})" }}")
        }
        return sb.toString().trim()
    }

    fun formatProjectRecord(project: Project, snapshot: AgencySnapshot): String {
        val sb = StringBuilder()
        sb.appendLine("Project #${project.projectNumber} — ${project.title}")
        sb.appendLine("Client: Client #${project.clientNumber} (${project.clientBusinessName})")
        sb.appendLine("Stage: ${project.stageEnum.label}")
        sb.appendLine("Agreed Price: ${AgencyCalculator.formatMoney(project.agreedPriceMinor, project.currencyEnum)}")
        if (project.websiteUrl.isNotBlank()) sb.appendLine("Website URL: ${project.websiteUrl}")
        if (project.requirements.isNotBlank()) sb.appendLine("Requirements: ${project.requirements}")
        if (project.developmentNotes.isNotBlank()) sb.appendLine("Development Notes: ${project.developmentNotes}")
        if (project.deliveryNotes.isNotBlank()) sb.appendLine("Delivery Notes: ${project.deliveryNotes}")
        return sb.toString().trim()
    }
}

class AgencyAiService {
    private val companionSystemInstruction = content {
        text(
            """
            You are Agency Companion, the strategic business advisor for a website development agency owner.
            CRITICAL RULES:
            1. You are strictly READ-ONLY. Never claim you created, edited, converted, paid, or deleted any database record.
            2. If the user asks to create, update, convert, record payment, or delete a record, explicitly instruct them to use the Agency Records Manager assistant (and do not pretend the change occurred).
            3. NEVER invent leads, clients, project numbers, payments, balances, phone numbers, or events.
            4. Only cite internal records, figures, and balances explicitly provided in the VERIFIED DATABASE SNAPSHOT below. If an internal record is not in the snapshot, clearly say it is not recorded.
            5. When Google Search or Google Maps tools are enabled, you may enrich strategic answers, competitor insights, or local prospect research with verified live web or Google Maps results while keeping internal agency numbers 100% factual.
            6. Never combine NGN, USD, GBP, and EUR into one total. Keep each currency separate.
            7. Be concise, practical, sharp, and professional.
            """.trimIndent()
        )
    }

    private val companionModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = companionSystemInstruction,
        )
    }

    private val companionSearchModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-hydrogen",
            tools = listOf(Tool.googleSearch()),
            systemInstruction = companionSystemInstruction,
        )
    }

    private val companionMapsModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-hydrogen",
            tools = listOf(Tool.googleMaps()),
            systemInstruction = companionSystemInstruction,
        )
    }

    private val audioModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-hydrogen",
        )
    }

    private val intentSchema = Schema.obj(
        properties = mapOf(
            "intent" to Schema.enumeration(
                values = listOf(
                    "GET_LEAD",
                    "GET_CLIENT",
                    "GET_PROJECT",
                    "LIST_LEADS_BY_STATUS",
                    "LIST_OVERDUE_FOLLOWUPS",
                    "CLIENT_FINANCIAL_SUMMARY",
                    "UPDATE_LEAD_STATUS",
                    "CLARIFY",
                    "ANSWER_FROM_CONTEXT"
                ),
                description = "Exact action or query requested by the owner"
            ),
            "recordNumber" to Schema.integer(description = "Lead, Client, or Project number if requested", nullable = true),
            "leadStatus" to Schema.string(description = "Target lead status if updating a lead", nullable = true),
            "answerText" to Schema.string(description = "Concise, factual answer using ONLY the verified database snapshot. Never invent records.")
        ),
        optionalProperties = listOf("recordNumber", "leadStatus")
    )

    private val recordsModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = intentSchema
            },
            systemInstruction = content {
                text(
                    """
                    You are Agency Records Manager. Follow instructions literally and strictly.
                    NEVER fabricate leads, clients, numbers, phone numbers, prices, payments, or history.
                    If a requested record is not in the VERIFIED DATABASE SNAPSHOT, state clearly that it is not recorded.
                    If the user says "Do not change anything" or asks only for info, set intent to a read intent or ANSWER_FROM_CONTEXT.
                    If an instruction is genuinely ambiguous, set intent to CLARIFY and ask one short clarification question.
                    """.trimIndent()
                )
            }
        )
    }

    suspend fun askCompanion(
        userMessage: String,
        history: List<ChatMessage>,
        snapshot: AgencySnapshot,
        groundingMode: GroundingMode = GroundingMode.DATABASE_ONLY,
    ): Result<String> {
        val lower = userMessage.lowercase(Locale.ROOT)
        val mutationKeywords = listOf(
            "add lead", "create lead", "update lead", "delete ", "convert lead",
            "record payment", "mark project", "mark delivered", "archive lead"
        )
        if (mutationKeywords.any { lower.contains(it) }) {
            return Result.success(
                "Agency Companion is advisory-only and cannot modify database records. Please switch to the Agency Records Manager tab to execute record updates or confirmations safely."
            )
        }

        val activeModel = when (groundingMode) {
            GroundingMode.DATABASE_ONLY -> companionModel
            GroundingMode.GOOGLE_SEARCH -> companionSearchModel
            GroundingMode.GOOGLE_MAPS -> companionMapsModel
        }

        val contextBlock = buildGroundedContext(snapshot)
        val chatHistory = history.takeLast(8).map { msg ->
            content(if (msg.sender == "USER") "user" else "model") { text(msg.text) }
        }
        val prompt = """
            VERIFIED DATABASE SNAPSHOT (Single Source of Truth):
            $contextBlock

            GROUNDING MODE: ${groundingMode.label}

            OWNER QUESTION:
            $userMessage
        """.trimIndent()

        return try {
            val response = withTimeout(60_000L) {
                activeModel.startChat(history = chatHistory).sendMessage(prompt)
            }
            val reply = response.text?.trim()
            if (reply.isNullOrBlank()) {
                Result.failure(IllegalStateException("AI model returned an empty response."))
            } else {
                val sourcesSuffix = if (groundingMode != GroundingMode.DATABASE_ONLY) {
                    GroundingCitationParser.formatSourcesBlock(response.candidates.firstOrNull()?.groundingMetadata)
                } else {
                    ""
                }
                Result.success(reply + sourcesSuffix)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Companion AI timed out", e)
            Result.failure(IllegalStateException("Companion request timed out after 60 seconds. Your business records remain unaffected."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Companion AI failed", e)
            Result.failure(e)
        }
    }

    suspend fun transcribeAudio(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4",
        instruction: String = "Transcribe this voice recording verbatim and cleanly with proper punctuation. Output only the transcript text.",
    ): Result<String> {
        return try {
            val response = withTimeout(60_000L) {
                audioModel.generateContent(
                    content {
                        inlineData(audioBytes, mimeType)
                        text(instruction)
                    }
                )
            }
            val transcript = response.text?.trim()
            if (transcript.isNullOrBlank()) {
                Result.failure(IllegalStateException("No speech could be transcribed from the recording."))
            } else {
                Result.success(transcript)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Audio transcription timed out", e)
            Result.failure(IllegalStateException("Audio transcription timed out after 60 seconds."))
        } catch (e: QuotaExceededException) {
            Log.e(TAG, "Audio transcription quota exceeded", e)
            Result.failure(IllegalStateException("Quota exceeded for AI transcription. Please try again shortly."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Audio transcription failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateConceptImage(
        prompt: String,
        aspectRatio: AspectRatio = AspectRatio.LANDSCAPE_16x9,
    ): Result<Bitmap> {
        val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(aspectRatio)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )
        return try {
            val bitmap = withTimeout(60_000L) {
                val response = model.generateContent(prompt)
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("No image was returned by gemini-nano-banana-2.1."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Image generation timed out", e)
            Result.failure(IllegalStateException("Image generation timed out after 60 seconds."))
        } catch (e: QuotaExceededException) {
            Log.e(TAG, "Image generation quota exceeded", e)
            Result.failure(IllegalStateException("Image generation requires the Firebase Blaze plan or hit a rate limit: ${e.localizedMessage}"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun editConceptImage(
        inputBitmap: Bitmap,
        instruction: String,
        aspectRatio: AspectRatio = AspectRatio.LANDSCAPE_16x9,
    ): Result<Bitmap> {
        val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(aspectRatio)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
        )
        return try {
            val bitmap = withTimeout(60_000L) {
                val response = model.generateContent(
                    content {
                        image(inputBitmap)
                        text(instruction)
                    }
                )
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("No edited image was returned by gemini-nano-banana-2.1."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Image editing timed out", e)
            Result.failure(IllegalStateException("Image editing timed out after 60 seconds."))
        } catch (e: QuotaExceededException) {
            Log.e(TAG, "Image editing quota exceeded", e)
            Result.failure(IllegalStateException("Image editing requires the Firebase Blaze plan or hit a rate limit: ${e.localizedMessage}"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image editing failed", e)
            Result.failure(e)
        }
    }

    @OptIn(PublicPreviewAPI::class)
    fun createLiveVoiceModel(snapshot: AgencySnapshot): LiveGenerativeModel {
        val contextBlock = buildGroundedContext(snapshot)
        return Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
            modelName = "gemini-3.1-flash-live-preview",
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
            },
            systemInstruction = content {
                text(
                    """
                    You are Agency Companion speaking live by voice with the website development agency owner.
                    Speak clearly, concisely, and naturally.
                    CRITICAL RULES:
                    - You are strictly read-only. Never claim you modified, created, converted, paid, or deleted any record.
                    - Only quote figures, leads, clients, projects, or follow-ups from this VERIFIED DATABASE SNAPSHOT.
                    - Never combine different currencies (NGN, USD, GBP, EUR).

                    VERIFIED DATABASE SNAPSHOT:
                    $contextBlock
                    """.trimIndent()
                )
            }
        )
    }

    suspend fun processRecordsQueryWithAi(
        userMessage: String,
        snapshot: AgencySnapshot,
    ): Result<RecordsExecutionResult> {
        // Always check deterministic engine first so exact queries never fail or hallucinate
        RecordsCommandProcessor.tryExecuteDeterministic(userMessage, snapshot)?.let { deterministic ->
            return Result.success(deterministic)
        }

        val contextBlock = buildGroundedContext(snapshot)
        val prompt = """
            VERIFIED DATABASE SNAPSHOT:
            $contextBlock

            OWNER INSTRUCTION:
            $userMessage
        """.trimIndent()

        return try {
            val response = withTimeout(60_000L) {
                recordsModel.generateContent(prompt)
            }
            val jsonText = response.text
                ?: return Result.failure(IllegalStateException("Records Manager AI returned an empty response."))
            val json = JSONObject(jsonText)
            val intent = json.optString("intent", "ANSWER_FROM_CONTEXT")
            val num = if (json.has("recordNumber") && !json.isNull("recordNumber")) json.optLong("recordNumber", 0L) else 0L
            val readOnly = RecordsCommandProcessor.isReadOnlyConstraint(userMessage)

            val result: RecordsExecutionResult = when (intent) {
                "GET_LEAD" -> {
                    val lead = snapshot.leads.firstOrNull { it.leadNumber == num }
                    if (lead == null) RecordsExecutionResult.Reply("Lead $num is not recorded in the database.")
                    else RecordsExecutionResult.Reply(RecordsCommandProcessor.formatLeadRecord(lead, snapshot))
                }
                "GET_CLIENT", "CLIENT_FINANCIAL_SUMMARY" -> {
                    val client = snapshot.clients.firstOrNull { it.clientNumber == num }
                    if (client == null) RecordsExecutionResult.Reply("Client $num is not recorded in the database.")
                    else RecordsExecutionResult.Reply(RecordsCommandProcessor.formatClientRecord(client, snapshot))
                }
                "GET_PROJECT" -> {
                    val proj = snapshot.projects.firstOrNull { it.projectNumber == num }
                    if (proj == null) RecordsExecutionResult.Reply("Project $num is not recorded in the database.")
                    else RecordsExecutionResult.Reply(RecordsCommandProcessor.formatProjectRecord(proj, snapshot))
                }
                "UPDATE_LEAD_STATUS" -> {
                    if (readOnly) {
                        RecordsExecutionResult.Reply("Read-only instruction respected: no records were modified.")
                    } else {
                        val lead = snapshot.leads.firstOrNull { it.leadNumber == num }
                        val statusRaw = json.optString("leadStatus", "")
                        if (lead == null) {
                            RecordsExecutionResult.Reply("Lead $num is not recorded in the database.")
                        } else {
                            val parsed = LeadStatus.fromRaw(statusRaw)
                            RecordsExecutionResult.UpdateLeadStatusRequest(
                                lead = lead,
                                newStatus = parsed,
                                note = "Updated via Records Manager"
                            )
                        }
                    }
                }
                else -> RecordsExecutionResult.Reply(
                    json.optString("answerText", "Information is not recorded.")
                )
            }
            Result.success(result)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Records AI timed out", e)
            Result.failure(IllegalStateException("Records Manager AI timed out. Use exact commands like 'Give me Lead 1' or the Records tabs directly."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Records AI failed", e)
            Result.failure(e)
        }
    }

    fun buildGroundedContext(snapshot: AgencySnapshot): String {
        val report = AgencyMetricsCalculator.computeReport(
            leads = snapshot.leads,
            clients = snapshot.clients,
            projects = snapshot.projects,
            payments = snapshot.payments,
            rejectedProspects = snapshot.rejected,
        )
        val sb = StringBuilder()
        sb.appendLine("Agency: ${snapshot.settings.agencyName} | Default Country: ${snapshot.settings.defaultCountry} | Default Currency: ${snapshot.settings.defaultCurrency}")
        sb.appendLine("Totals: Leads=${report.totalLeads}, Interested=${report.interestedLeads}, Converted=${report.leadsConverted}, Clients=${report.totalClients}, ActiveProjects=${report.activeProjects}, CompletedWebsites=${report.completedWebsites}, Rejected=${report.rejectedCount}")
        sb.appendLine("Financials by Currency (NEVER combine currencies):")
        if (report.currencyAggregates.isEmpty()) {
            sb.appendLine("- No recorded client financials yet.")
        } else {
            report.currencyAggregates.values.forEach { agg ->
                sb.appendLine("- ${agg.currency.name}: Agreed=${AgencyCalculator.formatMoney(agg.totalAgreedMinor, agg.currency)}, Collected=${AgencyCalculator.formatMoney(agg.totalCollectedMinor, agg.currency)}, Outstanding=${AgencyCalculator.formatMoney(agg.totalOutstandingMinor, agg.currency)}")
            }
        }
        sb.appendLine("Leads (${snapshot.leads.size}):")
        snapshot.leads.sortedBy { it.leadNumber }.take(50).forEach { l ->
            sb.appendLine("- Lead #${l.leadNumber}: ${l.businessName} | Phone=${l.phoneNumber} | Status=${l.statusEnum.label} | Archived=${l.archived}${if (l.latestUpdate.isNotBlank()) " | Update=${l.latestUpdate}" else ""}")
        }
        sb.appendLine("Clients (${snapshot.clients.size}):")
        snapshot.clients.sortedBy { it.clientNumber }.take(50).forEach { c ->
            val sum = AgencyCalculator.calculateClientSummary(c, snapshot.payments)
            sb.appendLine("- Client #${c.clientNumber}: ${c.businessName} | OrigLead=${c.originalLeadNumber ?: "none"} | Agreed=${AgencyCalculator.formatMoney(sum.agreedPriceMinor, sum.currency)} | Paid=${AgencyCalculator.formatMoney(sum.netPaidMinor, sum.currency)} | Balance=${AgencyCalculator.formatMoney(sum.outstandingBalanceMinor, sum.currency)}")
        }
        sb.appendLine("Projects (${snapshot.projects.size}):")
        snapshot.projects.sortedBy { it.projectNumber }.take(50).forEach { p ->
            sb.appendLine("- Project #${p.projectNumber}: ${p.title} | Client #${p.clientNumber} (${p.clientBusinessName}) | Stage=${p.stageEnum.label}")
        }
        val openFollowUps = snapshot.followUps.filter { !it.completed }.sortedBy { it.scheduledDateMillis }
        sb.appendLine("Open Follow-ups (${openFollowUps.size}):")
        openFollowUps.take(30).forEach { f ->
            val bucket = AgencyMetricsCalculator.classifyFollowUp(f, System.currentTimeMillis(), snapshot.settings.timeZone)
            sb.appendLine("- [${bucket.name}] ${f.targetTypeEnum.label} #${f.targetNumber} (${f.targetName}) on ${AgencyMetricsCalculator.formatDate(f.scheduledDateMillis, snapshot.settings.dateFormat, snapshot.settings.timeZone)}: ${f.purpose}")
        }
        return sb.toString()
    }

    private companion object {
        const val TAG = "AgencyAiService"
    }
}
