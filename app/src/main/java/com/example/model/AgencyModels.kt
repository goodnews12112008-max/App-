package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CurrencyCode(val symbol: String, val displayName: String) {
    NGN("₦", "Nigerian Naira (NGN)"),
    USD("$", "US Dollar (USD)"),
    GBP("£", "British Pound (GBP)"),
    EUR("€", "Euro (EUR)");

    companion object {
        fun fromRaw(raw: String?): CurrencyCode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NGN
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System Default"),
    LIGHT("Light Mode"),
    DARK("Dark Mode");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: SYSTEM
    }
}

enum class LeadStatus(val label: String) {
    CONTACTED("Contacted"),
    AWAITING_RESPONSE("Awaiting response"),
    RESPONDED("Responded"),
    INTERESTED("Interested"),
    REQUESTED_PRICING("Requested pricing"),
    NEGOTIATING("Negotiating"),
    AWAITING_PAYMENT("Awaiting payment"),
    WON("Won"),
    LOST("Lost"),
    NOT_INTERESTED("Not interested"),
    FOLLOW_UP_REQUIRED("Follow-up required");

    companion object {
        fun fromRaw(raw: String?): LeadStatus {
            val cleaned = raw?.trim()?.replace(" ", "_")?.replace("-", "_")
            return entries.firstOrNull {
                it.name.equals(cleaned, ignoreCase = true) ||
                    it.label.equals(raw?.trim(), ignoreCase = true)
            } ?: CONTACTED
        }
    }
}

enum class ClientStatus(val label: String) {
    ACTIVE("Active"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    ARCHIVED("Archived");

    companion object {
        fun fromRaw(raw: String?): ClientStatus =
            entries.firstOrNull {
                it.name.equals(raw?.trim(), ignoreCase = true) ||
                    it.label.equals(raw?.trim(), ignoreCase = true)
            } ?: ACTIVE
    }
}

enum class ProjectStage(val label: String) {
    AWAITING_PAYMENT("Awaiting payment"),
    AWAITING_MATERIALS("Awaiting materials"),
    PROJECT_STARTED("Project started"),
    IN_DEVELOPMENT("In development"),
    INTERNAL_TESTING("Internal testing"),
    CLIENT_REVIEW("Client review"),
    REVISIONS("Revisions"),
    READY_FOR_DELIVERY("Ready for delivery"),
    DELIVERED("Delivered"),
    MAINTENANCE("Maintenance");

    companion object {
        fun fromRaw(raw: String?): ProjectStage {
            val cleaned = raw?.trim()?.replace(" ", "_")?.replace("-", "_")
            return entries.firstOrNull {
                it.name.equals(cleaned, ignoreCase = true) ||
                    it.label.equals(raw?.trim(), ignoreCase = true)
            } ?: AWAITING_PAYMENT
        }
    }
}

enum class PaymentTransactionType(val label: String, val addsToPaid: Boolean) {
    DEPOSIT("Deposit", true),
    ADDITIONAL_PAYMENT("Additional payment", true),
    REFUND("Refund", false),
    ADJUSTMENT_CREDIT("Credit adjustment", true),
    ADJUSTMENT_DEBIT("Debit adjustment", false);

    companion object {
        fun fromRaw(raw: String?): PaymentTransactionType =
            entries.firstOrNull {
                it.name.equals(raw?.trim(), ignoreCase = true) ||
                    it.label.equals(raw?.trim(), ignoreCase = true)
            } ?: ADDITIONAL_PAYMENT
    }
}

enum class FollowUpTargetType(val label: String) {
    LEAD("Lead"),
    CLIENT("Client");

    companion object {
        fun fromRaw(raw: String?): FollowUpTargetType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: LEAD
    }
}

enum class MessageCategory(val label: String) {
    FIRST_CONTACT("First contact"),
    FOLLOW_UP("Follow-up"),
    PRICING("Pricing"),
    OBJECTIONS("Objections"),
    NEGOTIATION("Negotiation"),
    PAYMENT("Payment"),
    CLIENT_UPDATES("Client updates"),
    PROJECT_DELIVERY("Project delivery");

    companion object {
        fun fromRaw(raw: String?): MessageCategory {
            val cleaned = raw?.trim()?.replace(" ", "_")?.replace("-", "_")
            return entries.firstOrNull {
                it.name.equals(cleaned, ignoreCase = true) ||
                    it.label.equals(raw?.trim(), ignoreCase = true)
            } ?: FIRST_CONTACT
        }
    }
}

enum class RejectionReason(val label: String) {
    ALREADY_HAS_WEBSITE("Already has a website"),
    DUPLICATE("Duplicate"),
    WRONG_NUMBER("Wrong number"),
    NOT_INTERESTED("Not interested"),
    OUTSIDE_TARGET_MARKET("Outside target market"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): RejectionReason {
            val cleaned = raw?.trim()?.replace(" ", "_")?.replace("-", "_")
            return entries.firstOrNull {
                it.name.equals(cleaned, ignoreCase = true) ||
                    it.label.equals(raw?.trim(), ignoreCase = true)
            } ?: OTHER
        }
    }
}

enum class AssistantRole(val defaultTitle: String) {
    COMPANION("Agency Companion"),
    RECORDS_MANAGER("Agency Records Manager");

    companion object {
        fun fromRaw(raw: String?): AssistantRole =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: COMPANION
    }
}

enum class ChatSender {
    USER,
    ASSISTANT,
    SYSTEM_ERROR;

    companion object {
        fun fromRaw(raw: String?): ChatSender =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ASSISTANT
    }
}

@Keep
@IgnoreExtraProperties
data class UserSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val agencyName: String = "My Web Agency",
    val defaultCountry: String = "Nigeria",
    val defaultCurrency: String = CurrencyCode.NGN.name,
    val timeZone: String = "Africa/Lagos",
    val dateFormat: String = "dd MMM yyyy",
    val themeMode: String = ThemeMode.SYSTEM.name,
    val companionName: String = "Agency Companion",
    val recordsManagerName: String = "Agency Records Manager",
    val showDashboardFinancials: Boolean = true,
    val showFollowUpReminders: Boolean = true,
    val requireDestructiveConfirmations: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val currencyEnum: CurrencyCode get() = CurrencyCode.fromRaw(defaultCurrency)
    val themeEnum: ThemeMode get() = ThemeMode.fromRaw(themeMode)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "displayName" to displayName.take(100),
        "email" to email.take(150),
        "agencyName" to agencyName.ifBlank { "My Web Agency" }.take(100),
        "defaultCountry" to defaultCountry.ifBlank { "Nigeria" }.take(80),
        "defaultCurrency" to currencyEnum.name,
        "timeZone" to timeZone.ifBlank { "UTC" }.take(80),
        "dateFormat" to dateFormat.ifBlank { "dd MMM yyyy" }.take(30),
        "themeMode" to themeEnum.name,
        "companionName" to companionName.ifBlank { "Agency Companion" }.take(60),
        "recordsManagerName" to recordsManagerName.ifBlank { "Agency Records Manager" }.take(60),
        "showDashboardFinancials" to showDashboardFinancials,
        "showFollowUpReminders" to showFollowUpReminders,
        "requireDestructiveConfirmations" to requireDestructiveConfirmations,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class AgencyCounter(
    @DocumentId val id: String = "",
    val lastLeadNumber: Long = 0L,
    val lastClientNumber: Long = 0L,
    val lastProjectNumber: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Lead(
    @DocumentId val id: String = "",
    val leadNumber: Long = 0L,
    val businessName: String = "",
    val mapsLink: String = "",
    val phoneNumber: String = "",
    val normalizedPhone: String = "",
    val category: String = "",
    val services: String = "",
    val location: String = "",
    val notes: String = "",
    val status: String = LeadStatus.CONTACTED.name,
    val latestUpdate: String = "",
    val followUpDateMillis: Long? = null,
    val convertedClientId: String? = null,
    val convertedClientNumber: Long? = null,
    val archived: Boolean = false,
    val testData: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val statusEnum: LeadStatus get() = LeadStatus.fromRaw(status)

    fun toCreateMap(): Map<String, Any> = buildMap {
        put("leadNumber", leadNumber)
        put("businessName", businessName.trim().take(160))
        put("mapsLink", mapsLink.trim().take(500))
        put("phoneNumber", phoneNumber.trim().take(40))
        put("normalizedPhone", normalizedPhone.trim().take(40))
        put("category", category.trim().take(100))
        put("services", services.trim().take(300))
        put("location", location.trim().take(200))
        put("notes", notes.trim().take(4000))
        put("status", statusEnum.name)
        put("latestUpdate", latestUpdate.trim().take(1000))
        followUpDateMillis?.let { put("followUpDateMillis", it) }
        convertedClientId?.takeIf { it.isNotBlank() }?.let { put("convertedClientId", it.take(128)) }
        convertedClientNumber?.takeIf { it >= 1 }?.let { put("convertedClientNumber", it) }
        put("archived", archived)
        put("testData", testData)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class Client(
    @DocumentId val id: String = "",
    val clientNumber: Long = 0L,
    val originalLeadId: String? = null,
    val originalLeadNumber: Long? = null,
    val businessName: String = "",
    val contactName: String = "",
    val phoneNumber: String = "",
    val normalizedPhone: String = "",
    val country: String = "Nigeria",
    val currency: String = CurrencyCode.NGN.name,
    val agreedPriceMinor: Long = 0L,
    val paymentArrangement: String = "",
    val status: String = ClientStatus.ACTIVE.name,
    val conversionDateMillis: Long = 0L,
    val notes: String = "",
    val archived: Boolean = false,
    val testData: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val currencyEnum: CurrencyCode get() = CurrencyCode.fromRaw(currency)
    val statusEnum: ClientStatus get() = ClientStatus.fromRaw(status)

    fun toCreateMap(): Map<String, Any> = buildMap {
        put("clientNumber", clientNumber)
        originalLeadId?.takeIf { it.isNotBlank() }?.let { put("originalLeadId", it.take(128)) }
        originalLeadNumber?.takeIf { it >= 1 }?.let { put("originalLeadNumber", it) }
        put("businessName", businessName.trim().take(160))
        put("contactName", contactName.trim().take(120))
        put("phoneNumber", phoneNumber.trim().take(40))
        put("normalizedPhone", normalizedPhone.trim().take(40))
        put("country", country.trim().ifBlank { "Nigeria" }.take(80))
        put("currency", currencyEnum.name)
        put("agreedPriceMinor", agreedPriceMinor.coerceAtLeast(0L))
        put("paymentArrangement", paymentArrangement.trim().take(500))
        put("status", statusEnum.name)
        put("conversionDateMillis", conversionDateMillis)
        put("notes", notes.trim().take(4000))
        put("archived", archived)
        put("testData", testData)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class Project(
    @DocumentId val id: String = "",
    val projectNumber: Long = 0L,
    val clientId: String = "",
    val clientNumber: Long = 0L,
    val clientBusinessName: String = "",
    val title: String = "",
    val requirements: String = "",
    val currency: String = CurrencyCode.NGN.name,
    val agreedPriceMinor: Long = 0L,
    val startDateMillis: Long? = null,
    val targetCompletionDateMillis: Long? = null,
    val stage: String = ProjectStage.AWAITING_PAYMENT.name,
    val websiteUrl: String = "",
    val developmentNotes: String = "",
    val revisionHistory: String = "",
    val deliveryNotes: String = "",
    val deliveredAtMillis: Long? = null,
    val archived: Boolean = false,
    val testData: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val currencyEnum: CurrencyCode get() = CurrencyCode.fromRaw(currency)
    val stageEnum: ProjectStage get() = ProjectStage.fromRaw(stage)

    fun toCreateMap(): Map<String, Any> = buildMap {
        put("projectNumber", projectNumber)
        put("clientId", clientId)
        put("clientNumber", clientNumber)
        put("clientBusinessName", clientBusinessName.trim().take(160))
        put("title", title.trim().take(160))
        put("requirements", requirements.trim().take(4000))
        put("currency", currencyEnum.name)
        put("agreedPriceMinor", agreedPriceMinor.coerceAtLeast(0L))
        startDateMillis?.let { put("startDateMillis", it) }
        targetCompletionDateMillis?.let { put("targetCompletionDateMillis", it) }
        put("stage", stageEnum.name)
        put("websiteUrl", websiteUrl.trim().take(500))
        put("developmentNotes", developmentNotes.trim().take(4000))
        put("revisionHistory", revisionHistory.trim().take(4000))
        put("deliveryNotes", deliveryNotes.trim().take(4000))
        deliveredAtMillis?.let { put("deliveredAtMillis", it) }
        put("archived", archived)
        put("testData", testData)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val clientId: String = "",
    val clientNumber: Long = 0L,
    val clientBusinessName: String = "",
    val projectId: String? = null,
    val projectNumber: Long? = null,
    val transactionType: String = PaymentTransactionType.DEPOSIT.name,
    val currency: String = CurrencyCode.NGN.name,
    val amountMinor: Long = 0L,
    val paymentDateMillis: Long = 0L,
    val description: String = "",
    val confirmed: Boolean = true,
    val reversed: Boolean = false,
    val reversalReason: String = "",
    val testData: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val currencyEnum: CurrencyCode get() = CurrencyCode.fromRaw(currency)
    val typeEnum: PaymentTransactionType get() = PaymentTransactionType.fromRaw(transactionType)

    fun toCreateMap(): Map<String, Any> = buildMap {
        put("clientId", clientId)
        put("clientNumber", clientNumber)
        put("clientBusinessName", clientBusinessName.trim().take(160))
        projectId?.takeIf { it.isNotBlank() }?.let { put("projectId", it.take(128)) }
        projectNumber?.takeIf { it >= 1 }?.let { put("projectNumber", it) }
        put("transactionType", typeEnum.name)
        put("currency", currencyEnum.name)
        put("amountMinor", amountMinor)
        put("paymentDateMillis", paymentDateMillis)
        put("description", description.trim().ifBlank { typeEnum.label }.take(500))
        put("confirmed", confirmed)
        put("reversed", reversed)
        if (reversalReason.isNotBlank()) put("reversalReason", reversalReason.trim().take(500))
        put("testData", testData)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class FollowUp(
    @DocumentId val id: String = "",
    val targetType: String = FollowUpTargetType.LEAD.name,
    val targetId: String = "",
    val targetNumber: Long = 0L,
    val targetName: String = "",
    val scheduledDateMillis: Long = 0L,
    val purpose: String = "",
    val notes: String = "",
    val completed: Boolean = false,
    val completedAtMillis: Long? = null,
    val testData: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val targetTypeEnum: FollowUpTargetType get() = FollowUpTargetType.fromRaw(targetType)

    fun toCreateMap(): Map<String, Any> = buildMap {
        put("targetType", targetTypeEnum.name)
        put("targetId", targetId)
        put("targetNumber", targetNumber)
        put("targetName", targetName.trim().take(160))
        put("scheduledDateMillis", scheduledDateMillis)
        put("purpose", purpose.trim().take(300))
        put("notes", notes.trim().take(2000))
        put("completed", completed)
        completedAtMillis?.let { put("completedAtMillis", it) }
        put("testData", testData)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class MessageTemplate(
    @DocumentId val id: String = "",
    val category: String = MessageCategory.FIRST_CONTACT.name,
    val title: String = "",
    val body: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val categoryEnum: MessageCategory get() = MessageCategory.fromRaw(category)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "category" to categoryEnum.name,
        "title" to title.trim().take(160),
        "body" to body.trim().take(4000),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class RejectedProspect(
    @DocumentId val id: String = "",
    val businessName: String = "",
    val phoneNumber: String = "",
    val normalizedPhone: String = "",
    val mapsLink: String = "",
    val reason: String = RejectionReason.NOT_INTERESTED.name,
    val notes: String = "",
    val originalLeadNumber: Long? = null,
    val testData: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val reasonEnum: RejectionReason get() = RejectionReason.fromRaw(reason)

    fun toCreateMap(): Map<String, Any> = buildMap {
        put("businessName", businessName.trim().take(160))
        put("phoneNumber", phoneNumber.trim().take(40))
        put("normalizedPhone", normalizedPhone.trim().take(40))
        put("mapsLink", mapsLink.trim().take(500))
        put("reason", reasonEnum.name)
        put("notes", notes.trim().take(2000))
        originalLeadNumber?.takeIf { it >= 1 }?.let { put("originalLeadNumber", it) }
        put("testData", testData)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class DomainHostingRecord(
    @DocumentId val id: String = "",
    val clientId: String? = null,
    val clientNumber: Long? = null,
    val clientBusinessName: String = "",
    val domainName: String = "",
    val domainProvider: String = "",
    val domainRenewalDateMillis: Long? = null,
    val hostingProvider: String = "",
    val hostingExpiryDateMillis: Long? = null,
    val hostingCostMinor: Long = 0L,
    val hostingCurrency: String = CurrencyCode.NGN.name,
    val managementArrangement: String = "",
    val notes: String = "",
    val testData: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val currencyEnum: CurrencyCode get() = CurrencyCode.fromRaw(hostingCurrency)

    fun toCreateMap(): Map<String, Any> = buildMap {
        clientId?.takeIf { it.isNotBlank() }?.let { put("clientId", it.take(128)) }
        clientNumber?.takeIf { it >= 1 }?.let { put("clientNumber", it) }
        put("clientBusinessName", clientBusinessName.trim().take(160))
        put("domainName", domainName.trim().take(255))
        put("domainProvider", domainProvider.trim().take(120))
        domainRenewalDateMillis?.let { put("domainRenewalDateMillis", it) }
        put("hostingProvider", hostingProvider.trim().take(120))
        hostingExpiryDateMillis?.let { put("hostingExpiryDateMillis", it) }
        put("hostingCostMinor", hostingCostMinor.coerceAtLeast(0L))
        put("hostingCurrency", currencyEnum.name)
        put("managementArrangement", managementArrangement.trim().take(500))
        put("notes", notes.trim().take(2000))
        put("testData", testData)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class ActivityLog(
    @DocumentId val id: String = "",
    val action: String = "",
    val entityType: String = "",
    val entityId: String? = null,
    val entityNumber: Long? = null,
    val entityLabel: String = "",
    val summary: String = "",
    val previousValue: String = "",
    val newValue: String = "",
    val actorEmail: String = "",
    val actorUid: String = "",
    val occurredAtMillis: Long = 0L,
    val testData: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = buildMap {
        put("action", action.take(100))
        put("entityType", entityType.take(60))
        entityId?.takeIf { it.isNotBlank() }?.let { put("entityId", it.take(128)) }
        entityNumber?.takeIf { it >= 1 }?.let { put("entityNumber", it) }
        if (entityLabel.isNotBlank()) put("entityLabel", entityLabel.take(200))
        put("summary", summary.take(1000))
        if (previousValue.isNotBlank()) put("previousValue", previousValue.take(1000))
        if (newValue.isNotBlank()) put("newValue", newValue.take(1000))
        if (actorEmail.isNotBlank()) put("actorEmail", actorEmail.take(150))
        put("actorUid", actorUid)
        put("occurredAtMillis", occurredAtMillis)
        put("testData", testData)
        put("createdAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class ChatThread(
    @DocumentId val id: String = "",
    val assistantRole: String = AssistantRole.COMPANION.name,
    val title: String = "New Conversation",
    val lastMessagePreview: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val roleEnum: AssistantRole get() = AssistantRole.fromRaw(assistantRole)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "assistantRole" to roleEnum.name,
        "title" to title.trim().ifBlank { "New Conversation" }.take(120),
        "lastMessagePreview" to lastMessagePreview.take(200),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val threadId: String = "",
    val assistantRole: String = AssistantRole.COMPANION.name,
    val sender: String = ChatSender.ASSISTANT.name,
    val text: String = "",
    val timestampMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val roleEnum: AssistantRole get() = AssistantRole.fromRaw(assistantRole)
    val senderEnum: ChatSender get() = ChatSender.fromRaw(sender)

    fun toCreateMap(): Map<String, Any> = mapOf(
        "threadId" to threadId,
        "assistantRole" to roleEnum.name,
        "sender" to senderEnum.name,
        "text" to text.take(12000),
        "timestampMillis" to timestampMillis,
        "createdAt" to FieldValue.serverTimestamp(),
    )
}
