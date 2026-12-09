package com.example.ui.util

import com.example.data.model.Customer
import com.example.data.model.Expense
import com.example.data.model.Job
import com.example.data.model.Payment
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackendIdGenerator {

    fun deriveNameFromEmail(email: String?): String {
        if (email.isNullOrBlank()) return "My Business"
        val prefix = email.substringBefore("@").trim()
        val segments = prefix.split(Regex("[._\\-\\d]+")).filter { it.isNotBlank() }
        val cleaned = if (segments.isNotEmpty()) {
            segments.joinToString(" ") { word ->
                word.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
            }
        } else {
            prefix.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
        return if (cleaned.isNotBlank()) cleaned else "My Business"
    }

    fun getInitials(name: String?, email: String?): String {
        val cleanName = name?.trim().orEmpty().takeIf { it.isNotBlank() && it != "Owner" && it != "My Business" }
        if (!cleanName.isNullOrBlank()) {
            val words = cleanName.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (words.size >= 2) {
                return "${words[0].first().uppercase()}${words[1].first().uppercase()}"
            } else if (words.isNotEmpty() && words[0].isNotEmpty()) {
                return words[0].take(2).uppercase()
            }
        }
        val cleanEmail = email?.trim().orEmpty()
        if (cleanEmail.isNotBlank()) {
            val prefixLetters = cleanEmail.substringBefore("@").filter { it.isLetter() }
            if (prefixLetters.isNotEmpty()) {
                return prefixLetters.take(2).uppercase()
            }
        }
        return "TB"
    }

    fun sanitize(input: String): String {
        val clean = input.trim()
            .replace(Regex("[/\\\\#?\\[\\]*@]"), "_")
            .replace(Regex("\\s+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return clean.ifBlank { "Item" }
    }

    fun formatTimestamp(epochMs: Long = System.currentTimeMillis()): String {
        return try {
            SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(epochMs))
        } catch (e: Exception) {
            ""
        }
    }

    private fun opaqueToken(seed: String): String {
        return try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest("$seed:${System.nanoTime()}:${java.util.UUID.randomUUID()}".toByteArray(Charsets.UTF_8))
            digest.take(8).joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        }
    }

    fun generateCustomerId(name: String, mobile: String = ""): String {
        return "CUST_${opaqueToken("$name:$mobile")}"
    }

    fun generateJobId(customerName: String, serviceName: String, date: String, amount: Double): String {
        return "JOB_${opaqueToken("$customerName:$serviceName:$date:$amount")}"
    }

    fun generatePaymentId(customerName: String, amount: Double, method: String, date: String): String {
        return "PAY_${opaqueToken("$customerName:$amount:$method:$date")}"
    }

    fun generateExpenseId(category: String, amount: Double, date: String): String {
        return "EXP_${opaqueToken("$category:$amount:$date")}"
    }

    fun generateServiceId(name: String): String {
        val digest = try {
            java.security.MessageDigest.getInstance("SHA-256")
                .digest("TimeBill_SRV:${name.trim().lowercase()}".toByteArray(Charsets.UTF_8))
                .take(8).joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            opaqueToken(name)
        }
        return "SRV_$digest"
    }

    fun customerSummary(customer: Customer): String {
        return "Customer: ${customer.name} | Mobile: ${customer.mobile.ifBlank { "N/A" }} | Village: ${customer.village.ifBlank { "N/A" }} | Total Billed: ₹${customer.totalAmount.toInt()} | Pending: ₹${customer.pendingAmount.toInt()}"
    }

    fun jobSummary(job: Job): String {
        return "Job: ${job.serviceName} for ${job.customerName} on ${job.date} | Hours: ${(job.totalDurationMinutes / 60)}h ${(job.totalDurationMinutes % 60)}m | Total: ₹${job.finalAmount.toInt()} | Pending: ₹${job.pendingAmount.toInt()} (${job.paymentStatus})"
    }

    fun paymentSummary(payment: Payment): String {
        return "Payment: ₹${payment.amount.toInt()} received from ${payment.customerName} via ${payment.method} on ${payment.date}"
    }

    fun expenseSummary(expense: Expense): String {
        return "Expense: ₹${expense.amount.toInt()} on ${expense.category} (${expense.name.ifBlank { "General" }}) on ${expense.date}"
    }
}
