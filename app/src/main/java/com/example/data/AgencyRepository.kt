package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.logic.BackupImportPreview
import com.example.logic.PhoneNormalizer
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
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.TimeZone

class AgencyRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Owner must be signed in with Google before accessing agency records.")

    private fun currentUserEmail(): String = auth.currentUser?.email.orEmpty()

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun counterDoc(uid: String) = userDoc(uid).collection("counters").document("agency")
    private fun leadsCol(uid: String) = userDoc(uid).collection("leads")
    private fun clientsCol(uid: String) = userDoc(uid).collection("clients")
    private fun projectsCol(uid: String) = userDoc(uid).collection("projects")
    private fun paymentsCol(uid: String) = userDoc(uid).collection("payments")
    private fun followUpsCol(uid: String) = userDoc(uid).collection("followUps")
    private fun templatesCol(uid: String) = userDoc(uid).collection("messageTemplates")
    private fun rejectedCol(uid: String) = userDoc(uid).collection("rejectedProspects")
    private fun domainsCol(uid: String) = userDoc(uid).collection("domainsHosting")
    private fun activityCol(uid: String) = userDoc(uid).collection("activityLogs")
    private fun chatThreadsCol(uid: String) = userDoc(uid).collection("chatThreads")

    private fun <T> observeCollection(
        uid: String,
        collectionName: String,
        clazz: Class<T>,
    ): Flow<List<T>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Authenticated user mismatch for $collectionName" }
        val path = "users/$uid/$collectionName"
        emitAll(
            userDoc(uid).collection(collectionName)
                .snapshots()
                .map { snap ->
                    snap.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSettings(uid: String): Flow<UserSettings?> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Authenticated user mismatch for settings" }
        val path = "users/$uid"
        emitAll(
            userDoc(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeLeads(uid: String): Flow<List<Lead>> =
        observeCollection(uid, "leads", Lead::class.java)

    fun observeClients(uid: String): Flow<List<Client>> =
        observeCollection(uid, "clients", Client::class.java)

    fun observeProjects(uid: String): Flow<List<Project>> =
        observeCollection(uid, "projects", Project::class.java)

    suspend fun getLead(uid: String, leadId: String): Result<Lead?> =
        getDocumentById(uid, "leads", leadId, Lead::class.java)

    suspend fun getClient(uid: String, clientId: String): Result<Client?> =
        getDocumentById(uid, "clients", clientId, Client::class.java)

    suspend fun getProject(uid: String, projectId: String): Result<Project?> =
        getDocumentById(uid, "projects", projectId, Project::class.java)

    private suspend fun <T> getDocumentById(
        uid: String,
        collectionName: String,
        docId: String,
        clazz: Class<T>,
    ): Result<T?> {
        val path = "users/$uid/$collectionName/$docId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Authenticated user mismatch for $collectionName" }
            require(docId.isNotBlank()) { "Document ID cannot be blank." }
            val snap = userDoc(uid).collection(collectionName).document(docId).get().await()
            val item = if (snap.exists()) {
                snap.toObject(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(item)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    fun observePayments(uid: String): Flow<List<PaymentRecord>> =
        observeCollection(uid, "payments", PaymentRecord::class.java)

    fun observeFollowUps(uid: String): Flow<List<FollowUp>> =
        observeCollection(uid, "followUps", FollowUp::class.java)

    fun observeMessageTemplates(uid: String): Flow<List<MessageTemplate>> =
        observeCollection(uid, "messageTemplates", MessageTemplate::class.java)

    fun observeRejectedProspects(uid: String): Flow<List<RejectedProspect>> =
        observeCollection(uid, "rejectedProspects", RejectedProspect::class.java)

    fun observeDomainsHosting(uid: String): Flow<List<DomainHostingRecord>> =
        observeCollection(uid, "domainsHosting", DomainHostingRecord::class.java)

    fun observeActivityLogs(uid: String): Flow<List<ActivityLog>> =
        observeCollection(uid, "activityLogs", ActivityLog::class.java)

    fun observeChatThreads(uid: String): Flow<List<ChatThread>> =
        observeCollection(uid, "chatThreads", ChatThread::class.java)

    fun observeChatMessages(uid: String, threadId: String): Flow<List<ChatMessage>> = flow {
        val activeUid = requireUserId()
        check(activeUid == uid) { "Authenticated user mismatch for chat messages" }
        val path = "users/$uid/chatThreads/$threadId/messages"
        emitAll(
            chatThreadsCol(uid).document(threadId).collection("messages")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.timestampMillis }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureInitialOwnerSetup(uid: String): Result<Unit> {
        val path = "users/$uid"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val userSnap = userDoc(uid).get().await()
            if (!userSnap.exists()) {
                val user = auth.currentUser
                val defaults = UserSettings(
                    userId = uid,
                    displayName = user?.displayName.orEmpty(),
                    email = user?.email.orEmpty(),
                    agencyName = "Web Development Agency",
                    defaultCountry = "Nigeria",
                    defaultCurrency = CurrencyCode.NGN.name,
                    timeZone = TimeZone.getDefault().id.ifBlank { "Africa/Lagos" },
                    dateFormat = "dd MMM yyyy",
                    themeMode = "SYSTEM",
                )
                userDoc(uid).set(defaults.toCreateMap()).await()
            }
            val counterSnap = counterDoc(uid).get().await()
            if (!counterSnap.exists()) {
                counterDoc(uid).set(
                    mapOf(
                        "lastLeadNumber" to 0L,
                        "lastClientNumber" to 0L,
                        "lastProjectNumber" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            seedDefaultMessageTemplatesIfEmpty(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun seedDefaultMessageTemplatesIfEmpty(uid: String) {
        val existing = templatesCol(uid).limit(1).get().await()
        if (!existing.isEmpty) return
        val starterTemplates = listOf(
            MessageTemplate(
                category = MessageCategory.FIRST_CONTACT.name,
                title = "Initial Google Maps Outreach",
                body = "Hello [Business Name], I came across your business profile and noticed you don't have a dedicated website yet. I help businesses build fast, mobile-friendly websites that turn searches into direct inquiries. Would you like me to share a quick sample layout?",
            ),
            MessageTemplate(
                category = MessageCategory.FOLLOW_UP.name,
                title = "Polite 3-Day Follow-Up",
                body = "Hi [Business Name], following up briefly on my earlier message regarding a website for your business. Let me know if you'd like to review pricing or see examples.",
            ),
            MessageTemplate(
                category = MessageCategory.PRICING.name,
                title = "Standard Website Package Breakdown",
                body = "Our standard business website package includes custom mobile-responsive design, contact/WhatsApp integration, Google Maps embed, and basic SEO setup. Once scope is confirmed, a 50% deposit starts production.",
            ),
            MessageTemplate(
                category = MessageCategory.PROJECT_DELIVERY.name,
                title = "Website Ready for Final Delivery",
                body = "Hello [Client Name], your website is now complete and live for final review at [Website URL]. Please confirm everything meets your expectations so we can complete handover.",
            ),
        )
        val batch = db.batch()
        starterTemplates.forEach { t ->
            batch.set(templatesCol(uid).document(), t.toCreateMap())
        }
        batch.commit().await()
    }

    suspend fun updateSettings(uid: String, settings: UserSettings): Result<Unit> {
        val path = "users/$uid"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val updates = mapOf(
                "displayName" to settings.displayName.take(100),
                "email" to settings.email.take(150),
                "agencyName" to settings.agencyName.trim().ifBlank { "My Web Agency" }.take(100),
                "defaultCountry" to settings.defaultCountry.trim().ifBlank { "Nigeria" }.take(80),
                "defaultCurrency" to settings.currencyEnum.name,
                "timeZone" to settings.timeZone.trim().ifBlank { "UTC" }.take(80),
                "dateFormat" to settings.dateFormat.trim().ifBlank { "dd MMM yyyy" }.take(30),
                "themeMode" to settings.themeEnum.name,
                "companionName" to settings.companionName.trim().ifBlank { "Agency Companion" }.take(60),
                "recordsManagerName" to settings.recordsManagerName.trim().ifBlank { "Agency Records Manager" }.take(60),
                "showDashboardFinancials" to settings.showDashboardFinancials,
                "showFollowUpReminders" to settings.showFollowUpReminders,
                "requireDestructiveConfirmations" to settings.requireDestructiveConfirmations,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            userDoc(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createLead(
        uid: String,
        businessName: String,
        mapsLink: String,
        phoneNumber: String,
        defaultCountry: String,
        category: String = "",
        services: String = "",
        location: String = "",
        notes: String = "",
        followUpDateMillis: Long? = null,
        testData: Boolean = false,
    ): Result<Lead> {
        val path = "users/$uid/leads"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val cleanName = businessName.trim()
            val cleanPhone = phoneNumber.trim()
            require(cleanName.isNotEmpty()) { "Business name is required." }
            require(cleanPhone.isNotEmpty()) { "Phone number is required." }
            val normalizedPhone = PhoneNormalizer.normalize(cleanPhone, defaultCountry)
            require(normalizedPhone.isNotEmpty()) { "Phone number must contain valid digits." }

            val newDocRef = leadsCol(uid).document()
            val cRef = counterDoc(uid)
            val logRef = activityCol(uid).document()
            val nowMs = System.currentTimeMillis()

            val assignedNumber = db.runTransaction { tx ->
                val snap = tx.get(cRef)
                val currentLeadNum = if (snap.exists()) (snap.getLong("lastLeadNumber") ?: 0L) else 0L
                val nextNum = currentLeadNum + 1L

                if (!snap.exists()) {
                    tx.set(
                        cRef,
                        mapOf(
                            "lastLeadNumber" to nextNum,
                            "lastClientNumber" to 0L,
                            "lastProjectNumber" to 0L,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                } else {
                    tx.update(
                        cRef,
                        mapOf(
                            "lastLeadNumber" to nextNum,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }

                val leadModel = Lead(
                    leadNumber = nextNum,
                    businessName = cleanName,
                    mapsLink = mapsLink.trim(),
                    phoneNumber = cleanPhone,
                    normalizedPhone = normalizedPhone,
                    category = category.trim(),
                    services = services.trim(),
                    location = location.trim(),
                    notes = notes.trim(),
                    status = LeadStatus.CONTACTED.name,
                    latestUpdate = "Lead added after initial outreach.",
                    followUpDateMillis = followUpDateMillis,
                    archived = false,
                    testData = testData,
                )
                tx.set(newDocRef, leadModel.toCreateMap())

                val log = ActivityLog(
                    action = "LEAD_CREATED",
                    entityType = "LEAD",
                    entityId = newDocRef.id,
                    entityNumber = nextNum,
                    entityLabel = "Lead #$nextNum — $cleanName",
                    summary = "Created Lead #$nextNum ($cleanName, $cleanPhone) with initial status Contacted.",
                    newValue = "Contacted",
                    actorEmail = currentUserEmail(),
                    actorUid = activeUid,
                    occurredAtMillis = nowMs,
                    testData = testData,
                )
                tx.set(logRef, log.toCreateMap())
                nextNum
            }.await()

            Result.success(
                Lead(
                    id = newDocRef.id,
                    leadNumber = assignedNumber,
                    businessName = cleanName,
                    mapsLink = mapsLink.trim(),
                    phoneNumber = cleanPhone,
                    normalizedPhone = normalizedPhone,
                    category = category.trim(),
                    services = services.trim(),
                    location = location.trim(),
                    notes = notes.trim(),
                    status = LeadStatus.CONTACTED.name,
                    latestUpdate = "Lead added after initial outreach.",
                    followUpDateMillis = followUpDateMillis,
                    archived = false,
                    testData = testData,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLeadDetails(
        uid: String,
        lead: Lead,
        defaultCountry: String,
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
    ): Result<Unit> {
        val path = "users/$uid/leads/${lead.id}"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            require(lead.id.isNotBlank()) { "Lead document ID cannot be blank." }
            val cleanName = businessName.trim()
            val cleanPhone = phoneNumber.trim()
            require(cleanName.isNotEmpty()) { "Business name is required." }
            require(cleanPhone.isNotEmpty()) { "Phone number is required." }
            val normPhone = PhoneNormalizer.normalize(cleanPhone, defaultCountry)
            val updateText = newUpdateNote.trim().ifBlank {
                if (newStatus != lead.statusEnum) {
                    "Status updated from ${lead.statusEnum.label} to ${newStatus.label}."
                } else {
                    lead.latestUpdate
                }
            }

            val updates = buildMap<String, Any> {
                put("businessName", cleanName.take(160))
                put("phoneNumber", cleanPhone.take(40))
                put("normalizedPhone", normPhone.take(40))
                put("mapsLink", mapsLink.trim().take(500))
                put("category", category.trim().take(100))
                put("services", services.trim().take(300))
                put("location", location.trim().take(200))
                put("notes", notes.trim().take(4000))
                put("status", newStatus.name)
                put("latestUpdate", updateText.take(1000))
                if (followUpDateMillis != null) {
                    put("followUpDateMillis", followUpDateMillis)
                } else if (lead.followUpDateMillis != null) {
                    put("followUpDateMillis", FieldValue.delete())
                }
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            batch.update(leadsCol(uid).document(lead.id), updates)

            val logAction = if (newStatus != lead.statusEnum) "STATUS_CHANGED" else "LEAD_UPDATED"
            val log = ActivityLog(
                action = logAction,
                entityType = "LEAD",
                entityId = lead.id,
                entityNumber = lead.leadNumber,
                entityLabel = "Lead #${lead.leadNumber} — $cleanName",
                summary = if (newStatus != lead.statusEnum) {
                    "Lead #${lead.leadNumber} ($cleanName) status changed from ${lead.statusEnum.label} to ${newStatus.label}. Note: $updateText"
                } else {
                    "Updated Lead #${lead.leadNumber} ($cleanName): $updateText"
                },
                previousValue = lead.statusEnum.label,
                newValue = newStatus.label,
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = lead.testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setLeadArchived(uid: String, lead: Lead, archived: Boolean): Result<Unit> {
        val path = "users/$uid/leads/${lead.id}"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val batch = db.batch()
            batch.update(
                leadsCol(uid).document(lead.id),
                mapOf(
                    "archived" to archived,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            val log = ActivityLog(
                action = if (archived) "RECORD_ARCHIVED" else "RECORD_RESTORED",
                entityType = "LEAD",
                entityId = lead.id,
                entityNumber = lead.leadNumber,
                entityLabel = "Lead #${lead.leadNumber} — ${lead.businessName}",
                summary = if (archived) {
                    "Archived Lead #${lead.leadNumber} (${lead.businessName}). Lead number remains permanently reserved."
                } else {
                    "Restored Lead #${lead.leadNumber} (${lead.businessName})."
                },
                previousValue = lead.archived.toString(),
                newValue = archived.toString(),
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = lead.testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun convertLeadToClient(
        uid: String,
        lead: Lead,
        contactName: String,
        country: String,
        currency: CurrencyCode,
        agreedPriceMinor: Long,
        paymentArrangement: String,
        notes: String,
    ): Result<Client> {
        val path = "users/$uid/clients"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            require(lead.convertedClientNumber == null) {
                "Lead #${lead.leadNumber} is already converted to Client #${lead.convertedClientNumber}."
            }
            require(agreedPriceMinor >= 0L) { "Agreed price cannot be negative." }

            val clientRef = clientsCol(uid).document()
            val leadRef = leadsCol(uid).document(lead.id)
            val cRef = counterDoc(uid)
            val logRef = activityCol(uid).document()
            val nowMs = System.currentTimeMillis()

            val assignedClientNumber = db.runTransaction { tx ->
                val snap = tx.get(cRef)
                val currentClientNum = if (snap.exists()) (snap.getLong("lastClientNumber") ?: 0L) else 0L
                val nextNum = currentClientNum + 1L

                if (!snap.exists()) {
                    tx.set(
                        cRef,
                        mapOf(
                            "lastLeadNumber" to lead.leadNumber,
                            "lastClientNumber" to nextNum,
                            "lastProjectNumber" to 0L,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                } else {
                    tx.update(
                        cRef,
                        mapOf(
                            "lastClientNumber" to nextNum,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }

                val client = Client(
                    clientNumber = nextNum,
                    originalLeadId = lead.id,
                    originalLeadNumber = lead.leadNumber,
                    businessName = lead.businessName,
                    contactName = contactName.trim(),
                    phoneNumber = lead.phoneNumber,
                    normalizedPhone = lead.normalizedPhone,
                    country = country.trim().ifBlank { "Nigeria" },
                    currency = currency.name,
                    agreedPriceMinor = agreedPriceMinor,
                    paymentArrangement = paymentArrangement.trim(),
                    status = ClientStatus.ACTIVE.name,
                    conversionDateMillis = nowMs,
                    notes = notes.trim().ifBlank { lead.notes },
                    archived = false,
                    testData = lead.testData,
                )
                tx.set(clientRef, client.toCreateMap())

                tx.update(
                    leadRef,
                    mapOf(
                        "status" to LeadStatus.WON.name,
                        "latestUpdate" to "Confirmed conversion to Client #$nextNum.",
                        "convertedClientId" to clientRef.id,
                        "convertedClientNumber" to nextNum,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )

                val log = ActivityLog(
                    action = "LEAD_CONVERTED_TO_CLIENT",
                    entityType = "CLIENT",
                    entityId = clientRef.id,
                    entityNumber = nextNum,
                    entityLabel = "Client #$nextNum — ${lead.businessName}",
                    summary = "Confirmed conversion of Lead #${lead.leadNumber} (${lead.businessName}) to Client #$nextNum.",
                    previousValue = "Lead #${lead.leadNumber} (${lead.statusEnum.label})",
                    newValue = "Client #$nextNum (${currency.name})",
                    actorEmail = currentUserEmail(),
                    actorUid = activeUid,
                    occurredAtMillis = nowMs,
                    testData = lead.testData,
                )
                tx.set(logRef, log.toCreateMap())
                nextNum
            }.await()

            Result.success(
                Client(
                    id = clientRef.id,
                    clientNumber = assignedClientNumber,
                    originalLeadId = lead.id,
                    originalLeadNumber = lead.leadNumber,
                    businessName = lead.businessName,
                    contactName = contactName.trim(),
                    phoneNumber = lead.phoneNumber,
                    normalizedPhone = lead.normalizedPhone,
                    country = country.trim().ifBlank { "Nigeria" },
                    currency = currency.name,
                    agreedPriceMinor = agreedPriceMinor,
                    paymentArrangement = paymentArrangement.trim(),
                    status = ClientStatus.ACTIVE.name,
                    conversionDateMillis = nowMs,
                    notes = notes.trim().ifBlank { lead.notes },
                    archived = false,
                    testData = lead.testData,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createDirectClient(
        uid: String,
        businessName: String,
        contactName: String,
        phoneNumber: String,
        country: String,
        currency: CurrencyCode,
        agreedPriceMinor: Long,
        paymentArrangement: String,
        notes: String,
        testData: Boolean = false,
    ): Result<Client> {
        val path = "users/$uid/clients"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val cleanName = businessName.trim()
            val cleanPhone = phoneNumber.trim()
            require(cleanName.isNotEmpty()) { "Business name is required." }
            require(cleanPhone.isNotEmpty()) { "Phone number is required." }
            require(agreedPriceMinor >= 0L) { "Agreed price cannot be negative." }
            val normPhone = PhoneNormalizer.normalize(cleanPhone, country)

            val clientRef = clientsCol(uid).document()
            val cRef = counterDoc(uid)
            val logRef = activityCol(uid).document()
            val nowMs = System.currentTimeMillis()

            val assignedNum = db.runTransaction { tx ->
                val snap = tx.get(cRef)
                val currentClientNum = if (snap.exists()) (snap.getLong("lastClientNumber") ?: 0L) else 0L
                val nextNum = currentClientNum + 1L

                if (!snap.exists()) {
                    tx.set(
                        cRef,
                        mapOf(
                            "lastLeadNumber" to 0L,
                            "lastClientNumber" to nextNum,
                            "lastProjectNumber" to 0L,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                } else {
                    tx.update(
                        cRef,
                        mapOf(
                            "lastClientNumber" to nextNum,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }

                val client = Client(
                    clientNumber = nextNum,
                    businessName = cleanName,
                    contactName = contactName.trim(),
                    phoneNumber = cleanPhone,
                    normalizedPhone = normPhone,
                    country = country.trim().ifBlank { "Nigeria" },
                    currency = currency.name,
                    agreedPriceMinor = agreedPriceMinor,
                    paymentArrangement = paymentArrangement.trim(),
                    status = ClientStatus.ACTIVE.name,
                    conversionDateMillis = nowMs,
                    notes = notes.trim(),
                    archived = false,
                    testData = testData,
                )
                tx.set(clientRef, client.toCreateMap())

                val log = ActivityLog(
                    action = "CLIENT_CREATED",
                    entityType = "CLIENT",
                    entityId = clientRef.id,
                    entityNumber = nextNum,
                    entityLabel = "Client #$nextNum — $cleanName",
                    summary = "Created Client #$nextNum ($cleanName).",
                    newValue = "${currency.name} ${agreedPriceMinor / 100.0}",
                    actorEmail = currentUserEmail(),
                    actorUid = activeUid,
                    occurredAtMillis = nowMs,
                    testData = testData,
                )
                tx.set(logRef, log.toCreateMap())
                nextNum
            }.await()

            Result.success(
                Client(
                    id = clientRef.id,
                    clientNumber = assignedNum,
                    businessName = cleanName,
                    contactName = contactName.trim(),
                    phoneNumber = cleanPhone,
                    normalizedPhone = normPhone,
                    country = country.trim().ifBlank { "Nigeria" },
                    currency = currency.name,
                    agreedPriceMinor = agreedPriceMinor,
                    paymentArrangement = paymentArrangement.trim(),
                    status = ClientStatus.ACTIVE.name,
                    conversionDateMillis = nowMs,
                    notes = notes.trim(),
                    archived = false,
                    testData = testData,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateClient(
        uid: String,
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
        priceChangeReason: String = "",
    ): Result<Unit> {
        val path = "users/$uid/clients/${existingClient.id}"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            require(agreedPriceMinor >= 0L) { "Agreed price cannot be negative." }
            val cleanName = businessName.trim()
            val cleanPhone = phoneNumber.trim()
            val normPhone = PhoneNormalizer.normalize(cleanPhone, country)

            val batch = db.batch()
            batch.update(
                clientsCol(uid).document(existingClient.id),
                mapOf(
                    "businessName" to cleanName.take(160),
                    "contactName" to contactName.trim().take(120),
                    "phoneNumber" to cleanPhone.take(40),
                    "normalizedPhone" to normPhone.take(40),
                    "country" to country.trim().ifBlank { "Nigeria" }.take(80),
                    "currency" to currency.name,
                    "agreedPriceMinor" to agreedPriceMinor,
                    "paymentArrangement" to paymentArrangement.trim().take(500),
                    "status" to status.name,
                    "notes" to notes.trim().take(4000),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )

            val priceChanged = existingClient.agreedPriceMinor != agreedPriceMinor ||
                existingClient.currencyEnum != currency
            val log = ActivityLog(
                action = if (priceChanged) "CLIENT_PRICE_CHANGED" else "CLIENT_UPDATED",
                entityType = "CLIENT",
                entityId = existingClient.id,
                entityNumber = existingClient.clientNumber,
                entityLabel = "Client #${existingClient.clientNumber} — $cleanName",
                summary = if (priceChanged) {
                    "Authorised price update for Client #${existingClient.clientNumber}. Reason: ${priceChangeReason.ifBlank { "Owner update" }}"
                } else {
                    "Updated Client #${existingClient.clientNumber} ($cleanName)."
                },
                previousValue = "${existingClient.currency} ${existingClient.agreedPriceMinor / 100.0}",
                newValue = "${currency.name} ${agreedPriceMinor / 100.0}",
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = existingClient.testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setClientArchived(uid: String, client: Client, archived: Boolean): Result<Unit> {
        val path = "users/$uid/clients/${client.id}"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val batch = db.batch()
            batch.update(
                clientsCol(uid).document(client.id),
                mapOf(
                    "archived" to archived,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            val log = ActivityLog(
                action = if (archived) "RECORD_ARCHIVED" else "RECORD_RESTORED",
                entityType = "CLIENT",
                entityId = client.id,
                entityNumber = client.clientNumber,
                entityLabel = "Client #${client.clientNumber} — ${client.businessName}",
                summary = if (archived) {
                    "Archived Client #${client.clientNumber} (${client.businessName})."
                } else {
                    "Restored Client #${client.clientNumber} (${client.businessName})."
                },
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = client.testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createProject(
        uid: String,
        client: Client,
        title: String,
        requirements: String,
        agreedPriceMinor: Long,
        startDateMillis: Long?,
        targetCompletionDateMillis: Long?,
        websiteUrl: String = "",
        developmentNotes: String = "",
        testData: Boolean = false,
    ): Result<Project> {
        val path = "users/$uid/projects"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val cleanTitle = title.trim()
            require(cleanTitle.isNotEmpty()) { "Project title is required." }
            require(agreedPriceMinor >= 0L) { "Agreed price cannot be negative." }

            val projectRef = projectsCol(uid).document()
            val cRef = counterDoc(uid)
            val logRef = activityCol(uid).document()
            val nowMs = System.currentTimeMillis()

            val assignedNum = db.runTransaction { tx ->
                val snap = tx.get(cRef)
                val currentProjNum = if (snap.exists()) (snap.getLong("lastProjectNumber") ?: 0L) else 0L
                val nextNum = currentProjNum + 1L

                if (!snap.exists()) {
                    tx.set(
                        cRef,
                        mapOf(
                            "lastLeadNumber" to 0L,
                            "lastClientNumber" to client.clientNumber,
                            "lastProjectNumber" to nextNum,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                } else {
                    tx.update(
                        cRef,
                        mapOf(
                            "lastProjectNumber" to nextNum,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }

                val project = Project(
                    projectNumber = nextNum,
                    clientId = client.id,
                    clientNumber = client.clientNumber,
                    clientBusinessName = client.businessName,
                    title = cleanTitle,
                    requirements = requirements.trim(),
                    currency = client.currency,
                    agreedPriceMinor = agreedPriceMinor,
                    startDateMillis = startDateMillis,
                    targetCompletionDateMillis = targetCompletionDateMillis,
                    stage = ProjectStage.AWAITING_PAYMENT.name,
                    websiteUrl = websiteUrl.trim(),
                    developmentNotes = developmentNotes.trim(),
                    archived = false,
                    testData = testData || client.testData,
                )
                tx.set(projectRef, project.toCreateMap())

                val log = ActivityLog(
                    action = "PROJECT_CREATED",
                    entityType = "PROJECT",
                    entityId = projectRef.id,
                    entityNumber = nextNum,
                    entityLabel = "Project #$nextNum — $cleanTitle",
                    summary = "Created Project #$nextNum ($cleanTitle) for Client #${client.clientNumber} (${client.businessName}).",
                    newValue = ProjectStage.AWAITING_PAYMENT.label,
                    actorEmail = currentUserEmail(),
                    actorUid = activeUid,
                    occurredAtMillis = nowMs,
                    testData = testData || client.testData,
                )
                tx.set(logRef, log.toCreateMap())
                nextNum
            }.await()

            Result.success(
                Project(
                    id = projectRef.id,
                    projectNumber = assignedNum,
                    clientId = client.id,
                    clientNumber = client.clientNumber,
                    clientBusinessName = client.businessName,
                    title = cleanTitle,
                    requirements = requirements.trim(),
                    currency = client.currency,
                    agreedPriceMinor = agreedPriceMinor,
                    startDateMillis = startDateMillis,
                    targetCompletionDateMillis = targetCompletionDateMillis,
                    stage = ProjectStage.AWAITING_PAYMENT.name,
                    websiteUrl = websiteUrl.trim(),
                    developmentNotes = developmentNotes.trim(),
                    archived = false,
                    testData = testData || client.testData,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProject(
        uid: String,
        project: Project,
        title: String,
        requirements: String,
        agreedPriceMinor: Long,
        stage: ProjectStage,
        websiteUrl: String,
        developmentNotes: String,
        revisionHistory: String,
        deliveryNotes: String,
        confirmedDelivery: Boolean = false,
    ): Result<Unit> {
        val path = "users/$uid/projects/${project.id}"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            if (stage == ProjectStage.DELIVERED && project.stageEnum != ProjectStage.DELIVERED && !confirmedDelivery) {
                return Result.failure(IllegalStateException("Explicit owner confirmation is required before marking a project Delivered."))
            }

            val nowMs = System.currentTimeMillis()
            val updates = buildMap<String, Any> {
                put("title", title.trim().take(160))
                put("requirements", requirements.trim().take(4000))
                put("agreedPriceMinor", agreedPriceMinor.coerceAtLeast(0L))
                put("stage", stage.name)
                put("websiteUrl", websiteUrl.trim().take(500))
                put("developmentNotes", developmentNotes.trim().take(4000))
                put("revisionHistory", revisionHistory.trim().take(4000))
                put("deliveryNotes", deliveryNotes.trim().take(4000))
                if (stage == ProjectStage.DELIVERED && project.deliveredAtMillis == null) {
                    put("deliveredAtMillis", nowMs)
                }
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            batch.update(projectsCol(uid).document(project.id), updates)

            val stageChanged = project.stageEnum != stage
            val action = when {
                stage == ProjectStage.DELIVERED && stageChanged -> "PROJECT_DELIVERED"
                stageChanged -> "PROJECT_STAGE_CHANGED"
                else -> "PROJECT_UPDATED"
            }
            val log = ActivityLog(
                action = action,
                entityType = "PROJECT",
                entityId = project.id,
                entityNumber = project.projectNumber,
                entityLabel = "Project #${project.projectNumber} — ${title.trim()}",
                summary = if (stageChanged) {
                    "Project #${project.projectNumber} (${title.trim()}) stage changed from ${project.stageEnum.label} to ${stage.label}."
                } else {
                    "Updated Project #${project.projectNumber} (${title.trim()})."
                },
                previousValue = project.stageEnum.label,
                newValue = stage.label,
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = nowMs,
                testData = project.testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setProjectArchived(uid: String, project: Project, archived: Boolean): Result<Unit> {
        val path = "users/$uid/projects/${project.id}"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            require(project.id.isNotBlank()) { "Project document ID cannot be blank." }
            val batch = db.batch()
            batch.update(
                projectsCol(uid).document(project.id),
                mapOf(
                    "archived" to archived,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            val log = ActivityLog(
                action = if (archived) "RECORD_ARCHIVED" else "RECORD_RESTORED",
                entityType = "PROJECT",
                entityId = project.id,
                entityNumber = project.projectNumber,
                entityLabel = "Project #${project.projectNumber} — ${project.title}",
                summary = if (archived) {
                    "Archived Project #${project.projectNumber} (${project.title}). Project number remains permanently reserved."
                } else {
                    "Restored Project #${project.projectNumber} (${project.title})."
                },
                previousValue = project.archived.toString(),
                newValue = archived.toString(),
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = project.testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTestLead(uid: String, lead: Lead): Result<Unit> =
        deleteTestRecord(uid, "leads", lead.id, lead.testData, "Lead #${lead.leadNumber}")

    suspend fun deleteTestClient(uid: String, client: Client): Result<Unit> =
        deleteTestRecord(uid, "clients", client.id, client.testData, "Client #${client.clientNumber}")

    suspend fun deleteTestProject(uid: String, project: Project): Result<Unit> =
        deleteTestRecord(uid, "projects", project.id, project.testData, "Project #${project.projectNumber}")

    private suspend fun deleteTestRecord(
        uid: String,
        collectionName: String,
        docId: String,
        isTestData: Boolean,
        label: String,
    ): Result<Unit> {
        val path = "users/$uid/$collectionName/$docId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            require(docId.isNotBlank()) { "Document ID cannot be blank." }
            require(isTestData) {
                "$label is a production record and cannot be permanently deleted; archive it to preserve sequential numbering and audit history."
            }
            userDoc(uid).collection(collectionName).document(docId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun recordPayment(
        uid: String,
        client: Client,
        project: Project?,
        transactionType: PaymentTransactionType,
        amountMinor: Long,
        paymentDateMillis: Long,
        description: String,
        confirmed: Boolean = true,
        testData: Boolean = false,
    ): Result<PaymentRecord> {
        val path = "users/$uid/payments"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            require(amountMinor > 0L) { "Transaction amount must be greater than zero." }
            require(description.trim().isNotEmpty()) { "Payment description is required." }

            val paymentRef = paymentsCol(uid).document()
            val payment = PaymentRecord(
                id = paymentRef.id,
                clientId = client.id,
                clientNumber = client.clientNumber,
                clientBusinessName = client.businessName,
                projectId = project?.id,
                projectNumber = project?.projectNumber,
                transactionType = transactionType.name,
                currency = client.currency,
                amountMinor = amountMinor,
                paymentDateMillis = paymentDateMillis,
                description = description.trim(),
                confirmed = confirmed,
                reversed = false,
                testData = testData || client.testData,
            )

            val batch = db.batch()
            batch.set(paymentRef, payment.toCreateMap())
            val log = ActivityLog(
                action = "PAYMENT_RECORDED",
                entityType = "PAYMENT",
                entityId = paymentRef.id,
                entityNumber = client.clientNumber,
                entityLabel = "Client #${client.clientNumber} — ${client.businessName}",
                summary = "Recorded ${transactionType.label} of ${client.currency} ${amountMinor / 100.0} for Client #${client.clientNumber} (${client.businessName}): ${description.trim()}",
                newValue = "${client.currency} ${amountMinor / 100.0}",
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = testData || client.testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(payment)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun reversePayment(
        uid: String,
        payment: PaymentRecord,
        reason: String,
    ): Result<Unit> {
        val path = "users/$uid/payments/${payment.id}"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val cleanReason = reason.trim()
            require(cleanReason.isNotEmpty()) { "A reversal reason is required for the audit trail." }
            require(!payment.reversed) { "Transaction is already reversed." }

            val batch = db.batch()
            batch.update(
                paymentsCol(uid).document(payment.id),
                mapOf(
                    "reversed" to true,
                    "reversalReason" to cleanReason.take(500),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            val log = ActivityLog(
                action = "PAYMENT_REVERSED",
                entityType = "PAYMENT",
                entityId = payment.id,
                entityNumber = payment.clientNumber,
                entityLabel = "Client #${payment.clientNumber} — ${payment.clientBusinessName}",
                summary = "Reversed ${payment.typeEnum.label} (${payment.currency} ${payment.amountMinor / 100.0}) for Client #${payment.clientNumber}. Reason: $cleanReason",
                previousValue = "Active (${payment.currency} ${payment.amountMinor / 100.0})",
                newValue = "Reversed: $cleanReason",
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = payment.testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createFollowUp(
        uid: String,
        targetType: FollowUpTargetType,
        targetId: String,
        targetNumber: Long,
        targetName: String,
        scheduledDateMillis: Long,
        purpose: String,
        notes: String,
        testData: Boolean = false,
    ): Result<Unit> {
        val path = "users/$uid/followUps"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            require(purpose.trim().isNotEmpty()) { "Follow-up purpose is required." }
            val ref = followUpsCol(uid).document()
            val followUp = FollowUp(
                targetType = targetType.name,
                targetId = targetId,
                targetNumber = targetNumber,
                targetName = targetName,
                scheduledDateMillis = scheduledDateMillis,
                purpose = purpose.trim(),
                notes = notes.trim(),
                completed = false,
                testData = testData,
            )
            val batch = db.batch()
            batch.set(ref, followUp.toCreateMap())
            val log = ActivityLog(
                action = "FOLLOW_UP_CREATED",
                entityType = "FOLLOW_UP",
                entityId = ref.id,
                entityNumber = targetNumber,
                entityLabel = "${targetType.label} #$targetNumber — $targetName",
                summary = "Scheduled follow-up for ${targetType.label} #$targetNumber ($targetName): ${purpose.trim()}",
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun setFollowUpCompleted(uid: String, followUp: FollowUp, completed: Boolean): Result<Unit> {
        val path = "users/$uid/followUps/${followUp.id}"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val nowMs = System.currentTimeMillis()
            val updates = buildMap<String, Any> {
                put("completed", completed)
                if (completed) put("completedAtMillis", nowMs) else put("completedAtMillis", FieldValue.delete())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            val batch = db.batch()
            batch.update(followUpsCol(uid).document(followUp.id), updates)
            val log = ActivityLog(
                action = if (completed) "FOLLOW_UP_COMPLETED" else "FOLLOW_UP_REOPENED",
                entityType = "FOLLOW_UP",
                entityId = followUp.id,
                entityNumber = followUp.targetNumber,
                entityLabel = "${followUp.targetTypeEnum.label} #${followUp.targetNumber} — ${followUp.targetName}",
                summary = if (completed) {
                    "Completed follow-up for ${followUp.targetName}: ${followUp.purpose}"
                } else {
                    "Reopened follow-up for ${followUp.targetName}: ${followUp.purpose}"
                },
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = nowMs,
                testData = followUp.testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveMessageTemplate(
        uid: String,
        existingId: String?,
        category: MessageCategory,
        title: String,
        body: String,
    ): Result<Unit> {
        val path = "users/$uid/messageTemplates"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            require(title.trim().isNotEmpty() && body.trim().isNotEmpty()) { "Title and message body are required." }
            if (existingId.isNullOrBlank()) {
                val model = MessageTemplate(category = category.name, title = title.trim(), body = body.trim())
                templatesCol(uid).document().set(model.toCreateMap()).await()
            } else {
                templatesCol(uid).document(existingId).update(
                    mapOf(
                        "category" to category.name,
                        "title" to title.trim().take(160),
                        "body" to body.trim().take(4000),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessageTemplate(uid: String, templateId: String): Result<Unit> {
        val path = "users/$uid/messageTemplates/$templateId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            templatesCol(uid).document(templateId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addRejectedProspect(
        uid: String,
        businessName: String,
        phoneNumber: String,
        mapsLink: String,
        reason: RejectionReason,
        notes: String,
        defaultCountry: String,
        originalLead: Lead? = null,
        testData: Boolean = false,
    ): Result<Unit> {
        val path = "users/$uid/rejectedProspects"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val cleanName = businessName.trim()
            require(cleanName.isNotEmpty()) { "Business name is required." }
            val normPhone = PhoneNormalizer.normalize(phoneNumber, defaultCountry)
            val ref = rejectedCol(uid).document()
            val model = RejectedProspect(
                businessName = cleanName,
                phoneNumber = phoneNumber.trim(),
                normalizedPhone = normPhone,
                mapsLink = mapsLink.trim(),
                reason = reason.name,
                notes = notes.trim(),
                originalLeadNumber = originalLead?.leadNumber,
                testData = testData || (originalLead?.testData == true),
            )

            val batch = db.batch()
            batch.set(ref, model.toCreateMap())
            if (originalLead != null) {
                batch.update(
                    leadsCol(uid).document(originalLead.id),
                    mapOf(
                        "status" to LeadStatus.NOT_INTERESTED.name,
                        "archived" to true,
                        "latestUpdate" to "Moved to Rejected Prospects (${reason.label}).",
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            val log = ActivityLog(
                action = "REJECTED_PROSPECT_ADDED",
                entityType = "REJECTED_PROSPECT",
                entityId = ref.id,
                entityNumber = originalLead?.leadNumber,
                entityLabel = cleanName,
                summary = "Recorded rejected prospect '$cleanName' (${reason.label}).",
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = testData || (originalLead?.testData == true),
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveDomainHostingRecord(
        uid: String,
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
        testData: Boolean = false,
    ): Result<Unit> {
        val path = "users/$uid/domainsHosting"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val cleanDomain = domainName.trim()
            require(cleanDomain.isNotEmpty()) { "Domain name is required." }

            val batch = db.batch()
            val ref = if (existingId.isNullOrBlank()) domainsCol(uid).document() else domainsCol(uid).document(existingId)
            if (existingId.isNullOrBlank()) {
                val model = DomainHostingRecord(
                    clientId = client?.id,
                    clientNumber = client?.clientNumber,
                    clientBusinessName = client?.businessName.orEmpty(),
                    domainName = cleanDomain,
                    domainProvider = domainProvider.trim(),
                    domainRenewalDateMillis = domainRenewalDateMillis,
                    hostingProvider = hostingProvider.trim(),
                    hostingExpiryDateMillis = hostingExpiryDateMillis,
                    hostingCostMinor = hostingCostMinor.coerceAtLeast(0L),
                    hostingCurrency = hostingCurrency.name,
                    managementArrangement = managementArrangement.trim(),
                    notes = notes.trim(),
                    testData = testData,
                )
                batch.set(ref, model.toCreateMap())
            } else {
                val updates = buildMap<String, Any> {
                    if (client != null) {
                        put("clientId", client.id)
                        put("clientNumber", client.clientNumber)
                        put("clientBusinessName", client.businessName.take(160))
                    }
                    put("domainName", cleanDomain.take(255))
                    put("domainProvider", domainProvider.trim().take(120))
                    if (domainRenewalDateMillis != null) put("domainRenewalDateMillis", domainRenewalDateMillis)
                    put("hostingProvider", hostingProvider.trim().take(120))
                    if (hostingExpiryDateMillis != null) put("hostingExpiryDateMillis", hostingExpiryDateMillis)
                    put("hostingCostMinor", hostingCostMinor.coerceAtLeast(0L))
                    put("hostingCurrency", hostingCurrency.name)
                    put("managementArrangement", managementArrangement.trim().take(500))
                    put("notes", notes.trim().take(2000))
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                batch.update(ref, updates)
            }
            val log = ActivityLog(
                action = "DOMAIN_RECORD_SAVED",
                entityType = "DOMAIN_HOSTING",
                entityId = ref.id,
                entityNumber = client?.clientNumber,
                entityLabel = cleanDomain,
                summary = "Saved domain/hosting record for $cleanDomain.",
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = testData,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createChatThread(uid: String, role: AssistantRole, title: String): Result<ChatThread> {
        val path = "users/$uid/chatThreads"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val ref = chatThreadsCol(uid).document()
            val thread = ChatThread(
                id = ref.id,
                assistantRole = role.name,
                title = title.trim().ifBlank { "${role.defaultTitle} Chat" },
                lastMessagePreview = "",
            )
            ref.set(thread.toCreateMap()).await()
            Result.success(thread)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun renameChatThread(uid: String, threadId: String, newTitle: String): Result<Unit> {
        val path = "users/$uid/chatThreads/$threadId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            require(newTitle.trim().isNotEmpty()) { "Chat title cannot be empty." }
            chatThreadsCol(uid).document(threadId).update(
                mapOf(
                    "title" to newTitle.trim().take(120),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChatThread(uid: String, threadId: String): Result<Unit> {
        val path = "users/$uid/chatThreads/$threadId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val msgsSnap = chatThreadsCol(uid).document(threadId).collection("messages").get().await()
            val batch = db.batch()
            msgsSnap.documents.forEach { batch.delete(it.reference) }
            batch.delete(chatThreadsCol(uid).document(threadId))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun appendChatMessage(
        uid: String,
        threadId: String,
        role: AssistantRole,
        sender: ChatSender,
        text: String,
    ): Result<Unit> {
        val path = "users/$uid/chatThreads/$threadId/messages"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val nowMs = System.currentTimeMillis()
            val msgRef = chatThreadsCol(uid).document(threadId).collection("messages").document()
            val msg = ChatMessage(
                id = msgRef.id,
                threadId = threadId,
                assistantRole = role.name,
                sender = sender.name,
                text = text,
                timestampMillis = nowMs,
            )
            val batch = db.batch()
            batch.set(msgRef, msg.toCreateMap())
            batch.update(
                chatThreadsCol(uid).document(threadId),
                mapOf(
                    "lastMessagePreview" to text.replace('\n', ' ').take(180),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun applyBackupImport(uid: String, preview: BackupImportPreview): Result<String> {
        val path = "users/$uid"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val batch = db.batch()
            var count = 0

            preview.leadsToImport.forEach { lead ->
                val ref = if (lead.id.isNotBlank() && lead.id.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
                    leadsCol(uid).document(lead.id)
                } else leadsCol(uid).document()
                batch.set(ref, lead.toCreateMap())
                count++
            }
            preview.clientsToImport.forEach { client ->
                val ref = if (client.id.isNotBlank() && client.id.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
                    clientsCol(uid).document(client.id)
                } else clientsCol(uid).document()
                batch.set(ref, client.toCreateMap())
                count++
            }
            preview.projectsToImport.forEach { project ->
                val ref = if (project.id.isNotBlank() && project.id.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
                    projectsCol(uid).document(project.id)
                } else projectsCol(uid).document()
                batch.set(ref, project.toCreateMap())
                count++
            }
            preview.paymentsToImport.forEach { payment ->
                val ref = paymentsCol(uid).document()
                batch.set(ref, payment.toCreateMap())
                count++
            }

            val log = ActivityLog(
                action = "BACKUP_RESTORED",
                entityType = "SYSTEM",
                summary = "Imported $count non-conflicting records from JSON backup (${preview.conflicts.size} conflicts skipped).",
                actorEmail = currentUserEmail(),
                actorUid = activeUid,
                occurredAtMillis = System.currentTimeMillis(),
                testData = false,
            )
            batch.set(activityCol(uid).document(), log.toCreateMap())
            batch.commit().await()

            // Advance monotonic counters if imported numbers are higher
            val maxLead = preview.leadsToImport.maxOfOrNull { it.leadNumber } ?: 0L
            val maxClient = preview.clientsToImport.maxOfOrNull { it.clientNumber } ?: 0L
            val maxProject = preview.projectsToImport.maxOfOrNull { it.projectNumber } ?: 0L
            if (maxLead > 0 || maxClient > 0 || maxProject > 0) {
                db.runTransaction { tx ->
                    val snap = tx.get(counterDoc(uid))
                    val curLead = snap.getLong("lastLeadNumber") ?: 0L
                    val curClient = snap.getLong("lastClientNumber") ?: 0L
                    val curProject = snap.getLong("lastProjectNumber") ?: 0L
                    tx.update(
                        counterDoc(uid),
                        mapOf(
                            "lastLeadNumber" to maxOf(curLead, maxLead),
                            "lastClientNumber" to maxOf(curClient, maxClient),
                            "lastProjectNumber" to maxOf(curProject, maxProject),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }.await()
            }

            Result.success("Imported $count records cleanly (${preview.conflicts.size} conflicts skipped).")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun purgeTestData(uid: String): Result<Int> {
        val path = "users/$uid"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid)
            val collections = listOf(
                leadsCol(uid), clientsCol(uid), projectsCol(uid), paymentsCol(uid),
                followUpsCol(uid), rejectedCol(uid), domainsCol(uid), activityCol(uid)
            )
            var deleted = 0
            val batch = db.batch()
            for (col in collections) {
                val snap = col.whereEqualTo("testData", true).get().await()
                snap.documents.forEach {
                    batch.delete(it.reference)
                    deleted++
                }
            }
            if (deleted > 0) {
                batch.commit().await()
            }
            Result.success(deleted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
