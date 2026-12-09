package com.example.ui.timer

import android.app.DatePickerDialog
import com.example.ui.util.formatIndianCurrency
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.data.repository.TimeBillRepository
import com.example.ui.components.CustomerPickerDialog
import com.example.ui.components.ServicePickerDialog
import com.example.ui.util.clearFocusOnTap
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.round

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualJobScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val customersState = repository.observeCustomers(currentUserId).collectAsState(initial = repository.getCachedCustomers(currentUserId) ?: emptyList())
    val servicesState = repository.observeServices(currentUserId).collectAsState(initial = repository.getCachedServices(currentUserId) ?: emptyList())
    val jobsState = repository.observeJobs(currentUserId).collectAsState(initial = repository.getCachedJobs(currentUserId) ?: emptyList())
    val userProfileState = repository.observeUserProfile(currentUserId).collectAsState(initial = repository.getCachedUserProfile(currentUserId))
    val defaultProfileRate = remember(userProfileState.value) {
        (userProfileState.value?.defaultRate ?: 1000.0).toInt().toString()
    }

    var selectedCustomer by remember { mutableStateOf<Customer?>(null) }
    var customerSearchQuery by remember { mutableStateOf("") }

    var selectedService by remember { mutableStateOf<ServiceItem?>(null) }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())) }
    var hours by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("1000") }
    var additionalCharges by remember { mutableStateOf("0") }
    var notes by remember { mutableStateOf("") }

    val calendar = Calendar.getInstance()
    val datePickerDialog = DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            date = String.format(Locale.getDefault(), "%04d-%02d-%02d", year, month + 1, dayOfMonth)
        },
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH)
    )

    // Quick Add Dialog States
    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var newCustomerName by remember { mutableStateOf("") }
    var newCustomerMobile by remember { mutableStateOf("") }
    var newCustomerVillage by remember { mutableStateOf("") }
    var customerMobileError by remember { mutableStateOf<String?>(null) }
    var customerNameError by remember { mutableStateOf<String?>(null) }

    var showAddServiceDialog by remember { mutableStateOf(false) }
    var newServiceName by remember { mutableStateOf("") }
    var newServiceRate by remember { mutableStateOf("1000") }
    var serviceNameError by remember { mutableStateOf<String?>(null) }
    var isSavingNewCustomer by remember { mutableStateOf(false) }
    var isSavingNewService by remember { mutableStateOf(false) }

    var jobFormError by remember { mutableStateOf<String?>(null) }
    var isSavingJob by remember { mutableStateOf(false) }

    // Dedicated Searchable Picker Dialog States (Crash-Proof)
    var showCustomerPickerDialog by remember { mutableStateOf(false) }
    var showServicePickerDialog by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    // Ensure services are seeded
    LaunchedEffect(currentUserId) {
        repository.seedDefaultServicesIfNeeded(currentUserId)
    }

    // Auto-select first service if none selected
    LaunchedEffect(servicesState.value) {
        if (selectedService == null && servicesState.value.isNotEmpty()) {
            val first = servicesState.value.first()
            selectedService = first
            rate = first.hourlyRate.toInt().toString()
        }
    }

    val hrs = hours.toDoubleOrNull() ?: 0.0
    val mins = minutes.toDoubleOrNull() ?: 0.0
    val totalMin = (hrs * 60 + mins).toInt()
    val hourlyRate = round(rate.toDoubleOrNull() ?: 1000.0)
    val baseAmt = round((totalMin / 60.0) * hourlyRate)
    val addl = round(additionalCharges.toDoubleOrNull() ?: 0.0)
    val finalAmt = maxOf(0.0, baseAmt + addl)

    val matchingCustomers = customersState.value.filter {
        customerSearchQuery.isBlank() ||
                it.name.contains(customerSearchQuery, ignoreCase = true) ||
                it.mobile.contains(customerSearchQuery) ||
                it.village.contains(customerSearchQuery, ignoreCase = true)
    }

    val topBarContent: @Composable () -> Unit = {
        TopAppBar(
            title = { Text("Manual Job Entry", fontWeight = FontWeight.Bold) },
            navigationIcon = {
                IconButton(onClick = onFinish) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        )
    }

    val isTopBarHoisted = com.example.ui.navigation.RegisterStationaryTopBar(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        content = topBarContent
    )

    Scaffold(
        containerColor = if (isTopBarHoisted) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer,
        contentWindowInsets = if (isTopBarHoisted) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!isTopBarHoisted) {
                topBarContent()
            }
        }
    ) { padding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
            shape = if (isTopBarHoisted) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clearFocusOnTap()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 20.dp + padding.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            val isDark = androidx.compose.foundation.isSystemInDarkTheme()
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface
                ),
                border = androidx.compose.foundation.BorderStroke(0.8.dp, if (isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.LightGray.copy(alpha = 0.5f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
            ) {
                 Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    // Customer Selection Field
                    val isCustomerError = jobFormError != null && selectedCustomer == null
                    OutlinedTextField(
                        value = selectedCustomer?.name ?: "",
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("Customer *", maxLines = 1) },
                        placeholder = { Text("Tap to select customer", maxLines = 1) },
                        isError = isCustomerError,
                        leadingIcon = {
                            Icon(
                                Icons.Default.Person,
                                contentDescription = null,
                                tint = if (selectedCustomer != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (selectedCustomer != null) {
                                    IconButton(onClick = {
                                        selectedCustomer = null
                                        customerSearchQuery = ""
                                    }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                    }
                                }
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Customer", modifier = Modifier.padding(end = 6.dp))
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCustomerPickerDialog = true },
                        enabled = false,
                        colors = OutlinedTextFieldDefaults.colors(
                            disabledTextColor = MaterialTheme.colorScheme.onSurface,
                            disabledBorderColor = if (isCustomerError) MaterialTheme.colorScheme.error else if (selectedCustomer != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            disabledLeadingIconColor = if (isCustomerError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledLabelColor = if (isCustomerError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )

                    if (selectedCustomer != null) {
                        val details = listOfNotNull(
                            selectedCustomer?.mobile?.takeIf { it.isNotBlank() },
                            selectedCustomer?.village?.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        if (details.isNotBlank()) {
                            Text(
                                text = details,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }

                    // Service Selection Field
                    val isServiceError = jobFormError != null && selectedService == null
                    OutlinedTextField(
                        value = selectedService?.let { "${it.name} (₹${formatIndianCurrency(it.hourlyRate)}/hr)" } ?: "",
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text("Service *", maxLines = 1) },
                        placeholder = { Text("Tap to select service", maxLines = 1) },
                        isError = isServiceError,
                        leadingIcon = {
                            Icon(
                                Icons.Default.Build,
                                contentDescription = null,
                                tint = if (selectedService != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingIcon = {
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Service", modifier = Modifier.padding(end = 6.dp))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showServicePickerDialog = true },
                        enabled = false,
                        colors = OutlinedTextFieldDefaults.colors(
                            disabledTextColor = MaterialTheme.colorScheme.onSurface,
                            disabledBorderColor = if (isServiceError) MaterialTheme.colorScheme.error else if (selectedService != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            disabledLeadingIconColor = if (isServiceError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledLabelColor = if (isServiceError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Box(modifier = Modifier.fillMaxWidth().clickable { datePickerDialog.show() }) {
                        OutlinedTextField(
                            value = date,
                            onValueChange = {},
                            readOnly = true,
                            enabled = false,
                            singleLine = true,
                            label = { Text("Date (YYYY-MM-DD)", maxLines = 1) },
                            trailingIcon = { Icon(Icons.Default.DateRange, contentDescription = "Pick Date") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                disabledTextColor = MaterialTheme.colorScheme.onSurface,
                                disabledBorderColor = MaterialTheme.colorScheme.outline,
                                disabledLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }

                    val isDurationError = jobFormError != null && totalMin <= 0
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = hours,
                            onValueChange = { 
                                hours = it
                                jobFormError = null 
                            },
                            label = { Text("Hours *") },
                            isError = isDurationError,
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = minutes,
                            onValueChange = { 
                                minutes = it
                                jobFormError = null 
                            },
                            label = { Text("Minutes") },
                            isError = isDurationError,
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    if (isDurationError) {
                        Text("Please enter working duration (Hours or Minutes) *", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = rate,
                            onValueChange = { rate = it },
                            label = { Text("Rate / Hour (₹)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = additionalCharges,
                            onValueChange = { additionalCharges = it },
                            label = { Text("Addl Charges (₹)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes / Description") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Billable Time:", fontWeight = FontWeight.Medium)
                        Text("${totalMin / 60}h ${totalMin % 60}m", fontWeight = FontWeight.Bold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Grand Total:", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("₹${finalAmt.toLong()}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }

                    if (jobFormError != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = jobFormError!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = {
                            if (selectedCustomer == null) {
                                jobFormError = "Please select or add a Customer *"
                                return@Button
                            }
                            if (selectedService == null) {
                                jobFormError = "Please select or add a Service *"
                                return@Button
                            }
                            if (totalMin <= 0) {
                                jobFormError = "Please enter working duration (Hours or Minutes) *"
                                return@Button
                            }
                            jobFormError = null
                            isSavingJob = true
                            scope.launch {
                                val existingJob = jobsState.value.find { 
                                    it.customerId == selectedCustomer!!.customerId && 
                                    it.serviceId == selectedService!!.serviceId && 
                                    it.date == date 
                                }

                                val job = if (existingJob != null) {
                                    existingJob.copy(
                                        totalDurationMinutes = existingJob.totalDurationMinutes + totalMin,
                                        breakDurationMinutes = 0,
                                        billableDurationMinutes = existingJob.billableDurationMinutes + totalMin,
                                        baseAmount = existingJob.baseAmount + baseAmt,
                                        additionalChargesAmount = existingJob.additionalChargesAmount + addl,
                                        discountAmount = 0.0,
                                        finalAmount = existingJob.finalAmount + finalAmt,
                                        pendingAmount = existingJob.pendingAmount + finalAmt,
                                        paymentStatus = "Pending",
                                        notes = if (notes.isBlank()) existingJob.notes else if (existingJob.notes.isBlank()) notes else "${existingJob.notes}, $notes",
                                        createdAt = System.currentTimeMillis()
                                    )
                                } else {
                                    Job(
                                        jobId = com.example.ui.util.BackendIdGenerator.generateJobId(
                                            selectedCustomer!!.name,
                                            selectedService!!.name,
                                            date,
                                            finalAmt
                                        ),
                                        userId = currentUserId,
                                        customerId = selectedCustomer!!.customerId,
                                        customerName = selectedCustomer!!.name,
                                        serviceId = selectedService!!.serviceId,
                                        serviceName = selectedService!!.name,
                                        date = date,
                                        startTime = "08:00 AM",
                                        endTime = "05:00 PM",
                                        totalDurationMinutes = totalMin,
                                        breakDurationMinutes = 0,
                                        billableDurationMinutes = totalMin,
                                        rate = hourlyRate,
                                        baseAmount = baseAmt,
                                        additionalChargesAmount = addl,
                                        discountAmount = 0.0,
                                        finalAmount = finalAmt,
                                        pendingAmount = finalAmt,
                                        paymentStatus = "Pending",
                                        status = "Completed",
                                        notes = notes,
                                        createdAt = System.currentTimeMillis()
                                    )
                                }
                                repository.saveJob(job)

                                val cust = selectedCustomer!!
                                val updatedCust = cust.copy(
                                    totalJobs = if (existingJob == null) cust.totalJobs + 1 else cust.totalJobs,
                                    totalAmount = cust.totalAmount + finalAmt,
                                    pendingAmount = cust.pendingAmount + finalAmt,
                                    updatedAt = System.currentTimeMillis()
                                )
                                repository.saveCustomer(updatedCust)

                                isSavingJob = false
                                onFinish()
                            }
                        },
                        enabled = !isSavingJob,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        if (isSavingJob) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Text(
                                text = "Save Job & Bill",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
        }

        // Quick Add Customer Dialog (without address field)
        if (showAddCustomerDialog) {
            AlertDialog(
                onDismissRequest = {
                    showAddCustomerDialog = false
                    customerNameError = null
                    customerMobileError = null
                },
                title = { Text("Add New Customer", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = newCustomerName,
                            onValueChange = {
                                newCustomerName = it
                                if (customerNameError != null) customerNameError = null
                            },
                            label = { Text("Customer Name *") },
                            singleLine = true,
                            isError = customerNameError != null,
                            supportingText = {
                                customerNameError?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )

                        val isMobileError = customerMobileError != null || (newCustomerMobile.isNotEmpty() && newCustomerMobile.length < 10)
                        OutlinedTextField(
                            value = newCustomerMobile,
                            onValueChange = { input ->
                                val digitsOnly = input.filter { it.isDigit() }.take(10)
                                newCustomerMobile = digitsOnly
                                customerMobileError = if (digitsOnly.isNotEmpty() && digitsOnly.length < 10) {
                                    "Mobile number must be 10 digits (${digitsOnly.length}/10)"
                                } else {
                                    null
                                }
                            },
                            label = { Text("Mobile Number (Optional)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            isError = isMobileError,
                            supportingText = {
                                val err = customerMobileError ?: if (newCustomerMobile.isNotEmpty() && newCustomerMobile.length < 10) {
                                    "Mobile number must be 10 digits (${newCustomerMobile.length}/10)"
                                } else null
                                if (err != null) {
                                    Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )

                        OutlinedTextField(
                            value = newCustomerVillage,
                            onValueChange = { newCustomerVillage = it },
                            label = { Text("Village / Location") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val trimmedName = newCustomerName.trim()
                            val trimmedMobile = newCustomerMobile.trim()

                            if (trimmedName.isBlank()) {
                                customerNameError = "Please enter customer name *"
                                return@Button
                            }
                            if (trimmedMobile.isNotEmpty() && trimmedMobile.length < 10) {
                                customerMobileError = "Mobile number must be 10 digits (${trimmedMobile.length}/10)"
                                return@Button
                            }

                            isSavingNewCustomer = true
                            scope.launch {
                                val isDuplicate = repository.isCustomerNameDuplicate(currentUserId, trimmedName)
                                if (isDuplicate) {
                                    customerNameError = "A customer with this name already exists!"
                                    isSavingNewCustomer = false
                                    return@launch
                                }
                                val newCust = Customer(
                                    customerId = com.example.ui.util.BackendIdGenerator.generateCustomerId(trimmedName, trimmedMobile),
                                    userId = currentUserId,
                                    name = trimmedName,
                                    mobile = trimmedMobile,
                                    village = newCustomerVillage.trim(),
                                    updatedAt = System.currentTimeMillis()
                                )
                                val success = repository.saveCustomer(newCust)
                                if (!success) {
                                    customerNameError = "A customer with this name already exists!"
                                    isSavingNewCustomer = false
                                    return@launch
                                }
                                selectedCustomer = newCust
                                customerSearchQuery = newCust.name
                                newCustomerName = ""
                                newCustomerMobile = ""
                                newCustomerVillage = ""
                                customerNameError = null
                                customerMobileError = null
                                isSavingNewCustomer = false
                                showAddCustomerDialog = false
                            }
                        },
                        enabled = !isSavingNewCustomer,
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        if (isSavingNewCustomer) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Save Customer")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showAddCustomerDialog = false
                            customerNameError = null
                            customerMobileError = null
                        },
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        // Quick Add Service Dialog
        if (showAddServiceDialog) {
            val isServiceNameError = serviceNameError != null && newServiceName.isBlank()
            AlertDialog(
                onDismissRequest = { 
                    showAddServiceDialog = false 
                    serviceNameError = null
                },
                title = { Text("Add New Service", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = newServiceName,
                            onValueChange = { 
                                newServiceName = it
                                serviceNameError = null
                            },
                            label = { Text("Service Name * (e.g. Harrowing)") },
                            isError = isServiceNameError,
                            supportingText = {
                                if (isServiceNameError) {
                                    Text("Service name is required *", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                        OutlinedTextField(
                            value = newServiceRate,
                            onValueChange = { newServiceRate = it },
                            label = { Text("Hourly Rate (₹) *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (newServiceName.isBlank()) {
                                serviceNameError = "Service name is required *"
                                return@Button
                            }
                            isSavingNewService = true
                            val sRate = round(newServiceRate.toDoubleOrNull() ?: 500.0)
                            scope.launch {
                                val newSrv = ServiceItem(
                                    serviceId = "srv_${System.currentTimeMillis()}",
                                    userId = currentUserId,
                                    name = newServiceName.trim(),
                                    hourlyRate = sRate,
                                    minuteRate = sRate / 60.0
                                )
                                repository.saveService(newSrv)
                                selectedService = newSrv
                                rate = sRate.toInt().toString()
                                newServiceName = ""
                                isSavingNewService = false
                                showAddServiceDialog = false
                            }
                        },
                        enabled = !isSavingNewService,
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        if (isSavingNewService) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Save Service")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { 
                            showAddServiceDialog = false 
                            serviceNameError = null
                        },
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        // Dedicated Crash-Proof Searchable Customer Selection Dialog
        if (showCustomerPickerDialog) {
            CustomerPickerDialog(
                customers = customersState.value,
                onCustomerSelected = { customer ->
                    selectedCustomer = customer
                    customerSearchQuery = customer.name
                    jobFormError = null
                    showCustomerPickerDialog = false
                },
                onAddNewCustomer = {
                    showCustomerPickerDialog = false
                    newCustomerName = ""
                    newCustomerMobile = ""
                    newCustomerVillage = ""
                    showAddCustomerDialog = true
                },
                onDismissRequest = { showCustomerPickerDialog = false }
            )
        }

        // Dedicated Crash-Proof Searchable Service Selection Dialog
        if (showServicePickerDialog) {
            ServicePickerDialog(
                services = servicesState.value,
                onServiceSelected = { service ->
                    selectedService = service
                    rate = service.hourlyRate.toInt().toString()
                    jobFormError = null
                    showServicePickerDialog = false
                },
                onAddNewService = {
                    showServicePickerDialog = false
                    newServiceRate = defaultProfileRate
                    showAddServiceDialog = true
                },
                onDismissRequest = { showServicePickerDialog = false }
            )
        }
    }
}
