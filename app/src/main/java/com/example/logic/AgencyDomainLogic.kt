package com.example.logic

import com.example.model.ActivityLog
import com.example.model.Client
import com.example.model.CurrencyCode
import com.example.model.DomainHostingRecord
import com.example.model.FollowUp
import com.example.model.Lead
import com.example.model.LeadStatus
import com.example.model.MessageTemplate
import com.example.model.PaymentRecord
import com.example.model.PaymentTransactionType
import com.example.model.Project
import com.example.model.ProjectStage
import com.example.model.RejectedProspect
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object PhoneNormalizer {
    private val countryDialCodes = mapOf(
        "nigeria" to "234",
        "united states" to "1",
        "usa" to "1",
        "canada" to "1",
        "united kingdom" to "44",
        "uk" to "44",
        "ghana" to "233",
        "kenya" to "254",
        "south africa" to "27",
        "germany" to "49",
        "france" to "33",
        "india" to "91",
    )

    fun defaultDialCodeForCountry(country: String): String =
        countryDialCodes[country.trim().lowercase(Locale.ROOT)] ?: "234"

    fun normalize(rawPhone: String, defaultCountry: String = "Nigeria"): String {
        val trimmed = rawPhone.trim()
        if (trimmed.isEmpty()) return ""
        val hasPlus = trimmed.startsWith("+")
        val digitsOnly = trimmed.filter { it.isDigit() }
        if (digitsOnly.isEmpty()) return ""

        if (hasPlus) return digitsOnly
        if (digitsOnly.startsWith("00") && digitsOnly.length > 4) {
            return digitsOnly.drop(2)
        }
        val dialCode = defaultDialCodeForCountry(defaultCountry)
        if (digitsOnly.startsWith("0") && digitsOnly.length >= 10) {
            return dialCode + digitsOnly.drop(1)
        }
        return digitsOnly
    }
}

sealed interface DuplicateCheckResult {
    data object NoDuplicate : DuplicateCheckResult
    data class DuplicateLeadFound(
        val existingLead: Lead,
        val reason: String,
    ) : DuplicateCheckResult

    data class DuplicateRejectedFound(
        val existingProspect: RejectedProspect,
        val reason: String,
    ) : DuplicateCheckResult
}

object DuplicateDetector {
    fun normalizeBusinessName(name: String): String =
        name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    fun checkLeadDuplicate(
        businessName: String,
        phoneNumber: String,
        defaultCountry: String,
        existingLeads: List<Lead>,
        rejectedProspects: List<RejectedProspect>,
        excludeLeadId: String? = null,
    ): DuplicateCheckResult {
        val normPhone = PhoneNormalizer.normalize(phoneNumber, defaultCountry)
        val normName = normalizeBusinessName(businessName)

        if (normPhone.isNotEmpty()) {
            existingLeads.firstOrNull { lead ->
                lead.id != excludeLeadId &&
                    (lead.normalizedPhone == normPhone ||
                        PhoneNormalizer.normalize(lead.phoneNumber, defaultCountry) == normPhone)
            }?.let { match ->
                return DuplicateCheckResult.DuplicateLeadFound(
                    existingLead = match,
                    reason = "Phone number matches Lead #${match.leadNumber} (${match.businessName}, ${match.phoneNumber})."
                )
            }

            rejectedProspects.firstOrNull { prospect ->
                val pNorm = prospect.normalizedPhone.ifBlank {
                    PhoneNormalizer.normalize(prospect.phoneNumber, defaultCountry)
                }
                pNorm.isNotEmpty() && pNorm == normPhone
            }?.let { match ->
                return DuplicateCheckResult.DuplicateRejectedFound(
                    existingProspect = match,
                    reason = "Phone number matches Rejected Prospect '${match.businessName}' (${match.reasonEnum.label})."
                )
            }
        }

        if (normName.isNotEmpty()) {
            existingLeads.firstOrNull { lead ->
                lead.id != excludeLeadId && normalizeBusinessName(lead.businessName) == normName
            }?.let { match ->
                return DuplicateCheckResult.DuplicateLeadFound(
                    existingLead = match,
                    reason = "Business name matches Lead #${match.leadNumber} (${match.businessName})."
                )
            }
        }

        return DuplicateCheckResult.NoDuplicate
    }
}

data class ClientFinancialSummary(
    val clientId: String,
    val clientNumber: Long,
    val currency: CurrencyCode,
    val agreedPriceMinor: Long,
    val totalDepositsMinor: Long,
    val totalAdditionalPaymentsMinor: Long,
    val totalRefundsMinor: Long,
    val totalAdjustmentsNetMinor: Long,
    val netPaidMinor: Long,
    val outstandingBalanceMinor: Long,
    val confirmedTransactionCount: Int,
)

data class CurrencyAggregate(
    val currency: CurrencyCode,
    val totalAgreedMinor: Long,
    val totalCollectedMinor: Long,
    val totalRefundedMinor: Long,
    val totalOutstandingMinor: Long,
    val clientCount: Int,
)

object AgencyCalculator {
    fun calculateClientSummary(
        client: Client,
        payments: List<PaymentRecord>,
    ): ClientFinancialSummary {
        val clientCurrency = client.currencyEnum
        val valid = payments.filter {
            it.clientId == client.id &&
                it.confirmed &&
                !it.reversed &&
                it.currencyEnum == clientCurrency
        }

        var deposits = 0L
        var additional = 0L
        var refunds = 0L
        var adjustmentsNet = 0L

        for (p in valid) {
            when (p.typeEnum) {
                PaymentTransactionType.DEPOSIT -> deposits += p.amountMinor
                PaymentTransactionType.ADDITIONAL_PAYMENT -> additional += p.amountMinor
                PaymentTransactionType.REFUND -> refunds += p.amountMinor
                PaymentTransactionType.ADJUSTMENT_CREDIT -> adjustmentsNet += p.amountMinor
                PaymentTransactionType.ADJUSTMENT_DEBIT -> adjustmentsNet -= p.amountMinor
            }
        }

        val netPaid = deposits + additional + adjustmentsNet - refunds
        val outstanding = client.agreedPriceMinor - netPaid

        return ClientFinancialSummary(
            clientId = client.id,
            clientNumber = client.clientNumber,
            currency = clientCurrency,
            agreedPriceMinor = client.agreedPriceMinor,
            totalDepositsMinor = deposits,
            totalAdditionalPaymentsMinor = additional,
            totalRefundsMinor = refunds,
            totalAdjustmentsNetMinor = adjustmentsNet,
            netPaidMinor = netPaid,
            outstandingBalanceMinor = outstanding,
            confirmedTransactionCount = valid.size,
        )
    }

    fun aggregateByCurrency(
        clients: List<Client>,
        payments: List<PaymentRecord>,
        startMillis: Long? = null,
        endMillis: Long? = null,
    ): Map<CurrencyCode, CurrencyAggregate> {
        val activeClients = clients.filter { !it.archived }
        val result = linkedMapOf<CurrencyCode, CurrencyAggregate>()

        for (currency in CurrencyCode.entries) {
            val currencyClients = activeClients.filter { it.currencyEnum == currency }
            val currencyPayments = payments.filter { p ->
                p.currencyEnum == currency &&
                    p.confirmed &&
                    !p.reversed &&
                    (startMillis == null || p.paymentDateMillis >= startMillis) &&
                    (endMillis == null || p.paymentDateMillis <= endMillis)
            }
            if (currencyClients.isEmpty() && currencyPayments.isEmpty()) continue

            var totalAgreed = 0L
            for (c in currencyClients) {
                totalAgreed += c.agreedPriceMinor
            }

            var collected = 0L
            var refunded = 0L
            for (p in currencyPayments) {
                when (p.typeEnum) {
                    PaymentTransactionType.DEPOSIT,
                    PaymentTransactionType.ADDITIONAL_PAYMENT,
                    PaymentTransactionType.ADJUSTMENT_CREDIT -> collected += p.amountMinor
                    PaymentTransactionType.REFUND -> refunded += p.amountMinor
                    PaymentTransactionType.ADJUSTMENT_DEBIT -> collected -= p.amountMinor
                }
            }

            // Outstanding balances are always computed across ALL valid client payments to stay exact
            val totalOutstanding = currencyClients.sumOf { c ->
                calculateClientSummary(c, payments).outstandingBalanceMinor
            }

            result[currency] = CurrencyAggregate(
                currency = currency,
                totalAgreedMinor = totalAgreed,
                totalCollectedMinor = collected - refunded,
                totalRefundedMinor = refunded,
                totalOutstandingMinor = totalOutstanding,
                clientCount = currencyClients.size,
            )
        }
        return result
    }

    fun formatMoney(minorUnits: Long, currency: CurrencyCode): String {
        val negative = minorUnits < 0
        val absMinor = abs(minorUnits)
        val major = absMinor / 100.0
        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = ','
            decimalSeparator = '.'
        }
        val formatter = DecimalFormat("#,##0.00", symbols)
        val prefix = if (negative) "-" else ""
        return "$prefix${currency.name} ${formatter.format(major)}"
    }

    fun parseMajorToMinor(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        val value = cleaned.toBigDecimalOrNull() ?: return null
        if (value.signum() < 0) return null
        return value.multiply(java.math.BigDecimal(100)).toLong()
    }
}

enum class FollowUpBucket {
    OVERDUE,
    DUE_TODAY,
    UPCOMING,
    COMPLETED
}

data class AgencyReportMetrics(
    val totalLeads: Int,
    val leadsContacted: Int,
    val interestedLeads: Int,
    val leadsConverted: Int,
    val lostLeads: Int,
    val totalClients: Int,
    val activeProjects: Int,
    val completedWebsites: Int,
    val currencyAggregates: Map<CurrencyCode, CurrencyAggregate>,
    val rejectedCount: Int,
)

object AgencyMetricsCalculator {
    fun startOfDayMillis(timeMillis: Long, timeZoneId: String): Long {
        val tz = TimeZone.getTimeZone(timeZoneId.ifBlank { "UTC" })
        val cal = Calendar.getInstance(tz).apply {
            this.timeInMillis = timeMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun endOfDayMillis(timeMillis: Long, timeZoneId: String): Long {
        val tz = TimeZone.getTimeZone(timeZoneId.ifBlank { "UTC" })
        val cal = Calendar.getInstance(tz).apply {
            this.timeInMillis = timeMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis
    }

    fun classifyFollowUp(
        followUp: FollowUp,
        nowMillis: Long = System.currentTimeMillis(),
        timeZoneId: String = "UTC",
    ): FollowUpBucket {
        if (followUp.completed) return FollowUpBucket.COMPLETED
        val todayStart = startOfDayMillis(nowMillis, timeZoneId)
        val todayEnd = endOfDayMillis(nowMillis, timeZoneId)
        return when {
            followUp.scheduledDateMillis < todayStart -> FollowUpBucket.OVERDUE
            followUp.scheduledDateMillis <= todayEnd -> FollowUpBucket.DUE_TODAY
            else -> FollowUpBucket.UPCOMING
        }
    }

    fun computeReport(
        leads: List<Lead>,
        clients: List<Client>,
        projects: List<Project>,
        payments: List<PaymentRecord>,
        rejectedProspects: List<RejectedProspect>,
        startMillis: Long? = null,
        endMillis: Long? = null,
    ): AgencyReportMetrics {
        val activeLeads = leads.filter { !it.archived }
        val filteredLeads = activeLeads.filter { lead ->
            val createdMs = lead.createdAt?.toDate()?.time ?: return@filter true
            (startMillis == null || createdMs >= startMillis) &&
                (endMillis == null || createdMs <= endMillis)
        }
        val activeClients = clients.filter { !it.archived }
        val activeProjectsList = projects.filter { !it.archived }

        val completedStages = setOf(ProjectStage.DELIVERED, ProjectStage.MAINTENANCE)
        val completedCount = activeProjectsList.count { it.stageEnum in completedStages }
        val inProgressCount = activeProjectsList.count { it.stageEnum !in completedStages }

        return AgencyReportMetrics(
            totalLeads = filteredLeads.size,
            leadsContacted = filteredLeads.size,
            interestedLeads = filteredLeads.count {
                it.statusEnum in setOf(
                    LeadStatus.INTERESTED,
                    LeadStatus.REQUESTED_PRICING,
                    LeadStatus.NEGOTIATING,
                    LeadStatus.AWAITING_PAYMENT,
                )
            },
            leadsConverted = filteredLeads.count {
                it.statusEnum == LeadStatus.WON || it.convertedClientNumber != null
            },
            lostLeads = filteredLeads.count {
                it.statusEnum == LeadStatus.LOST || it.statusEnum == LeadStatus.NOT_INTERESTED
            },
            totalClients = activeClients.size,
            activeProjects = inProgressCount,
            completedWebsites = completedCount,
            currencyAggregates = AgencyCalculator.aggregateByCurrency(
                clients = activeClients,
                payments = payments,
                startMillis = startMillis,
                endMillis = endMillis,
            ),
            rejectedCount = rejectedProspects.size,
        )
    }

    fun formatDate(millis: Long, pattern: String = "dd MMM yyyy", timeZoneId: String = "UTC"): String {
        val sdf = SimpleDateFormat(pattern.ifBlank { "dd MMM yyyy" }, Locale.getDefault())
        sdf.timeZone = TimeZone.getTimeZone(timeZoneId.ifBlank { "UTC" })
        return sdf.format(Date(millis))
    }

    fun formatDateTime(millis: Long, timeZoneId: String = "UTC"): String {
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
        sdf.timeZone = TimeZone.getTimeZone(timeZoneId.ifBlank { "UTC" })
        return sdf.format(Date(millis))
    }
}

sealed class SearchResultItem {
    data class LeadMatch(val lead: Lead) : SearchResultItem()
    data class ClientMatch(val client: Client) : SearchResultItem()
    data class ProjectMatch(val project: Project) : SearchResultItem()
    data class DomainMatch(val domain: DomainHostingRecord) : SearchResultItem()
    data class RejectedMatch(val prospect: RejectedProspect) : SearchResultItem()
}

object AgencyGlobalSearch {
    fun search(
        query: String,
        leads: List<Lead>,
        clients: List<Client>,
        projects: List<Project>,
        domains: List<DomainHostingRecord>,
        rejected: List<RejectedProspect>,
    ): List<SearchResultItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val qLower = q.lowercase(Locale.ROOT)
        val numQuery = q.removePrefix("#").toLongOrNull()
        val results = mutableListOf<SearchResultItem>()

        leads.filter { lead ->
            (numQuery != null && lead.leadNumber == numQuery) ||
                lead.businessName.lowercase(Locale.ROOT).contains(qLower) ||
                lead.phoneNumber.lowercase(Locale.ROOT).contains(qLower) ||
                lead.normalizedPhone.contains(q.filter { it.isDigit() }.ifEmpty { "__none__" }) ||
                lead.notes.lowercase(Locale.ROOT).contains(qLower)
        }.forEach { results.add(SearchResultItem.LeadMatch(it)) }

        clients.filter { client ->
            (numQuery != null && client.clientNumber == numQuery) ||
                client.businessName.lowercase(Locale.ROOT).contains(qLower) ||
                client.contactName.lowercase(Locale.ROOT).contains(qLower) ||
                client.phoneNumber.lowercase(Locale.ROOT).contains(qLower) ||
                client.notes.lowercase(Locale.ROOT).contains(qLower)
        }.forEach { results.add(SearchResultItem.ClientMatch(it)) }

        projects.filter { project ->
            (numQuery != null && project.projectNumber == numQuery) ||
                project.title.lowercase(Locale.ROOT).contains(qLower) ||
                project.clientBusinessName.lowercase(Locale.ROOT).contains(qLower) ||
                project.websiteUrl.lowercase(Locale.ROOT).contains(qLower) ||
                project.developmentNotes.lowercase(Locale.ROOT).contains(qLower) ||
                project.requirements.lowercase(Locale.ROOT).contains(qLower)
        }.forEach { results.add(SearchResultItem.ProjectMatch(it)) }

        domains.filter { domain ->
            domain.domainName.lowercase(Locale.ROOT).contains(qLower) ||
                domain.clientBusinessName.lowercase(Locale.ROOT).contains(qLower) ||
                domain.notes.lowercase(Locale.ROOT).contains(qLower)
        }.forEach { results.add(SearchResultItem.DomainMatch(it)) }

        rejected.filter { prospect ->
            prospect.businessName.lowercase(Locale.ROOT).contains(qLower) ||
                prospect.phoneNumber.lowercase(Locale.ROOT).contains(qLower) ||
                prospect.notes.lowercase(Locale.ROOT).contains(qLower)
        }.forEach { results.add(SearchResultItem.RejectedMatch(it)) }

        return results
    }
}

data class BackupImportPreview(
    val leadsToImport: List<Lead>,
    val clientsToImport: List<Client>,
    val projectsToImport: List<Project>,
    val paymentsToImport: List<PaymentRecord>,
    val followUpsToImport: List<FollowUp>,
    val templatesToImport: List<MessageTemplate>,
    val rejectedToImport: List<RejectedProspect>,
    val domainsToImport: List<DomainHostingRecord>,
    val conflicts: List<String>,
    val validationErrors: List<String>,
)

object AgencyBackupCodec {
    fun exportJson(
        leads: List<Lead>,
        clients: List<Client>,
        projects: List<Project>,
        payments: List<PaymentRecord>,
        followUps: List<FollowUp>,
        templates: List<MessageTemplate>,
        rejected: List<RejectedProspect>,
        domains: List<DomainHostingRecord>,
        activityLogs: List<ActivityLog>,
    ): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("exportedAtMillis", System.currentTimeMillis())

        root.put("leads", JSONArray().apply {
            leads.forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id)
                    put("leadNumber", l.leadNumber)
                    put("businessName", l.businessName)
                    put("mapsLink", l.mapsLink)
                    put("phoneNumber", l.phoneNumber)
                    put("normalizedPhone", l.normalizedPhone)
                    put("category", l.category)
                    put("services", l.services)
                    put("location", l.location)
                    put("notes", l.notes)
                    put("status", l.status)
                    put("latestUpdate", l.latestUpdate)
                    l.followUpDateMillis?.let { put("followUpDateMillis", it) }
                    l.convertedClientId?.let { put("convertedClientId", it) }
                    l.convertedClientNumber?.let { put("convertedClientNumber", it) }
                    put("archived", l.archived)
                })
            }
        })

        root.put("clients", JSONArray().apply {
            clients.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("clientNumber", c.clientNumber)
                    c.originalLeadId?.let { put("originalLeadId", it) }
                    c.originalLeadNumber?.let { put("originalLeadNumber", it) }
                    put("businessName", c.businessName)
                    put("contactName", c.contactName)
                    put("phoneNumber", c.phoneNumber)
                    put("normalizedPhone", c.normalizedPhone)
                    put("country", c.country)
                    put("currency", c.currency)
                    put("agreedPriceMinor", c.agreedPriceMinor)
                    put("paymentArrangement", c.paymentArrangement)
                    put("status", c.status)
                    put("conversionDateMillis", c.conversionDateMillis)
                    put("notes", c.notes)
                    put("archived", c.archived)
                })
            }
        })

        root.put("projects", JSONArray().apply {
            projects.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("projectNumber", p.projectNumber)
                    put("clientId", p.clientId)
                    put("clientNumber", p.clientNumber)
                    put("clientBusinessName", p.clientBusinessName)
                    put("title", p.title)
                    put("requirements", p.requirements)
                    put("currency", p.currency)
                    put("agreedPriceMinor", p.agreedPriceMinor)
                    p.startDateMillis?.let { put("startDateMillis", it) }
                    p.targetCompletionDateMillis?.let { put("targetCompletionDateMillis", it) }
                    put("stage", p.stage)
                    put("websiteUrl", p.websiteUrl)
                    put("developmentNotes", p.developmentNotes)
                    put("revisionHistory", p.revisionHistory)
                    put("deliveryNotes", p.deliveryNotes)
                    p.deliveredAtMillis?.let { put("deliveredAtMillis", it) }
                    put("archived", p.archived)
                })
            }
        })

        root.put("payments", JSONArray().apply {
            payments.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("clientId", p.clientId)
                    put("clientNumber", p.clientNumber)
                    put("clientBusinessName", p.clientBusinessName)
                    p.projectId?.let { put("projectId", it) }
                    p.projectNumber?.let { put("projectNumber", it) }
                    put("transactionType", p.transactionType)
                    put("currency", p.currency)
                    put("amountMinor", p.amountMinor)
                    put("paymentDateMillis", p.paymentDateMillis)
                    put("description", p.description)
                    put("confirmed", p.confirmed)
                    put("reversed", p.reversed)
                    put("reversalReason", p.reversalReason)
                })
            }
        })

        root.put("followUps", JSONArray().apply {
            followUps.forEach { f ->
                put(JSONObject().apply {
                    put("id", f.id)
                    put("targetType", f.targetType)
                    put("targetId", f.targetId)
                    put("targetNumber", f.targetNumber)
                    put("targetName", f.targetName)
                    put("scheduledDateMillis", f.scheduledDateMillis)
                    put("purpose", f.purpose)
                    put("notes", f.notes)
                    put("completed", f.completed)
                    f.completedAtMillis?.let { put("completedAtMillis", it) }
                })
            }
        })

        root.put("messageTemplates", JSONArray().apply {
            templates.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("category", t.category)
                    put("title", t.title)
                    put("body", t.body)
                })
            }
        })

        root.put("rejectedProspects", JSONArray().apply {
            rejected.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("businessName", r.businessName)
                    put("phoneNumber", r.phoneNumber)
                    put("normalizedPhone", r.normalizedPhone)
                    put("mapsLink", r.mapsLink)
                    put("reason", r.reason)
                    put("notes", r.notes)
                    r.originalLeadNumber?.let { put("originalLeadNumber", it) }
                })
            }
        })

        root.put("domainsHosting", JSONArray().apply {
            domains.forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id)
                    d.clientId?.let { put("clientId", it) }
                    d.clientNumber?.let { put("clientNumber", it) }
                    put("clientBusinessName", d.clientBusinessName)
                    put("domainName", d.domainName)
                    put("domainProvider", d.domainProvider)
                    d.domainRenewalDateMillis?.let { put("domainRenewalDateMillis", it) }
                    put("hostingProvider", d.hostingProvider)
                    d.hostingExpiryDateMillis?.let { put("hostingExpiryDateMillis", it) }
                    put("hostingCostMinor", d.hostingCostMinor)
                    put("hostingCurrency", d.hostingCurrency)
                    put("managementArrangement", d.managementArrangement)
                    put("notes", d.notes)
                })
            }
        })

        root.put("activityLogs", JSONArray().apply {
            activityLogs.forEach { a ->
                put(JSONObject().apply {
                    put("action", a.action)
                    put("entityType", a.entityType)
                    a.entityNumber?.let { put("entityNumber", it) }
                    put("entityLabel", a.entityLabel)
                    put("summary", a.summary)
                    put("previousValue", a.previousValue)
                    put("newValue", a.newValue)
                    put("occurredAtMillis", a.occurredAtMillis)
                })
            }
        })

        return root.toString(2)
    }

    fun previewImport(
        jsonString: String,
        existingLeads: List<Lead>,
        existingClients: List<Client>,
        existingProjects: List<Project>,
        defaultCountry: String,
    ): BackupImportPreview {
        val conflicts = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val leadsOut = mutableListOf<Lead>()
        val clientsOut = mutableListOf<Client>()
        val projectsOut = mutableListOf<Project>()
        val paymentsOut = mutableListOf<PaymentRecord>()
        val followUpsOut = mutableListOf<FollowUp>()
        val templatesOut = mutableListOf<MessageTemplate>()
        val rejectedOut = mutableListOf<RejectedProspect>()
        val domainsOut = mutableListOf<DomainHostingRecord>()

        val root = try {
            JSONObject(jsonString)
        } catch (e: Exception) {
            return BackupImportPreview(
                emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
                emptyList(), emptyList(), emptyList(), emptyList(),
                listOf("Invalid JSON format: ${e.message}")
            )
        }

        val existingLeadNumbers = existingLeads.map { it.leadNumber }.toSet()
        val existingLeadPhones = existingLeads.map { it.normalizedPhone }.toSet()
        val existingClientNumbers = existingClients.map { it.clientNumber }.toSet()
        val existingProjectNumbers = existingProjects.map { it.projectNumber }.toSet()

        root.optJSONArray("leads")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val num = obj.optLong("leadNumber", 0L)
                val name = obj.optString("businessName", "").trim()
                val phone = obj.optString("phoneNumber", "").trim()
                val normPhone = obj.optString("normalizedPhone", "").ifBlank {
                    PhoneNormalizer.normalize(phone, defaultCountry)
                }
                if (num < 1L || name.isBlank() || phone.isBlank()) {
                    errors.add("Lead at index $i is missing required leadNumber, businessName, or phoneNumber.")
                    continue
                }
                if (num in existingLeadNumbers) {
                    conflicts.add("Lead #$num ($name): Lead number already exists — skipped to protect numbering.")
                    continue
                }
                if (normPhone in existingLeadPhones) {
                    conflicts.add("Lead #$num ($name): Phone $phone matches an existing lead — skipped to avoid duplicate.")
                    continue
                }
                leadsOut.add(
                    Lead(
                        id = obj.optString("id", ""),
                        leadNumber = num,
                        businessName = name,
                        mapsLink = obj.optString("mapsLink", ""),
                        phoneNumber = phone,
                        normalizedPhone = normPhone,
                        category = obj.optString("category", ""),
                        services = obj.optString("services", ""),
                        location = obj.optString("location", ""),
                        notes = obj.optString("notes", ""),
                        status = LeadStatus.fromRaw(obj.optString("status")).name,
                        latestUpdate = obj.optString("latestUpdate", ""),
                        followUpDateMillis = if (obj.has("followUpDateMillis")) obj.optLong("followUpDateMillis") else null,
                        convertedClientId = obj.optString("convertedClientId", "").ifBlank { null },
                        convertedClientNumber = if (obj.has("convertedClientNumber")) obj.optLong("convertedClientNumber") else null,
                        archived = obj.optBoolean("archived", false),
                    )
                )
            }
        }

        root.optJSONArray("clients")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val num = obj.optLong("clientNumber", 0L)
                val name = obj.optString("businessName", "").trim()
                val phone = obj.optString("phoneNumber", "").trim()
                if (num < 1L || name.isBlank() || phone.isBlank()) {
                    errors.add("Client at index $i is missing required fields.")
                    continue
                }
                if (num in existingClientNumbers) {
                    conflicts.add("Client #$num ($name): Client number already exists — skipped.")
                    continue
                }
                clientsOut.add(
                    Client(
                        id = obj.optString("id", ""),
                        clientNumber = num,
                        originalLeadId = obj.optString("originalLeadId", "").ifBlank { null },
                        originalLeadNumber = if (obj.has("originalLeadNumber")) obj.optLong("originalLeadNumber") else null,
                        businessName = name,
                        contactName = obj.optString("contactName", ""),
                        phoneNumber = phone,
                        normalizedPhone = obj.optString("normalizedPhone", "").ifBlank {
                            PhoneNormalizer.normalize(phone, defaultCountry)
                        },
                        country = obj.optString("country", defaultCountry),
                        currency = CurrencyCode.fromRaw(obj.optString("currency")).name,
                        agreedPriceMinor = obj.optLong("agreedPriceMinor", 0L),
                        paymentArrangement = obj.optString("paymentArrangement", ""),
                        status = obj.optString("status", "ACTIVE"),
                        conversionDateMillis = obj.optLong("conversionDateMillis", System.currentTimeMillis()),
                        notes = obj.optString("notes", ""),
                        archived = obj.optBoolean("archived", false),
                    )
                )
            }
        }

        root.optJSONArray("projects")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val num = obj.optLong("projectNumber", 0L)
                val title = obj.optString("title", "").trim()
                val clientId = obj.optString("clientId", "").trim()
                if (num < 1L || title.isBlank() || clientId.isBlank()) {
                    errors.add("Project at index $i is missing required fields.")
                    continue
                }
                if (num in existingProjectNumbers) {
                    conflicts.add("Project #$num ($title): Project number already exists — skipped.")
                    continue
                }
                projectsOut.add(
                    Project(
                        id = obj.optString("id", ""),
                        projectNumber = num,
                        clientId = clientId,
                        clientNumber = obj.optLong("clientNumber", 1L),
                        clientBusinessName = obj.optString("clientBusinessName", ""),
                        title = title,
                        requirements = obj.optString("requirements", ""),
                        currency = CurrencyCode.fromRaw(obj.optString("currency")).name,
                        agreedPriceMinor = obj.optLong("agreedPriceMinor", 0L),
                        startDateMillis = if (obj.has("startDateMillis")) obj.optLong("startDateMillis") else null,
                        targetCompletionDateMillis = if (obj.has("targetCompletionDateMillis")) obj.optLong("targetCompletionDateMillis") else null,
                        stage = ProjectStage.fromRaw(obj.optString("stage")).name,
                        websiteUrl = obj.optString("websiteUrl", ""),
                        developmentNotes = obj.optString("developmentNotes", ""),
                        revisionHistory = obj.optString("revisionHistory", ""),
                        deliveryNotes = obj.optString("deliveryNotes", ""),
                        deliveredAtMillis = if (obj.has("deliveredAtMillis")) obj.optLong("deliveredAtMillis") else null,
                        archived = obj.optBoolean("archived", false),
                    )
                )
            }
        }

        root.optJSONArray("payments")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val clientId = obj.optString("clientId", "")
                val amt = obj.optLong("amountMinor", 0L)
                if (clientId.isBlank() || amt <= 0L) continue
                paymentsOut.add(
                    PaymentRecord(
                        id = obj.optString("id", ""),
                        clientId = clientId,
                        clientNumber = obj.optLong("clientNumber", 1L),
                        clientBusinessName = obj.optString("clientBusinessName", ""),
                        projectId = obj.optString("projectId", "").ifBlank { null },
                        projectNumber = if (obj.has("projectNumber")) obj.optLong("projectNumber") else null,
                        transactionType = PaymentTransactionType.fromRaw(obj.optString("transactionType")).name,
                        currency = CurrencyCode.fromRaw(obj.optString("currency")).name,
                        amountMinor = amt,
                        paymentDateMillis = obj.optLong("paymentDateMillis", System.currentTimeMillis()),
                        description = obj.optString("description", "Imported payment"),
                        confirmed = obj.optBoolean("confirmed", true),
                        reversed = obj.optBoolean("reversed", false),
                        reversalReason = obj.optString("reversalReason", ""),
                    )
                )
            }
        }

        return BackupImportPreview(
            leadsToImport = leadsOut,
            clientsToImport = clientsOut,
            projectsToImport = projectsOut,
            paymentsToImport = paymentsOut,
            followUpsToImport = followUpsOut,
            templatesToImport = templatesOut,
            rejectedToImport = rejectedOut,
            domainsToImport = domainsOut,
            conflicts = conflicts,
            validationErrors = errors,
        )
    }

    fun exportCsv(
        leads: List<Lead>,
        clients: List<Client>,
        projects: List<Project>,
        payments: List<PaymentRecord>,
    ): String {
        val sb = StringBuilder()
        fun esc(s: String): String = "\"${s.replace("\"", "\"\"")}\""

        sb.appendLine("=== LEADS ===")
        sb.appendLine("LeadNumber,BusinessName,Phone,Status,Category,Location,MapsLink,Archived")
        leads.sortedBy { it.leadNumber }.forEach {
            sb.appendLine("${it.leadNumber},${esc(it.businessName)},${esc(it.phoneNumber)},${esc(it.statusEnum.label)},${esc(it.category)},${esc(it.location)},${esc(it.mapsLink)},${it.archived}")
        }
        sb.appendLine()
        sb.appendLine("=== CLIENTS ===")
        sb.appendLine("ClientNumber,OriginalLeadNumber,BusinessName,ContactName,Phone,Country,Currency,AgreedPrice,Status")
        clients.sortedBy { it.clientNumber }.forEach {
            sb.appendLine("${it.clientNumber},${it.originalLeadNumber ?: ""},${esc(it.businessName)},${esc(it.contactName)},${esc(it.phoneNumber)},${esc(it.country)},${it.currency},${AgencyCalculator.formatMoney(it.agreedPriceMinor, it.currencyEnum)},${esc(it.statusEnum.label)}")
        }
        sb.appendLine()
        sb.appendLine("=== PROJECTS ===")
        sb.appendLine("ProjectNumber,ClientNumber,ClientBusinessName,Title,Stage,Currency,AgreedPrice,WebsiteUrl")
        projects.sortedBy { it.projectNumber }.forEach {
            sb.appendLine("${it.projectNumber},${it.clientNumber},${esc(it.clientBusinessName)},${esc(it.title)},${esc(it.stageEnum.label)},${it.currency},${AgencyCalculator.formatMoney(it.agreedPriceMinor, it.currencyEnum)},${esc(it.websiteUrl)}")
        }
        sb.appendLine()
        sb.appendLine("=== PAYMENTS ===")
        sb.appendLine("ClientNumber,ClientBusinessName,Type,Currency,Amount,Confirmed,Reversed,Description")
        payments.forEach {
            sb.appendLine("${it.clientNumber},${esc(it.clientBusinessName)},${esc(it.typeEnum.label)},${it.currency},${AgencyCalculator.formatMoney(it.amountMinor, it.currencyEnum)},${it.confirmed},${it.reversed},${esc(it.description)}")
        }
        return sb.toString()
    }
}
