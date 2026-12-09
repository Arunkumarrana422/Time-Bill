package com.example.ui.services

import androidx.activity.compose.BackHandler
import com.example.ui.util.formatIndianCurrency
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ServiceItem
import com.example.data.repository.TimeBillRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceListScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    onBack: () -> Unit
) {
    val servicesState = repository.observeServices(currentUserId).collectAsState(initial = repository.getCachedServices(currentUserId) ?: emptyList())
    val userProfileState = repository.observeUserProfile(currentUserId).collectAsState(initial = repository.getCachedUserProfile(currentUserId))
    val defaultHourlyRateFromProfile = remember(userProfileState.value) {
        (userProfileState.value?.defaultRate ?: 1000.0).toInt().toString()
    }

    var showAddDialog by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }

    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var hourlyRate by remember { mutableStateOf("1000") }
    var addServiceError by remember { mutableStateOf<String?>(null) }
    var isAddingService by remember { mutableStateOf(false) }

    // Edit service state
    var editingService by remember { mutableStateOf<ServiceItem?>(null) }
    var editName by remember { mutableStateOf("") }
    var editDescription by remember { mutableStateOf("") }
    var editHourlyRate by remember { mutableStateOf("") }
    var editServiceError by remember { mutableStateOf<String?>(null) }
    var isUpdatingService by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    val topBarContent: @Composable () -> Unit = {
        TopAppBar(
            title = { Text("Services & Rates", fontWeight = FontWeight.Bold) },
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
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { 
                    hourlyRate = defaultHourlyRateFromProfile
                    showAddDialog = true 
                },
                shape = androidx.compose.foundation.shape.CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Service")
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
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    scope.launch {
                        try {
                            repository.syncDataFromFirestore(currentUserId)
                        } catch (e: Exception) {
                            // ignore
                        }
                        delay(650)
                        isRefreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                val servicesList = servicesState.value
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp + padding.calculateBottomPadding())
                ) {
                    items(servicesList.size) { index ->
                        val service = servicesList[index]
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    editingService = service
                                    editName = service.name
                                    editDescription = service.description
                                    editHourlyRate = service.hourlyRate.toInt().toString()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(service.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    if (service.description.isNotEmpty()) {
                                        Text(service.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("₹${formatIndianCurrency(service.hourlyRate)}/hr", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (index < servicesList.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.8.dp,
                                    color = androidx.compose.ui.graphics.Color.LightGray.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        if (showAddDialog) {
            val isNameError = addServiceError != null && name.isBlank()
            val rateVal = hourlyRate.toDoubleOrNull() ?: 0.0
            val isRateError = addServiceError != null && rateVal <= 0.0

            AlertDialog(
                onDismissRequest = { 
                    showAddDialog = false 
                    addServiceError = null
                },
                title = { Text("Add Service", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { 
                                name = it
                                addServiceError = null
                            },
                            label = { Text("Service Name *") },
                            singleLine = true,
                            isError = isNameError,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text("Description") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = hourlyRate,
                            onValueChange = { 
                                hourlyRate = it
                                addServiceError = null
                            },
                            label = { Text("Hourly Rate (₹) *") },
                            singleLine = true,
                            isError = isRateError,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val hr = hourlyRate.toDoubleOrNull() ?: 0.0
                            if (name.isBlank()) {
                                addServiceError = "Service name is required *"
                                return@Button
                            }
                            if (hr <= 0.0) {
                                addServiceError = "Valid rate is required *"
                                return@Button
                            }
                            isAddingService = true
                            scope.launch {
                                val srvId = com.example.ui.util.BackendIdGenerator.generateServiceId(name.trim())
                                val service = ServiceItem(
                                    serviceId = srvId,
                                    userId = currentUserId,
                                    name = name.trim(),
                                    description = description.trim(),
                                    hourlyRate = hr,
                                    minuteRate = hr / 60.0,
                                    isActive = true
                                )
                                repository.saveService(service)
                                name = ""
                                description = ""
                                addServiceError = null
                                isAddingService = false
                                showAddDialog = false
                            }
                        },
                        enabled = !isAddingService,
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        if (isAddingService) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Add")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { 
                            showAddDialog = false 
                            addServiceError = null
                        },
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (editingService != null) {
            val isEditNameError = editServiceError != null && editName.isBlank()
            val editRateVal = editHourlyRate.toDoubleOrNull() ?: 0.0
            val isEditRateError = editServiceError != null && editRateVal <= 0.0

            AlertDialog(
                onDismissRequest = { 
                    editingService = null 
                    editServiceError = null
                },
                title = { Text("Edit Service", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = editName,
                            onValueChange = { 
                                editName = it
                                editServiceError = null
                            },
                            label = { Text("Service Name *") },
                            singleLine = true,
                            isError = isEditNameError,
                            supportingText = {
                                if (isEditNameError) {
                                    Text("Service name is required *", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editDescription,
                            onValueChange = { editDescription = it },
                            label = { Text("Description") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editHourlyRate,
                            onValueChange = { 
                                editHourlyRate = it
                                editServiceError = null
                            },
                            label = { Text("Hourly Rate (₹) *") },
                            singleLine = true,
                            isError = isEditRateError,
                            supportingText = {
                                if (isEditRateError) {
                                    Text("Valid rate greater than ₹0 is required *", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val hr = editHourlyRate.toDoubleOrNull() ?: 0.0
                            if (editName.isBlank()) {
                                editServiceError = "Service name is required *"
                                return@Button
                            }
                            if (hr <= 0.0) {
                                editServiceError = "Valid rate is required *"
                                return@Button
                            }
                            isUpdatingService = true
                            scope.launch {
                                val updated = editingService!!.copy(
                                    name = editName.trim(),
                                    description = editDescription.trim(),
                                    hourlyRate = hr,
                                    minuteRate = hr / 60.0
                                )
                                repository.saveService(updated)
                                isUpdatingService = false
                                editServiceError = null
                                editingService = null
                            }
                        },
                        enabled = !isUpdatingService,
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        if (isUpdatingService) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { 
                            editingService = null 
                            editServiceError = null
                        },
                        shape = androidx.compose.foundation.shape.CircleShape
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
