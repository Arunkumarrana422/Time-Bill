package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.model.*
import com.example.ui.util.BackendIdGenerator
import com.example.ui.util.PayloadCryptoManager
import com.example.ui.util.isInitialNetworkConnected
import com.example.ui.util.isRealInternetWithDataWorking
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap

class TimeBillRepository(private val context: Context) {
    private val cachedProfiles = ConcurrentHashMap<String, UserProfile>()
    private val cachedCustomers = ConcurrentHashMap<String, List<Customer>>()
    private val cachedServices = ConcurrentHashMap<String, List<ServiceItem>>()
    private val cachedJobs = ConcurrentHashMap<String, List<Job>>()
    private val cachedPayments = ConcurrentHashMap<String, List<Payment>>()
    private val cachedExpenses = ConcurrentHashMap<String, List<Expense>>()

    fun getCachedUserProfile(userId: String): UserProfile? = cachedProfiles[userId]
    fun getCachedCustomers(userId: String): List<Customer>? = cachedCustomers[userId]
    fun getCachedServices(userId: String): List<ServiceItem>? = cachedServices[userId]
    fun getCachedJobs(userId: String): List<Job>? = cachedJobs[userId]
    fun getCachedPayments(userId: String): List<Payment>? = cachedPayments[userId]
    fun getCachedExpenses(userId: String): List<Expense>? = cachedExpenses[userId]

    private val db: FirebaseFirestore by lazy {
        val firestore = FirebaseFirestore.getInstance()
        try {
            val settings = com.google.firebase.firestore.FirebaseFirestoreSettings.Builder()
                .setPersistenceEnabled(false)
                .build()
            firestore.firestoreSettings = settings
        } catch (e: Exception) {
            Log.w("Repo", "Firestore settings error: ${e.message}")
        }
        firestore
    }
    private val appDb = AppDatabase.getDatabase(context)
    private val auth by lazy { Firebase.auth }
    private var profileListener: ListenerRegistration? = null

    private fun requireUserId(): String {
        return auth.currentUser?.uid ?: "local_offline_user"
    }

    private fun mergeProfiles(existing: UserProfile?, incoming: UserProfile): UserProfile {
        val authUser = auth.currentUser
        val authName = authUser?.displayName?.trim().orEmpty().takeIf { it.isNotBlank() && it != "Owner" }
        val authPhoto = authUser?.photoUrl?.toString().orEmpty()
        val authEmail = authUser?.email.orEmpty()
        val fallbackName = authName ?: BackendIdGenerator.deriveNameFromEmail(authEmail)

        val incomingCleanName = incoming.name.takeIf { it.isNotBlank() && it != "Owner" }
        val existingCleanName = existing?.name?.takeIf { it.isNotBlank() && it != "Owner" }
        val resolvedName = incomingCleanName ?: existingCleanName ?: fallbackName
        val resolvedPhoto = incoming.profilePhotoUri.ifBlank { existing?.profilePhotoUri.orEmpty() }.ifBlank { authPhoto }

        if (existing == null) {
            return incoming.copy(
                name = resolvedName,
                profilePhotoUri = resolvedPhoto
            )
        }
        return incoming.copy(
            userId = incoming.userId.ifBlank { existing.userId },
            name = resolvedName,
            businessName = incoming.businessName.ifBlank { existing.businessName },
            mobile = incoming.mobile.ifBlank { existing.mobile },
            address = incoming.address.ifBlank { existing.address },
            currency = incoming.currency.ifBlank { existing.currency },
            defaultRate = if (incoming.defaultRate > 0) incoming.defaultRate else existing.defaultRate,
            defaultService = incoming.defaultService.ifBlank { existing.defaultService },
            invoicePrefix = incoming.invoicePrefix.ifBlank { existing.invoicePrefix },
            paymentTerms = incoming.paymentTerms.ifBlank { existing.paymentTerms },
            isSetupComplete = incoming.isSetupComplete || existing.isSetupComplete,
            profilePhotoUri = resolvedPhoto
        )
    }

    // User Profile
    fun observeUserProfile(userId: String): Flow<UserProfile?> =
        appDb.userDao().observeUser(userId)
            .onStart { cachedProfiles[userId]?.let { emit(it) } }
            .onEach { if (it != null) cachedProfiles[userId] = it }

    suspend fun getUser(userId: String): UserProfile? {
        return withContext(Dispatchers.IO) {
            appDb.userDao().getUser(userId)
        }
    }

    suspend fun fetchAndCacheUserProfile(userId: String): UserProfile? {
        if (userId.isEmpty() || userId == "local_offline_user") return null
        return withContext(Dispatchers.IO) {
            try {
                val existing = appDb.userDao().getUser(userId)
                val authUser = auth.currentUser
                val authName = authUser?.displayName?.trim().orEmpty()
                val authPhoto = authUser?.photoUrl?.toString().orEmpty()
                val authEmail = authUser?.email.orEmpty()
                val fallbackName = if (authName.isNotBlank()) authName else BackendIdGenerator.deriveNameFromEmail(authEmail)

                var incoming: UserProfile? = null
                var needsEncryptionMigration = false
                if (isInitialNetworkConnected(context)) {
                    val doc = withTimeout(6000L) {
                        db.collection("users").document(userId).get().await()
                    }
                    if (doc.exists()) {
                        incoming = PayloadCryptoManager.decodeUserProfile(userId, doc)
                        needsEncryptionMigration = !PayloadCryptoManager.isStrictlyEncrypted(doc)
                    }
                }

                val merged = if (incoming != null) {
                    mergeProfiles(existing, incoming)
                } else {
                    val base = existing ?: UserProfile(userId = userId)
                    val baseName = base.name.takeIf { it.isNotBlank() && it != "Owner" } ?: fallbackName
                    base.copy(
                        name = baseName,
                        profilePhotoUri = base.profilePhotoUri.ifBlank { authPhoto }
                    )
                }

                appDb.userDao().insertUser(merged)

                // If Firestore had a blank name/photo or was unencrypted, update Firestore in encrypted payload format
                if (isInitialNetworkConnected(context) && incoming != null) {
                    if (needsEncryptionMigration ||
                        (incoming.name.isBlank() && merged.name.isNotBlank()) ||
                        (incoming.profilePhotoUri.isBlank() && merged.profilePhotoUri.isNotBlank())
                    ) {
                        try {
                            val encryptedPayload = PayloadCryptoManager.encryptUserProfile(userId, merged)
                            db.collection("users").document(userId).set(encryptedPayload).await()
                        } catch (e: Exception) {
                            Log.w("Repo", "Profile backfill error: ${e.message}")
                        }
                    }
                }
                return@withContext merged
            } catch (e: Exception) {
                Log.e("Repo", "fetchAndCacheUserProfile error: ${e.message}")
            }
            null
        }
    }

    suspend fun saveUserProfile(profile: UserProfile): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = if (profile.userId.isNotBlank()) profile.userId else auth.currentUser?.uid ?: "local_offline_user"
            val cleanProfile = profile.copy(userId = uid)
            var cloudSuccess = false
            if (uid.isNotEmpty() && uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    val encryptedPayload = PayloadCryptoManager.encryptUserProfile(uid, cleanProfile)
                    withTimeout(7000L) {
                        db.collection("users").document(uid).set(encryptedPayload).await()
                    }
                    cloudSuccess = true
                    Log.d("Repo", "Encrypted user profile synced successfully to Firestore for $uid")
                } catch (e: Exception) {
                    Log.e("Repo", "Firestore sync exception for user profile", e)
                }
            }
            // Save decrypted entity to local Room database so it is shown in the application
            appDb.userDao().insertUser(cleanProfile)
            cloudSuccess
        }
    }

    fun startRealtimeProfileListener(userId: String, scope: CoroutineScope) {
        if (userId.isEmpty() || userId == "local_offline_user") return
        if (!isInitialNetworkConnected(context)) return
        profileListener?.remove()
        try {
            profileListener = db.collection("users").document(userId).addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("Repo", "Realtime user profile listener error", error)
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    val incoming = PayloadCryptoManager.decodeUserProfile(userId, snapshot)
                    if (incoming != null) {
                        scope.launch(Dispatchers.IO) {
                            val existing = appDb.userDao().getUser(userId)
                            val merged = mergeProfiles(existing, incoming)
                            appDb.userDao().insertUser(merged)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("Repo", "Failed to start user profile listener", e)
        }
    }

    // Customers
    fun observeCustomers(userId: String): Flow<List<Customer>> =
        appDb.customerDao().observeCustomers(userId)
            .onStart { cachedCustomers[userId]?.let { emit(it) } }
            .onEach { cachedCustomers[userId] = it }

    suspend fun isCustomerNameDuplicate(userId: String, name: String, excludeCustomerId: String = ""): Boolean {
        return withContext(Dispatchers.IO) {
            val customers = appDb.customerDao().getCustomersList(userId)
            val normalized = name.trim().lowercase().replace(Regex("\\s+"), " ")
            customers.any { it.customerId != excludeCustomerId && it.name.trim().lowercase().replace(Regex("\\s+"), " ") == normalized }
        }
    }

    suspend fun saveCustomer(customer: Customer): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = requireUserId()
            if (isCustomerNameDuplicate(uid, customer.name, customer.customerId)) {
                return@withContext false
            }
            val enriched = customer.copy(
                summary = customer.summary.ifBlank { BackendIdGenerator.customerSummary(customer) },
                updatedAtFormatted = customer.updatedAtFormatted.ifBlank { BackendIdGenerator.formatTimestamp(customer.updatedAt) }
            )
            var cloudSuccess = false
            if (uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    val encryptedPayload = PayloadCryptoManager.encryptCustomer(uid, enriched)
                    withTimeout(7000L) {
                        db.collection("users").document(uid).collection("customers").document(enriched.customerId)
                            .set(encryptedPayload)
                            .await()
                    }
                    cloudSuccess = true
                    Log.d("Repo", "Encrypted customer saved in Firestore: ${enriched.customerId}")
                } catch (e: Exception) {
                    Log.e("Repo", "Customer sync exception in Firestore", e)
                }
            }
            // Store decrypted entity in Room database so it appears in application
            appDb.customerDao().insertCustomer(enriched)
            cloudSuccess
        }
    }

    suspend fun deleteCustomer(customer: Customer): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = requireUserId()
            var cloudSuccess = false
            if (uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    withTimeout(7000L) {
                        db.collection("users").document(uid).collection("customers").document(customer.customerId)
                            .delete()
                            .await()
                    }
                    cloudSuccess = true
                } catch (e: Exception) {
                    Log.e("Repo", "Delete customer exception in Firestore", e)
                }
            }
            appDb.customerDao().deleteCustomer(customer)
            cloudSuccess
        }
    }

    // Services
    fun observeServices(userId: String): Flow<List<ServiceItem>> =
        appDb.serviceDao().observeServices(userId)
            .onStart { cachedServices[userId]?.let { emit(it) } }
            .onEach { cachedServices[userId] = it }

    suspend fun saveService(service: ServiceItem): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = requireUserId()
            var cloudSuccess = false
            if (uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    val encryptedPayload = PayloadCryptoManager.encryptService(uid, service)
                    withTimeout(7000L) {
                        db.collection("users").document(uid).collection("services").document(service.serviceId)
                            .set(encryptedPayload)
                            .await()
                    }
                    cloudSuccess = true
                    Log.d("Repo", "Encrypted service saved in Firestore: ${service.serviceId}")
                } catch (e: Exception) {
                    Log.e("Repo", "Service sync exception in Firestore", e)
                }
            }
            appDb.serviceDao().insertService(service)
            cloudSuccess
        }
    }

    // Jobs
    fun observeJobs(userId: String): Flow<List<Job>> =
        appDb.jobDao().observeJobs(userId)
            .onStart { cachedJobs[userId]?.let { emit(it) } }
            .onEach { cachedJobs[userId] = it }

    suspend fun getJob(jobId: String): Job? {
        return withContext(Dispatchers.IO) {
            appDb.jobDao().getJobById(jobId)
        }
    }

    suspend fun saveJob(job: Job): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = requireUserId()
            val enriched = job.copy(
                summary = job.summary.ifBlank { BackendIdGenerator.jobSummary(job) },
                createdAtFormatted = job.createdAtFormatted.ifBlank { BackendIdGenerator.formatTimestamp(job.createdAt) }
            )
            var cloudSuccess = false
            if (uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    val encryptedPayload = PayloadCryptoManager.encryptJob(uid, enriched)
                    withTimeout(7000L) {
                        db.collection("users").document(uid).collection("jobs").document(enriched.jobId)
                            .set(encryptedPayload)
                            .await()
                    }
                    cloudSuccess = true
                    Log.d("Repo", "Encrypted job saved in Firestore: ${enriched.jobId}")
                } catch (e: Exception) {
                    Log.e("Repo", "Job sync exception in Firestore", e)
                }
            }
            appDb.jobDao().insertJob(enriched)
            cloudSuccess
        }
    }

    suspend fun deleteJob(job: Job): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = requireUserId()
            var cloudSuccess = false
            if (uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    withTimeout(7000L) {
                        db.collection("users").document(uid).collection("jobs").document(job.jobId)
                            .delete()
                            .await()
                    }
                    cloudSuccess = true
                } catch (e: Exception) {
                    Log.e("Repo", "Delete job exception in Firestore", e)
                }
            }
            appDb.jobDao().deleteJob(job)
            cloudSuccess
        }
    }

    // Payments
    fun observePayments(userId: String): Flow<List<Payment>> =
        appDb.paymentDao().observePayments(userId)
            .onStart { cachedPayments[userId]?.let { emit(it) } }
            .onEach { cachedPayments[userId] = it }

    suspend fun savePayment(payment: Payment): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = requireUserId()
            val enriched = payment.copy(
                summary = payment.summary.ifBlank { BackendIdGenerator.paymentSummary(payment) },
                createdAtFormatted = payment.createdAtFormatted.ifBlank { BackendIdGenerator.formatTimestamp(payment.createdAt) }
            )
            var cloudSuccess = false
            if (uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    val encryptedPayload = PayloadCryptoManager.encryptPayment(uid, enriched)
                    withTimeout(7000L) {
                        db.collection("users").document(uid).collection("payments").document(enriched.paymentId)
                            .set(encryptedPayload)
                            .await()
                    }
                    cloudSuccess = true
                    Log.d("Repo", "Encrypted payment saved in Firestore: ${enriched.paymentId}")
                } catch (e: Exception) {
                    Log.e("Repo", "Payment sync exception in Firestore", e)
                }
            }
            appDb.paymentDao().insertPayment(enriched)
            cloudSuccess
        }
    }

    suspend fun deletePayment(payment: Payment): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = requireUserId()
            var cloudSuccess = false
            if (uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    withTimeout(7000L) {
                        db.collection("users").document(uid).collection("payments").document(payment.paymentId)
                            .delete()
                            .await()
                    }
                    cloudSuccess = true
                } catch (e: Exception) {
                    Log.e("Repo", "Delete payment exception in Firestore", e)
                }
            }
            appDb.paymentDao().deletePayment(payment)
            cloudSuccess
        }
    }

    // Expenses
    fun observeExpenses(userId: String): Flow<List<Expense>> =
        appDb.expenseDao().observeExpenses(userId)
            .onStart { cachedExpenses[userId]?.let { emit(it) } }
            .onEach { cachedExpenses[userId] = it }

    suspend fun saveExpense(expense: Expense): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = requireUserId()
            val enriched = expense.copy(
                summary = expense.summary.ifBlank { BackendIdGenerator.expenseSummary(expense) },
                createdAtFormatted = expense.createdAtFormatted.ifBlank { BackendIdGenerator.formatTimestamp(expense.createdAt) }
            )
            var cloudSuccess = false
            if (uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    val encryptedPayload = PayloadCryptoManager.encryptExpense(uid, enriched)
                    withTimeout(7000L) {
                        db.collection("users").document(uid).collection("expenses").document(enriched.expenseId)
                            .set(encryptedPayload)
                            .await()
                    }
                    cloudSuccess = true
                    Log.d("Repo", "Encrypted expense saved in Firestore: ${enriched.expenseId}")
                } catch (e: Exception) {
                    Log.e("Repo", "Expense sync exception in Firestore", e)
                }
            }
            appDb.expenseDao().insertExpense(enriched)
            cloudSuccess
        }
    }

    suspend fun deleteExpense(expense: Expense): Boolean {
        return withContext(Dispatchers.IO) {
            val uid = requireUserId()
            var cloudSuccess = false
            if (uid != "local_offline_user" && isInitialNetworkConnected(context)) {
                try {
                    withTimeout(7000L) {
                        db.collection("users").document(uid).collection("expenses").document(expense.expenseId)
                            .delete()
                            .await()
                    }
                    cloudSuccess = true
                } catch (e: Exception) {
                    Log.e("Repo", "Delete expense exception in Firestore", e)
                }
            }
            appDb.expenseDao().deleteExpense(expense)
            cloudSuccess
        }
    }

    suspend fun seedDefaultServicesIfNeeded(userId: String) {
        withContext(Dispatchers.IO) {
            val existing = appDb.serviceDao().getServicesList(userId)
            if (existing.isEmpty()) {
                val defaultServices = listOf(
                    ServiceItem(serviceId = BackendIdGenerator.generateServiceId("Ploughing / जुताई"), userId = userId, name = "Ploughing / जुताई", description = "Tractor field ploughing", hourlyRate = 600.0),
                    ServiceItem(serviceId = BackendIdGenerator.generateServiceId("Rotavator / रोटावेटर"), userId = userId, name = "Rotavator / रोटावेटर", description = "Fine soil preparation", hourlyRate = 800.0),
                    ServiceItem(serviceId = BackendIdGenerator.generateServiceId("Cultivator / कल्टीवेटर"), userId = userId, name = "Cultivator / कल्टीवेटर", description = "Soil loosening & weed removal", hourlyRate = 500.0),
                    ServiceItem(serviceId = BackendIdGenerator.generateServiceId("Harvester / कटाई"), userId = userId, name = "Harvester / कटाई", description = "Crop harvesting", hourlyRate = 1200.0),
                    ServiceItem(serviceId = BackendIdGenerator.generateServiceId("Thresher / थ्रेशर"), userId = userId, name = "Thresher / थ्रेशर", description = "Grain separation", hourlyRate = 700.0),
                    ServiceItem(serviceId = BackendIdGenerator.generateServiceId("Trolley Transport / ट्रॉली ढुलाई"), userId = userId, name = "Trolley Transport / ट्रॉली ढुलाई", description = "Goods & crop transportation", hourlyRate = 500.0),
                    ServiceItem(serviceId = BackendIdGenerator.generateServiceId("Spraying / कीटनाशक छिड़काव"), userId = userId, name = "Spraying / कीटनाशक छिड़काव", description = "Pesticide & fertilizer spray", hourlyRate = 400.0),
                    ServiceItem(serviceId = BackendIdGenerator.generateServiceId("General Work / सामान्य कार्य"), userId = userId, name = "General Work / सामान्य कार्य", description = "General hourly machinery work", hourlyRate = 500.0)
                )
                defaultServices.forEach { service ->
                    saveService(service)
                }
            }
        }
    }

    data class OrganizeBackendResult(
        val customersUpdated: Int = 0,
        val jobsUpdated: Int = 0,
        val paymentsUpdated: Int = 0,
        val expensesUpdated: Int = 0,
        val servicesUpdated: Int = 0,
        val message: String = ""
    )

    private fun isOpaqueDocumentId(id: String, prefix: String): Boolean {
        if (!id.startsWith("${prefix}_")) return false
        val token = id.removePrefix("${prefix}_")
        return token.length == 16 && token.all { it in '0'..'9' || it in 'a'..'f' }
    }

    suspend fun organizeAndCleanBackend(userId: String): OrganizeBackendResult {
        return withContext(Dispatchers.IO) {
            if (userId.isEmpty() || userId == "local_offline_user") {
                return@withContext OrganizeBackendResult(message = "Local offline user (No Cloud Firestore connected)")
            }
            if (!isInitialNetworkConnected(context)) {
                return@withContext OrganizeBackendResult(message = "Internet connection required to organize Cloud Firestore")
            }

            var custCount = 0
            var jobCount = 0
            var payCount = 0
            var expCount = 0
            var srvCount = 0

            try {
                val customerIdMap = mutableMapOf<String, String>()
                val jobIdMap = mutableMapOf<String, String>()

                // 0. User Profile encryption check
                val userDoc = withTimeout(10000L) {
                    db.collection("users").document(userId).get().await()
                }
                if (userDoc.exists()) {
                    val profile = PayloadCryptoManager.decodeUserProfile(userId, userDoc)
                    if (profile != null && !PayloadCryptoManager.isStrictlyEncrypted(userDoc)) {
                        db.collection("users").document(userId)
                            .set(PayloadCryptoManager.encryptUserProfile(userId, profile))
                            .await()
                    }
                }

                // 1. Customers
                val customersSnap = withTimeout(15000L) {
                    db.collection("users").document(userId).collection("customers").get().await()
                }
                for (doc in customersSnap.documents) {
                    val cust = PayloadCryptoManager.decodeCustomer(userId, doc) ?: continue
                    val oldId = cust.customerId.ifBlank { doc.id }
                    val needsOpaqueId = !isOpaqueDocumentId(oldId, "CUST")

                    val newId = if (needsOpaqueId) {
                        BackendIdGenerator.generateCustomerId(cust.name, cust.mobile)
                    } else oldId

                    val enriched = cust.copy(
                        customerId = newId,
                        summary = BackendIdGenerator.customerSummary(cust),
                        updatedAtFormatted = BackendIdGenerator.formatTimestamp(cust.updatedAt)
                    )
                    val encryptedPayload = PayloadCryptoManager.encryptCustomer(userId, enriched)

                    if (newId != oldId) {
                        customerIdMap[oldId] = newId
                        db.collection("users").document(userId).collection("customers").document(newId).set(encryptedPayload).await()
                        db.collection("users").document(userId).collection("customers").document(oldId).delete().await()
                        appDb.customerDao().deleteCustomerById(oldId)
                        appDb.customerDao().insertCustomer(enriched)
                        custCount++
                    } else {
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc)) {
                            db.collection("users").document(userId).collection("customers").document(newId).set(encryptedPayload).await()
                            custCount++
                        }
                        appDb.customerDao().insertCustomer(enriched)
                    }
                }

                // 2. Jobs
                val jobsSnap = withTimeout(15000L) {
                    db.collection("users").document(userId).collection("jobs").get().await()
                }
                for (doc in jobsSnap.documents) {
                    val job = PayloadCryptoManager.decodeJob(userId, doc) ?: continue
                    val oldId = job.jobId.ifBlank { doc.id }
                    val needsOpaqueId = !isOpaqueDocumentId(oldId, "JOB")
                    val mappedCustomerId = customerIdMap[job.customerId] ?: job.customerId

                    val newId = if (needsOpaqueId) {
                        BackendIdGenerator.generateJobId(job.customerName, job.serviceName, job.date, job.finalAmount)
                    } else oldId

                    val enriched = job.copy(
                        jobId = newId,
                        customerId = mappedCustomerId,
                        summary = BackendIdGenerator.jobSummary(job),
                        createdAtFormatted = BackendIdGenerator.formatTimestamp(job.createdAt)
                    )
                    val encryptedPayload = PayloadCryptoManager.encryptJob(userId, enriched)

                    if (newId != oldId || mappedCustomerId != job.customerId) {
                        jobIdMap[oldId] = newId
                        db.collection("users").document(userId).collection("jobs").document(newId).set(encryptedPayload).await()
                        if (newId != oldId) {
                            db.collection("users").document(userId).collection("jobs").document(oldId).delete().await()
                            appDb.jobDao().deleteJob(job)
                        }
                        appDb.jobDao().insertJob(enriched)
                        jobCount++
                    } else {
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc)) {
                            db.collection("users").document(userId).collection("jobs").document(newId).set(encryptedPayload).await()
                            jobCount++
                        }
                        appDb.jobDao().insertJob(enriched)
                    }
                }

                // 3. Payments
                val paymentsSnap = withTimeout(15000L) {
                    db.collection("users").document(userId).collection("payments").get().await()
                }
                for (doc in paymentsSnap.documents) {
                    val pay = PayloadCryptoManager.decodePayment(userId, doc) ?: continue
                    val oldId = pay.paymentId.ifBlank { doc.id }
                    val needsOpaqueId = !isOpaqueDocumentId(oldId, "PAY")
                    val mappedCustomerId = customerIdMap[pay.customerId] ?: pay.customerId
                    val mappedJobId = jobIdMap[pay.jobId] ?: pay.jobId

                    val newId = if (needsOpaqueId) {
                        BackendIdGenerator.generatePaymentId(pay.customerName, pay.amount, pay.method, pay.date)
                    } else oldId

                    val enriched = pay.copy(
                        paymentId = newId,
                        customerId = mappedCustomerId,
                        jobId = mappedJobId,
                        summary = BackendIdGenerator.paymentSummary(pay),
                        createdAtFormatted = BackendIdGenerator.formatTimestamp(pay.createdAt)
                    )
                    val encryptedPayload = PayloadCryptoManager.encryptPayment(userId, enriched)

                    if (newId != oldId || mappedCustomerId != pay.customerId || mappedJobId != pay.jobId) {
                        db.collection("users").document(userId).collection("payments").document(newId).set(encryptedPayload).await()
                        if (newId != oldId) {
                            db.collection("users").document(userId).collection("payments").document(oldId).delete().await()
                            appDb.paymentDao().deletePayment(pay)
                        }
                        appDb.paymentDao().insertPayment(enriched)
                        payCount++
                    } else {
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc)) {
                            db.collection("users").document(userId).collection("payments").document(newId).set(encryptedPayload).await()
                            payCount++
                        }
                        appDb.paymentDao().insertPayment(enriched)
                    }
                }

                // 4. Expenses
                val expensesSnap = withTimeout(15000L) {
                    db.collection("users").document(userId).collection("expenses").get().await()
                }
                for (doc in expensesSnap.documents) {
                    val exp = PayloadCryptoManager.decodeExpense(userId, doc) ?: continue
                    val oldId = exp.expenseId.ifBlank { doc.id }
                    val needsOpaqueId = !isOpaqueDocumentId(oldId, "EXP")

                    val newId = if (needsOpaqueId) {
                        BackendIdGenerator.generateExpenseId(exp.category, exp.amount, exp.date)
                    } else oldId

                    val enriched = exp.copy(
                        expenseId = newId,
                        summary = BackendIdGenerator.expenseSummary(exp),
                        createdAtFormatted = BackendIdGenerator.formatTimestamp(exp.createdAt)
                    )
                    val encryptedPayload = PayloadCryptoManager.encryptExpense(userId, enriched)

                    if (newId != oldId) {
                        db.collection("users").document(userId).collection("expenses").document(newId).set(encryptedPayload).await()
                        db.collection("users").document(userId).collection("expenses").document(oldId).delete().await()
                        appDb.expenseDao().deleteExpense(exp)
                        appDb.expenseDao().insertExpense(enriched)
                        expCount++
                    } else {
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc)) {
                            db.collection("users").document(userId).collection("expenses").document(newId).set(encryptedPayload).await()
                            expCount++
                        }
                        appDb.expenseDao().insertExpense(enriched)
                    }
                }

                // 5. Services
                val servicesSnap = withTimeout(15000L) {
                    db.collection("users").document(userId).collection("services").get().await()
                }
                for (doc in servicesSnap.documents) {
                    val srv = PayloadCryptoManager.decodeService(userId, doc) ?: continue
                    val oldId = srv.serviceId.ifBlank { doc.id }
                    val needsOpaqueId = !isOpaqueDocumentId(oldId, "SRV")

                    val newId = if (needsOpaqueId) {
                        BackendIdGenerator.generateServiceId(srv.name)
                    } else oldId

                    val enriched = srv.copy(serviceId = newId)
                    val encryptedPayload = PayloadCryptoManager.encryptService(userId, enriched)

                    if (newId != oldId) {
                        db.collection("users").document(userId).collection("services").document(newId).set(encryptedPayload).await()
                        db.collection("users").document(userId).collection("services").document(oldId).delete().await()
                        appDb.serviceDao().deleteService(srv)
                        appDb.serviceDao().insertService(enriched)
                        srvCount++
                    } else {
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc)) {
                            db.collection("users").document(userId).collection("services").document(newId).set(encryptedPayload).await()
                            srvCount++
                        }
                        appDb.serviceDao().insertService(enriched)
                    }
                }

                OrganizeBackendResult(
                    customersUpdated = custCount,
                    jobsUpdated = jobCount,
                    paymentsUpdated = payCount,
                    expensesUpdated = expCount,
                    servicesUpdated = srvCount,
                    message = "Success: $payCount payments, $jobCount jobs, $custCount customers encrypted in payload format in Cloud Firestore."
                )
            } catch (e: Exception) {
                Log.e("Repo", "Error organizing backend: ${e.message}", e)
                OrganizeBackendResult(message = "Encryption migration completed with note: ${e.message}")
            }
        }
    }

    suspend fun syncDataFromFirestore(userId: String) {
        if (userId.isEmpty() || userId == "local_offline_user") return
        if (!isInitialNetworkConnected(context)) {
            Log.d("Repo", "No internet connection: Skipping Firestore sync")
            return
        }
        withContext(Dispatchers.IO) {
            try {
                var needsFullOrganize = false

                val userDoc = withTimeout(6000L) {
                    db.collection("users").document(userId).get().await()
                }
                if (userDoc.exists()) {
                    val incoming = PayloadCryptoManager.decodeUserProfile(userId, userDoc)
                    if (incoming != null) {
                        val existing = appDb.userDao().getUser(userId)
                        val merged = mergeProfiles(existing, incoming)
                        appDb.userDao().insertUser(merged)
                        if (!PayloadCryptoManager.isStrictlyEncrypted(userDoc)) {
                            db.collection("users").document(userId)
                                .set(PayloadCryptoManager.encryptUserProfile(userId, merged))
                                .await()
                        }
                    }
                }

                val customersSnap = withTimeout(6000L) {
                    db.collection("users").document(userId).collection("customers").get().await()
                }
                for (doc in customersSnap.documents) {
                    val customer = PayloadCryptoManager.decodeCustomer(userId, doc)
                    if (customer != null) {
                        appDb.customerDao().insertCustomer(customer)
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc) || !isOpaqueDocumentId(doc.id, "CUST")) {
                            needsFullOrganize = true
                        }
                    }
                }

                val servicesSnap = withTimeout(6000L) {
                    db.collection("users").document(userId).collection("services").get().await()
                }
                for (doc in servicesSnap.documents) {
                    val service = PayloadCryptoManager.decodeService(userId, doc)
                    if (service != null) {
                        appDb.serviceDao().insertService(service)
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc) || !isOpaqueDocumentId(doc.id, "SRV")) {
                            needsFullOrganize = true
                        }
                    }
                }

                val jobsSnap = withTimeout(6000L) {
                    db.collection("users").document(userId).collection("jobs").get().await()
                }
                for (doc in jobsSnap.documents) {
                    val job = PayloadCryptoManager.decodeJob(userId, doc)
                    if (job != null) {
                        appDb.jobDao().insertJob(job)
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc) || !isOpaqueDocumentId(doc.id, "JOB")) {
                            needsFullOrganize = true
                        }
                    }
                }

                val paymentsSnap = withTimeout(6000L) {
                    db.collection("users").document(userId).collection("payments").get().await()
                }
                for (doc in paymentsSnap.documents) {
                    val payment = PayloadCryptoManager.decodePayment(userId, doc)
                    if (payment != null) {
                        appDb.paymentDao().insertPayment(payment)
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc) || !isOpaqueDocumentId(doc.id, "PAY")) {
                            needsFullOrganize = true
                        }
                    }
                }

                val expensesSnap = withTimeout(6000L) {
                    db.collection("users").document(userId).collection("expenses").get().await()
                }
                for (doc in expensesSnap.documents) {
                    val expense = PayloadCryptoManager.decodeExpense(userId, doc)
                    if (expense != null) {
                        appDb.expenseDao().insertExpense(expense)
                        if (!PayloadCryptoManager.isStrictlyEncrypted(doc) || !isOpaqueDocumentId(doc.id, "EXP")) {
                            needsFullOrganize = true
                        }
                    }
                }

                // Automatically migrate any legacy unencrypted or readable-ID documents to strictly encrypted payload format
                if (needsFullOrganize) {
                    organizeAndCleanBackend(userId)
                }
            } catch (e: Exception) {
                Log.e("Repo", "Error syncing data from Firestore: ${e.message}", e)
            }
        }
    }

    suspend fun eraseAllUserDataExceptProfile(userId: String) {
        withContext(Dispatchers.IO) {
            // 1. Delete all local Room data for this user except UserProfile
            appDb.customerDao().deleteAllCustomers(userId)
            appDb.jobDao().deleteAllJobs(userId)
            appDb.paymentDao().deleteAllPayments(userId)
            appDb.expenseDao().deleteAllExpenses(userId)
            appDb.serviceDao().deleteAllServices(userId)

            // Stop any running or active timer
            try {
                com.example.service.TimerStateManager.stopTimer(context)
            } catch (e: Exception) {
                Log.e("Repo", "Error stopping timer on erase", e)
            }

            // 2. Delete all user data in Firestore except users/{userId} profile document
            if (userId.isNotEmpty() && userId != "local_offline_user") {
                val subcollections = listOf("customers", "jobs", "payments", "expenses", "services")
                for (col in subcollections) {
                    try {
                        val snapshot = withTimeout(8000L) {
                            db.collection("users").document(userId).collection(col).get().await()
                        }
                        val docs = snapshot.documents
                        if (docs.isNotEmpty()) {
                            val chunks = docs.chunked(450)
                            for (chunk in chunks) {
                                val batch = db.batch()
                                for (doc in chunk) {
                                    batch.delete(doc.reference)
                                }
                                batch.commit().await()
                            }
                        }
                        Log.d("Repo", "Successfully erased Firestore subcollection $col for user $userId")
                    } catch (e: Exception) {
                        Log.e("Repo", "Error deleting Firestore subcollection $col", e)
                    }
                }
            }
        }
    }
}
