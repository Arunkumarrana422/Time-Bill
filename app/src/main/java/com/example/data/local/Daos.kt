package com.example.data.local

import androidx.room.*
import com.example.data.model.*
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE userId = :userId")
    suspend fun getUser(userId: String): UserProfile?

    @Query("SELECT * FROM users WHERE userId = :userId")
    fun observeUser(userId: String): Flow<UserProfile?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: UserProfile)
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers WHERE userId = :userId ORDER BY updatedAt DESC, customerId DESC")
    fun observeCustomers(userId: String): Flow<List<Customer>>

    @Query("SELECT * FROM customers WHERE userId = :userId")
    suspend fun getCustomersList(userId: String): List<Customer>

    @Query("SELECT * FROM customers WHERE customerId = :customerId")
    suspend fun getCustomerById(customerId: String): Customer?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomer(customer: Customer)

    @Delete
    suspend fun deleteCustomer(customer: Customer)

    @Query("DELETE FROM customers WHERE customerId = :customerId")
    suspend fun deleteCustomerById(customerId: String)

    @Query("DELETE FROM customers WHERE userId = :userId")
    suspend fun deleteAllCustomers(userId: String)
}

@Dao
interface ServiceDao {
    @Query("SELECT * FROM services WHERE userId = :userId ORDER BY name ASC")
    fun observeServices(userId: String): Flow<List<ServiceItem>>

    @Query("SELECT * FROM services WHERE userId = :userId ORDER BY name ASC")
    suspend fun getServicesList(userId: String): List<ServiceItem>

    @Query("SELECT * FROM services WHERE serviceId = :serviceId")
    suspend fun getServiceById(serviceId: String): ServiceItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertService(service: ServiceItem)

    @Delete
    suspend fun deleteService(service: ServiceItem)

    @Query("DELETE FROM services WHERE userId = :userId")
    suspend fun deleteAllServices(userId: String)
}

@Dao
interface JobDao {
    @Query("SELECT * FROM jobs WHERE userId = :userId ORDER BY createdAt DESC, jobId DESC")
    fun observeJobs(userId: String): Flow<List<Job>>

    @Query("SELECT * FROM jobs WHERE jobId = :jobId")
    suspend fun getJobById(jobId: String): Job?

    @Query("SELECT * FROM jobs WHERE userId = :userId AND customerId = :customerId ORDER BY createdAt DESC, jobId DESC")
    fun observeJobsForCustomer(userId: String, customerId: String): Flow<List<Job>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJob(job: Job)

    @Delete
    suspend fun deleteJob(job: Job)

    @Query("DELETE FROM jobs WHERE userId = :userId")
    suspend fun deleteAllJobs(userId: String)
}

@Dao
interface PaymentDao {
    @Query("SELECT * FROM payments WHERE userId = :userId ORDER BY createdAt DESC")
    fun observePayments(userId: String): Flow<List<Payment>>

    @Query("SELECT * FROM payments WHERE userId = :userId AND customerId = :customerId ORDER BY createdAt DESC")
    fun observePaymentsForCustomer(userId: String, customerId: String): Flow<List<Payment>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(payment: Payment)

    @Delete
    suspend fun deletePayment(payment: Payment)

    @Query("DELETE FROM payments WHERE userId = :userId")
    suspend fun deleteAllPayments(userId: String)
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeExpenses(userId: String): Flow<List<Expense>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpense(expense: Expense)

    @Delete
    suspend fun deleteExpense(expense: Expense)

    @Query("DELETE FROM expenses WHERE userId = :userId")
    suspend fun deleteAllExpenses(userId: String)
}
