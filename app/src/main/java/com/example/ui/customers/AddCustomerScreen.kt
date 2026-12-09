package com.example.ui.customers

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Customer
import com.example.data.repository.TimeBillRepository
import com.example.ui.util.clearFocusOnTap
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCustomerScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val customers by repository.observeCustomers(currentUserId).collectAsState(initial = repository.getCachedCustomers(currentUserId) ?: emptyList())
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var village by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    val topBarContent: @Composable () -> Unit = {
        TopAppBar(
            title = { Text("Add Customer", fontWeight = FontWeight.Bold) },
            navigationIcon = {
                IconButton(onClick = onBack) {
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
                    .imePadding()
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
                border = androidx.compose.foundation.BorderStroke(0.8.dp, if (isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else androidx.compose.ui.graphics.Color.LightGray.copy(alpha = 0.5f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Customer Information", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    val isNameError = errorMessage != null && name.isBlank()
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            if (errorMessage != null) errorMessage = null
                        },
                        label = { Text("Customer Name *") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        singleLine = true,
                        isError = isNameError,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val isMobileError = mobile.isNotEmpty() && mobile.length < 10
                    OutlinedTextField(
                        value = mobile,
                        onValueChange = {
                            val digits = it.filter { ch -> ch.isDigit() }.take(10)
                            mobile = digits
                            if (errorMessage != null) errorMessage = null
                        },
                        label = { Text("Mobile Number (Optional)") },
                        leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        singleLine = true,
                        isError = isMobileError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = village,
                        onValueChange = { village = it },
                        label = { Text("Village / Location (Optional)") },
                        leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Notes (Optional)") },
                        leadingIcon = { Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errorMessage != null) {
                        Text(
                            text = errorMessage!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    if (name.isBlank()) {
                        errorMessage = "Please enter customer name."
                        return@Button
                    }
                    if (mobile.isNotBlank() && mobile.length < 10) {
                        errorMessage = "Please enter a valid 10-digit mobile number."
                        return@Button
                    }
                    isSaving = true
                    scope.launch {
                        val trimmedName = name.trim()
                        val isDuplicate = repository.isCustomerNameDuplicate(currentUserId, trimmedName)
                        if (isDuplicate) {
                            errorMessage = "A customer with this name already exists! Please use a different name."
                            isSaving = false
                            return@launch
                        }
                        val customerId = com.example.ui.util.BackendIdGenerator.generateCustomerId(trimmedName, mobile.trim())
                        val newCustomer = Customer(
                            customerId = customerId,
                            userId = currentUserId,
                            name = trimmedName,
                            mobile = mobile.trim(),
                            village = village.trim(),
                            address = "",
                            notes = notes.trim(),
                            totalJobs = 0,
                            totalAmount = 0.0,
                            paidAmount = 0.0,
                            pendingAmount = 0.0,
                            updatedAt = System.currentTimeMillis()
                        )
                        val success = repository.saveCustomer(newCustomer)
                        if (!success) {
                            errorMessage = "A customer with this name already exists!"
                            isSaving = false
                            return@launch
                        }
                        com.example.ui.components.ToastManager.showSuccess(context, "Add New customer")
                        isSaving = false
                        onBack()
                    }
                },
                enabled = !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = androidx.compose.foundation.shape.CircleShape
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("Save Customer", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        }
    }
}
