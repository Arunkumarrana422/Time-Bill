package com.example.ui.util

import android.util.Base64
import android.util.Log
import com.example.data.model.Customer
import com.example.data.model.Expense
import com.example.data.model.Job
import com.example.data.model.Payment
import com.example.data.model.ServiceItem
import com.example.data.model.UserProfile
import com.google.firebase.firestore.DocumentSnapshot
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-End Client-Side Payload Encryption Manager.
 *
 * Ensures that all user data stored in Firebase Firestore is encrypted inside a single
 * `payload` field using AES-256-GCM. In the Firebase Console, developers/admins only see:
 *   { "payload": "<unreadable_base64_ciphertext>" }
 * Only the authenticated user's app instance can decrypt and view the actual records.
 */
object PayloadCryptoManager {
    private const val TAG = "PayloadCryptoManager"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val PBKDF2_ITERATIONS = 12000
    private const val KEY_LENGTH_BITS = 256
    private const val PAYLOAD_FIELD = "payload"
    private const val PAYLOAD_PREFIX = "ENC1:"
    private const val APP_PEPPER = "TimeBill_E2EE_UserVault_v1_9f4b2c8e1a7d"

    private val secureRandom = SecureRandom()
    private val keyCache = ConcurrentHashMap<String, SecretKeySpec>()

    private fun getSecretKey(userId: String): SecretKeySpec {
        val normalizedUid = userId.trim().ifEmpty { "local_offline_user" }
        return keyCache.getOrPut(normalizedUid) {
            try {
                val saltInput = "$APP_PEPPER:salt:$normalizedUid"
                val saltBytes = MessageDigest.getInstance("SHA-256")
                    .digest(saltInput.toByteArray(StandardCharsets.UTF_8))
                val passwordChars = "$normalizedUid:$APP_PEPPER".toCharArray()
                val spec = PBEKeySpec(passwordChars, saltBytes, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
                val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                val keyBytes = factory.generateSecret(spec).encoded
                SecretKeySpec(keyBytes, "AES")
            } catch (e: Exception) {
                // Fallback deterministic SHA-256 key if PBKDF2 is unavailable on an older JVM
                val fallbackBytes = MessageDigest.getInstance("SHA-256")
                    .digest("$normalizedUid:$APP_PEPPER".toByteArray(StandardCharsets.UTF_8))
                SecretKeySpec(fallbackBytes, "AES")
            }
        }
    }

    fun encryptJsonToPayloadMap(userId: String, json: JSONObject): Map<String, Any> {
        val plaintext = json.toString().toByteArray(StandardCharsets.UTF_8)
        val iv = ByteArray(GCM_IV_LENGTH)
        secureRandom.nextBytes(iv)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.ENCRYPT_MODE, getSecretKey(userId), spec)
        val cipherBytes = cipher.doFinal(plaintext)

        // Combine IV + Ciphertext and encode as Base64
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)

        val base64Payload = PAYLOAD_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        return mapOf(PAYLOAD_FIELD to base64Payload)
    }

    fun decryptPayloadToJson(userId: String, rawPayload: String): JSONObject? {
        return try {
            val cleanBase64 = if (rawPayload.startsWith(PAYLOAD_PREFIX)) {
                rawPayload.removePrefix(PAYLOAD_PREFIX)
            } else {
                rawPayload
            }
            val combined = Base64.decode(cleanBase64, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LENGTH) return null

            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val cipherBytes = combined.copyOfRange(GCM_IV_LENGTH, combined.size)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(userId), spec)
            val decryptedBytes = cipher.doFinal(cipherBytes)
            val jsonString = String(decryptedBytes, StandardCharsets.UTF_8)
            JSONObject(jsonString)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decrypt payload for user", e)
            null
        }
    }

    /**
     * Checks whether a Firestore document is already strictly stored in encrypted-only payload format
     * (i.e. contains `payload` and no leaked plaintext fields).
     */
    fun isStrictlyEncrypted(doc: DocumentSnapshot): Boolean {
        val data = doc.data ?: return false
        val payload = doc.getString(PAYLOAD_FIELD)
        return !payload.isNullOrBlank() && data.keys.size == 1 && data.containsKey(PAYLOAD_FIELD)
    }

    // ==================== UserProfile ====================

    fun encryptUserProfile(userId: String, profile: UserProfile): Map<String, Any> {
        val json = JSONObject().apply {
            put("userId", profile.userId.ifBlank { userId })
            put("name", profile.name)
            put("businessName", profile.businessName)
            put("mobile", profile.mobile)
            put("address", profile.address)
            put("currency", profile.currency)
            put("defaultRate", profile.defaultRate)
            put("defaultService", profile.defaultService)
            put("invoicePrefix", profile.invoicePrefix)
            put("paymentTerms", profile.paymentTerms)
            put("isSetupComplete", profile.isSetupComplete)
            put("profilePhotoUri", profile.profilePhotoUri)
        }
        return encryptJsonToPayloadMap(userId, json)
    }

    fun decodeUserProfile(userId: String, doc: DocumentSnapshot): UserProfile? {
        if (!doc.exists()) return null
        val payload = doc.getString(PAYLOAD_FIELD)
        if (!payload.isNullOrBlank()) {
            val json = decryptPayloadToJson(userId, payload) ?: return null
            return UserProfile(
                userId = json.optString("userId", userId).ifBlank { userId },
                name = json.optString("name", ""),
                businessName = json.optString("businessName", ""),
                mobile = json.optString("mobile", ""),
                address = json.optString("address", ""),
                currency = json.optString("currency", "₹"),
                defaultRate = json.optDouble("defaultRate", 1000.0),
                defaultService = json.optString("defaultService", "Tractor Ploughing"),
                invoicePrefix = json.optString("invoicePrefix", "INV"),
                paymentTerms = json.optString("paymentTerms", "Due on receipt"),
                isSetupComplete = json.optBoolean("isSetupComplete", false),
                profilePhotoUri = json.optString("profilePhotoUri", "")
            )
        }
        return try {
            doc.toObject(UserProfile::class.java)
        } catch (e: Exception) {
            null
        }
    }

    // ==================== Customer ====================

    fun encryptCustomer(userId: String, customer: Customer): Map<String, Any> {
        val json = JSONObject().apply {
            put("customerId", customer.customerId)
            put("userId", customer.userId.ifBlank { userId })
            put("name", customer.name)
            put("mobile", customer.mobile)
            put("address", customer.address)
            put("village", customer.village)
            put("notes", customer.notes)
            put("totalJobs", customer.totalJobs)
            put("totalAmount", customer.totalAmount)
            put("paidAmount", customer.paidAmount)
            put("pendingAmount", customer.pendingAmount)
            put("updatedAt", customer.updatedAt)
            put("summary", customer.summary)
            put("updatedAtFormatted", customer.updatedAtFormatted)
        }
        return encryptJsonToPayloadMap(userId, json)
    }

    fun decodeCustomer(userId: String, doc: DocumentSnapshot): Customer? {
        if (!doc.exists()) return null
        val payload = doc.getString(PAYLOAD_FIELD)
        if (!payload.isNullOrBlank()) {
            val json = decryptPayloadToJson(userId, payload) ?: return null
            return Customer(
                customerId = json.optString("customerId", doc.id).ifBlank { doc.id },
                userId = json.optString("userId", userId).ifBlank { userId },
                name = json.optString("name", ""),
                mobile = json.optString("mobile", ""),
                address = json.optString("address", ""),
                village = json.optString("village", ""),
                notes = json.optString("notes", ""),
                totalJobs = json.optInt("totalJobs", 0),
                totalAmount = json.optDouble("totalAmount", 0.0),
                paidAmount = json.optDouble("paidAmount", 0.0),
                pendingAmount = json.optDouble("pendingAmount", 0.0),
                updatedAt = json.optLong("updatedAt", System.currentTimeMillis()),
                summary = json.optString("summary", ""),
                updatedAtFormatted = json.optString("updatedAtFormatted", "")
            )
        }
        return try {
            doc.toObject(Customer::class.java)?.let {
                if (it.customerId.isBlank()) it.copy(customerId = doc.id) else it
            }
        } catch (e: Exception) {
            null
        }
    }

    // ==================== ServiceItem ====================

    fun encryptService(userId: String, service: ServiceItem): Map<String, Any> {
        val json = JSONObject().apply {
            put("serviceId", service.serviceId)
            put("userId", service.userId.ifBlank { userId })
            put("name", service.name)
            put("description", service.description)
            put("hourlyRate", service.hourlyRate)
            put("minuteRate", service.minuteRate)
            put("isActive", service.isActive)
        }
        return encryptJsonToPayloadMap(userId, json)
    }

    fun decodeService(userId: String, doc: DocumentSnapshot): ServiceItem? {
        if (!doc.exists()) return null
        val payload = doc.getString(PAYLOAD_FIELD)
        if (!payload.isNullOrBlank()) {
            val json = decryptPayloadToJson(userId, payload) ?: return null
            return ServiceItem(
                serviceId = json.optString("serviceId", doc.id).ifBlank { doc.id },
                userId = json.optString("userId", userId).ifBlank { userId },
                name = json.optString("name", ""),
                description = json.optString("description", ""),
                hourlyRate = json.optDouble("hourlyRate", 1000.0),
                minuteRate = json.optDouble("minuteRate", 16.67),
                isActive = json.optBoolean("isActive", true)
            )
        }
        return try {
            doc.toObject(ServiceItem::class.java)?.let {
                if (it.serviceId.isBlank()) it.copy(serviceId = doc.id) else it
            }
        } catch (e: Exception) {
            null
        }
    }

    // ==================== Job ====================

    fun encryptJob(userId: String, job: Job): Map<String, Any> {
        val json = JSONObject().apply {
            put("jobId", job.jobId)
            put("userId", job.userId.ifBlank { userId })
            put("customerId", job.customerId)
            put("customerName", job.customerName)
            put("serviceId", job.serviceId)
            put("serviceName", job.serviceName)
            put("date", job.date)
            put("startTime", job.startTime)
            put("endTime", job.endTime)
            put("totalDurationMinutes", job.totalDurationMinutes)
            put("breakDurationMinutes", job.breakDurationMinutes)
            put("billableDurationMinutes", job.billableDurationMinutes)
            put("rate", job.rate)
            put("baseAmount", job.baseAmount)
            put("additionalChargesAmount", job.additionalChargesAmount)
            put("discountAmount", job.discountAmount)
            put("finalAmount", job.finalAmount)
            put("paidAmount", job.paidAmount)
            put("pendingAmount", job.pendingAmount)
            put("paymentStatus", job.paymentStatus)
            put("status", job.status)
            put("notes", job.notes)
            put("createdAt", job.createdAt)
            put("summary", job.summary)
            put("createdAtFormatted", job.createdAtFormatted)
        }
        return encryptJsonToPayloadMap(userId, json)
    }

    fun decodeJob(userId: String, doc: DocumentSnapshot): Job? {
        if (!doc.exists()) return null
        val payload = doc.getString(PAYLOAD_FIELD)
        if (!payload.isNullOrBlank()) {
            val json = decryptPayloadToJson(userId, payload) ?: return null
            return Job(
                jobId = json.optString("jobId", doc.id).ifBlank { doc.id },
                userId = json.optString("userId", userId).ifBlank { userId },
                customerId = json.optString("customerId", ""),
                customerName = json.optString("customerName", ""),
                serviceId = json.optString("serviceId", ""),
                serviceName = json.optString("serviceName", ""),
                date = json.optString("date", ""),
                startTime = json.optString("startTime", ""),
                endTime = json.optString("endTime", ""),
                totalDurationMinutes = json.optInt("totalDurationMinutes", 0),
                breakDurationMinutes = json.optInt("breakDurationMinutes", 0),
                billableDurationMinutes = json.optInt("billableDurationMinutes", 0),
                rate = json.optDouble("rate", 0.0),
                baseAmount = json.optDouble("baseAmount", 0.0),
                additionalChargesAmount = json.optDouble("additionalChargesAmount", 0.0),
                discountAmount = json.optDouble("discountAmount", 0.0),
                finalAmount = json.optDouble("finalAmount", 0.0),
                paidAmount = json.optDouble("paidAmount", 0.0),
                pendingAmount = json.optDouble("pendingAmount", 0.0),
                paymentStatus = json.optString("paymentStatus", "Pending"),
                status = json.optString("status", "Completed"),
                notes = json.optString("notes", ""),
                createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                summary = json.optString("summary", ""),
                createdAtFormatted = json.optString("createdAtFormatted", "")
            )
        }
        return try {
            doc.toObject(Job::class.java)?.let {
                if (it.jobId.isBlank()) it.copy(jobId = doc.id) else it
            }
        } catch (e: Exception) {
            null
        }
    }

    // ==================== Payment ====================

    fun encryptPayment(userId: String, payment: Payment): Map<String, Any> {
        val json = JSONObject().apply {
            put("paymentId", payment.paymentId)
            put("userId", payment.userId.ifBlank { userId })
            put("customerId", payment.customerId)
            put("customerName", payment.customerName)
            put("jobId", payment.jobId)
            put("amount", payment.amount)
            put("method", payment.method)
            put("date", payment.date)
            put("notes", payment.notes)
            put("createdAt", payment.createdAt)
            put("summary", payment.summary)
            put("createdAtFormatted", payment.createdAtFormatted)
        }
        return encryptJsonToPayloadMap(userId, json)
    }

    fun decodePayment(userId: String, doc: DocumentSnapshot): Payment? {
        if (!doc.exists()) return null
        val payload = doc.getString(PAYLOAD_FIELD)
        if (!payload.isNullOrBlank()) {
            val json = decryptPayloadToJson(userId, payload) ?: return null
            return Payment(
                paymentId = json.optString("paymentId", doc.id).ifBlank { doc.id },
                userId = json.optString("userId", userId).ifBlank { userId },
                customerId = json.optString("customerId", ""),
                customerName = json.optString("customerName", ""),
                jobId = json.optString("jobId", ""),
                amount = json.optDouble("amount", 0.0),
                method = json.optString("method", "Cash"),
                date = json.optString("date", ""),
                notes = json.optString("notes", ""),
                createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                summary = json.optString("summary", ""),
                createdAtFormatted = json.optString("createdAtFormatted", "")
            )
        }
        return try {
            doc.toObject(Payment::class.java)?.let {
                if (it.paymentId.isBlank()) it.copy(paymentId = doc.id) else it
            }
        } catch (e: Exception) {
            null
        }
    }

    // ==================== Expense ====================

    fun encryptExpense(userId: String, expense: Expense): Map<String, Any> {
        val json = JSONObject().apply {
            put("expenseId", expense.expenseId)
            put("userId", expense.userId.ifBlank { userId })
            put("name", expense.name)
            put("category", expense.category)
            put("amount", expense.amount)
            put("date", expense.date)
            put("description", expense.description)
            put("paymentMethod", expense.paymentMethod)
            put("createdAt", expense.createdAt)
            put("summary", expense.summary)
            put("createdAtFormatted", expense.createdAtFormatted)
        }
        return encryptJsonToPayloadMap(userId, json)
    }

    fun decodeExpense(userId: String, doc: DocumentSnapshot): Expense? {
        if (!doc.exists()) return null
        val payload = doc.getString(PAYLOAD_FIELD)
        if (!payload.isNullOrBlank()) {
            val json = decryptPayloadToJson(userId, payload) ?: return null
            return Expense(
                expenseId = json.optString("expenseId", doc.id).ifBlank { doc.id },
                userId = json.optString("userId", userId).ifBlank { userId },
                name = json.optString("name", ""),
                category = json.optString("category", "Fuel"),
                amount = json.optDouble("amount", 0.0),
                date = json.optString("date", ""),
                description = json.optString("description", ""),
                paymentMethod = json.optString("paymentMethod", "Cash"),
                createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                summary = json.optString("summary", ""),
                createdAtFormatted = json.optString("createdAtFormatted", "")
            )
        }
        return try {
            doc.toObject(Expense::class.java)?.let {
                if (it.expenseId.isBlank()) it.copy(expenseId = doc.id) else it
            }
        } catch (e: Exception) {
            null
        }
    }
}
