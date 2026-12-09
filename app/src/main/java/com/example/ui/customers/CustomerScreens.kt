package com.example.ui.customers

import android.content.Intent
import android.net.Uri
import com.example.ui.util.formatIndianCurrency
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Customer
import com.example.data.repository.TimeBillRepository
import com.example.ui.navigation.Screen
import kotlinx.coroutines.launch

data class CustomerSelectionBarState(
    val selectedCount: Int = 0,
    val isAllSelected: Boolean = false,
    val onClearSelection: () -> Unit = {},
    val onToggleSelectAll: () -> Unit = {},
    val onRequestDelete: () -> Unit = {}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerListScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    showBottomBar: Boolean = true,
    showTopBar: Boolean = true,
    onSelectionBarChange: (CustomerSelectionBarState) -> Unit = {},
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val customersState = repository.observeCustomers(currentUserId).collectAsState(initial = repository.getCachedCustomers(currentUserId))
    val jobsState = repository.observeJobs(currentUserId).collectAsState(initial = repository.getCachedJobs(currentUserId))
    val paymentsState = repository.observePayments(currentUserId).collectAsState(initial = repository.getCachedPayments(currentUserId))
    val isDataLoaded = customersState.value != null && jobsState.value != null && paymentsState.value != null

    val allCustomers = customersState.value ?: emptyList()
    val allJobsList = jobsState.value ?: emptyList()
    val allPaymentsList = paymentsState.value ?: emptyList()

    var filterStatus by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("All") }
    var searchQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var selectedCustomerIds by remember { mutableStateOf(setOf<String>()) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }

    val isSelectionMode = selectedCustomerIds.isNotEmpty()

    BackHandler(enabled = isSelectionMode || showBottomBar) {
        if (isSelectionMode) {
            selectedCustomerIds = emptySet()
        } else {
            onBack()
        }
    }

    val listState = rememberLazyListState()

    // When customers list updates and a brand-new customer is added, scroll to top so they appear right at top
    var previousCount by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(customersState.value?.size) {
        val loadedSize = customersState.value?.size
        if (loadedSize != null) {
            if (previousCount != -1 && loadedSize > previousCount) {
                listState.animateScrollToItem(0)
            }
            previousCount = loadedSize
        }
    }

    // Hide FAB while scrolling down, show when scrolling up or at top / stopped
    val isFabVisible by remember {
        derivedStateOf {
            !isSelectionMode && (listState.firstVisibleItemIndex == 0 || !listState.isScrollInProgress || listState.lastScrolledBackward)
        }
    }

    val noJobsCustomers = remember(allCustomers, allJobsList) {
        allCustomers.filter { customer ->
            val customerJobs = allJobsList.filter { it.customerId == customer.customerId }
            val totalJobsCount = maxOf(customerJobs.size, customer.totalJobs)
            val totalBilled = if (customerJobs.isNotEmpty()) customerJobs.sumOf { it.finalAmount } else customer.totalAmount
            val pendingDue = if (customerJobs.isNotEmpty()) customerJobs.sumOf { it.pendingAmount } else customer.pendingAmount
            totalJobsCount == 0 && totalBilled <= 0.0 && pendingDue <= 0.0
        }
    }
    val pendingCustomers = remember(allCustomers, allJobsList) {
        allCustomers.filter { customer ->
            val customerJobs = allJobsList.filter { it.customerId == customer.customerId }
            val pendingDue = if (customerJobs.isNotEmpty()) {
                customerJobs.sumOf { it.pendingAmount }
            } else {
                customer.pendingAmount
            }
            pendingDue > 0
        }
    }
    val paidCustomers = remember(allCustomers, allJobsList) {
        allCustomers.filter { customer ->
            val customerJobs = allJobsList.filter { it.customerId == customer.customerId }
            val totalJobsCount = maxOf(customerJobs.size, customer.totalJobs)
            val totalBilled = if (customerJobs.isNotEmpty()) customerJobs.sumOf { it.finalAmount } else customer.totalAmount
            val pendingDue = if (customerJobs.isNotEmpty()) {
                customerJobs.sumOf { it.pendingAmount }
            } else {
                customer.pendingAmount
            }
            (totalJobsCount > 0 || totalBilled > 0.0) && pendingDue <= 0
        }
    }

    val baseCustomers = when (filterStatus) {
        "NoJobs" -> noJobsCustomers
        "Pending" -> pendingCustomers
        "Paid" -> paidCustomers
        else -> allCustomers
    }

    val filteredCustomers = remember(baseCustomers, searchQuery) {
        val filtered = if (searchQuery.isBlank()) {
            baseCustomers
        } else {
            baseCustomers.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                it.mobile.contains(searchQuery, ignoreCase = true) ||
                it.village.contains(searchQuery, ignoreCase = true)
            }
        }
        filtered.sortedWith(
            compareByDescending<Customer> { it.updatedAt }
                .thenByDescending { it.customerId }
        )
    }

    LaunchedEffect(selectedCustomerIds, filteredCustomers) {
        onSelectionBarChange(
            CustomerSelectionBarState(
                selectedCount = selectedCustomerIds.size,
                isAllSelected = filteredCustomers.isNotEmpty() && selectedCustomerIds.size == filteredCustomers.size,
                onClearSelection = { selectedCustomerIds = emptySet() },
                onToggleSelectAll = {
                    if (selectedCustomerIds.size == filteredCustomers.size) {
                        selectedCustomerIds = emptySet()
                    } else {
                        selectedCustomerIds = filteredCustomers.map { it.customerId }.toSet()
                    }
                },
                onRequestDelete = { showDeleteDialog = true }
            )
        )
    }

    Scaffold(
        containerColor = if (!showTopBar) {
            MaterialTheme.colorScheme.surface
        } else if (isSelectionMode) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        contentWindowInsets = if (showTopBar) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0),
        topBar = {
            if (showTopBar) {
                if (isSelectionMode) {
                    TopAppBar(
                        title = {
                            Text(
                                "${selectedCustomerIds.size} Selected",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { selectedCustomerIds = emptySet() }) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel Selection", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        },
                        actions = {
                            IconButton(onClick = {
                                if (selectedCustomerIds.size == filteredCustomers.size) {
                                    selectedCustomerIds = emptySet()
                                } else {
                                    selectedCustomerIds = filteredCustomers.map { it.customerId }.toSet()
                                }
                            }) {
                                Icon(
                                    if (selectedCustomerIds.size == filteredCustomers.size) Icons.Default.Deselect else Icons.Default.SelectAll,
                                    contentDescription = "Select All",
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            IconButton(onClick = { showDeleteDialog = true }) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete Selected",
                                    tint = MaterialTheme.colorScheme.errorContainer
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            titleContentColor = MaterialTheme.colorScheme.onPrimary,
                            navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                            actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                } else {
                    CenterAlignedTopAppBar(
                        title = { Text("Customers & Ledgers", fontWeight = FontWeight.Bold) },
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    tonalElevation = 0.dp,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Home, contentDescription = null) },
                        label = { Text("Home", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        selected = false,
                        onClick = { onNavigate(Screen.Dashboard.route) }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Work, contentDescription = null) },
                        label = { Text("Jobs", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        selected = false,
                        onClick = { onNavigate(Screen.Jobs.route) }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.People, contentDescription = null) },
                        label = { Text("Customers", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        selected = true,
                        onClick = {}
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                        label = { Text("Reports", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        selected = false,
                        onClick = { onNavigate(Screen.Reports.route) }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Settings", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        selected = false,
                        onClick = { onNavigate(Screen.Settings.route) }
                    )
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = isFabVisible,
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                FloatingActionButton(
                    onClick = { onNavigate(Screen.AddCustomer.route) },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = "Add Customer")
                }
            }
        }
    ) { padding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
            shape = if (showTopBar) RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) else RoundedCornerShape(0.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            val refreshState = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                state = refreshState,
                onRefresh = {
                    isRefreshing = true
                    scope.launch {
                        try {
                            repository.syncDataFromFirestore(currentUserId)
                        } catch (e: Exception) {
                            // ignore
                        }
                        kotlinx.coroutines.delay(1000)
                        isRefreshing = false
                    }
                },
                indicator = {
                    androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                        state = refreshState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        color = MaterialTheme.colorScheme.primary
                    )
                },
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = padding.calculateBottomPadding())
                ) {
            Box(modifier = Modifier.padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 8.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    com.example.ui.components.CompactPillSearchBar(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Search customer..."
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    val filterHorizontalScrollBlocker = remember {
                        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                            override fun onPostScroll(
                                consumed: androidx.compose.ui.geometry.Offset,
                                available: androidx.compose.ui.geometry.Offset,
                                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource
                            ): androidx.compose.ui.geometry.Offset {
                                return available.copy(y = 0f)
                            }

                            override suspend fun onPostFling(
                                consumed: androidx.compose.ui.unit.Velocity,
                                available: androidx.compose.ui.unit.Velocity
                            ): androidx.compose.ui.unit.Velocity {
                                return available.copy(y = 0f)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .nestedScroll(filterHorizontalScrollBlocker)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = filterStatus == "All",
                            onClick = { filterStatus = "All" },
                            shape = CircleShape,
                            label = { Text("All (${allCustomers.size})", fontWeight = if (filterStatus == "All") FontWeight.Bold else FontWeight.Normal) }
                        )
                        FilterChip(
                            selected = filterStatus == "NoJobs",
                            onClick = { filterStatus = "NoJobs" },
                            shape = CircleShape,
                            label = { Text("No Jobs (${noJobsCustomers.size})", fontWeight = if (filterStatus == "NoJobs") FontWeight.Bold else FontWeight.Normal) }
                        )
                        FilterChip(
                            selected = filterStatus == "Pending",
                            onClick = { filterStatus = "Pending" },
                            shape = CircleShape,
                            label = { Text("Pending Dues (${pendingCustomers.size})", fontWeight = if (filterStatus == "Pending") FontWeight.Bold else FontWeight.Normal) }
                        )
                        FilterChip(
                            selected = filterStatus == "Paid",
                            onClick = { filterStatus = "Paid" },
                            shape = CircleShape,
                            label = { Text("Paid (${paidCustomers.size})", fontWeight = if (filterStatus == "Paid") FontWeight.Bold else FontWeight.Normal) }
                        )
                    }
                }
            }

            if (!isDataLoaded) {
                Box(modifier = Modifier.fillMaxSize())
            } else if (filteredCustomers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when (filterStatus) {
                            "NoJobs" -> "No customers without jobs found."
                            "Pending" -> "No pending dues found! All customers are paid."
                            "Paid" -> "No fully paid customers found."
                            else -> "No customers found."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp)
                ) {
                    items(filteredCustomers.size, key = { filteredCustomers[it].customerId }) { index ->
                        val customer = filteredCustomers[index]
                        val customerJobs = allJobsList.filter { it.customerId == customer.customerId }
                        val customerPayments = allPaymentsList.filter { it.customerId == customer.customerId }
                        
                        val totalBilled = if (customerJobs.isNotEmpty()) customerJobs.sumOf { it.finalAmount } else customer.totalAmount
                        val pendingDue = if (customerJobs.isNotEmpty()) {
                            customerJobs.sumOf { it.pendingAmount }
                        } else {
                            customer.pendingAmount
                        }
                        val effectivePaid = maxOf(0.0, totalBilled - pendingDue)
                        val isSelected = customer.customerId in selectedCustomerIds

                        CustomerCard(
                            customer = customer,
                            totalJobsCount = maxOf(customerJobs.size, customer.totalJobs),
                            totalBilled = totalBilled,
                            totalPaid = effectivePaid,
                            pendingDue = pendingDue,
                            isSelectionMode = isSelectionMode,
                            isSelected = isSelected,
                            showDivider = index < filteredCustomers.lastIndex,
                            onToggleSelect = {
                                selectedCustomerIds = if (isSelected) {
                                    selectedCustomerIds - customer.customerId
                                } else {
                                    selectedCustomerIds + customer.customerId
                                }
                            },
                            onLongClick = {
                                selectedCustomerIds = selectedCustomerIds + customer.customerId
                            },
                            onClick = {
                                if (isSelectionMode) {
                                    selectedCustomerIds = if (isSelected) {
                                        selectedCustomerIds - customer.customerId
                                    } else {
                                        selectedCustomerIds + customer.customerId
                                    }
                                } else {
                                    onNavigate(Screen.CustomerDetail.createRoute(customer.customerId))
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
}

    // Delete Confirmation Dialog
    if (showDeleteDialog) {
        val count = selectedCustomerIds.size
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = {
                Text(
                    text = if (count > 1) "Delete $count Customers?" else "Delete Customer?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    if (count > 1)
                        "Are you sure you want to delete these $count customers? Their customer profiles will be removed from your list. Note: Previous work records and reports will remain safe."
                    else
                        "Are you sure you want to delete this customer? The profile will be removed from your customer list. Note: Previous work records and reports will remain safe."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = allCustomers.filter { it.customerId in selectedCustomerIds }
                        scope.launch {
                            toDelete.forEach { customer ->
                                repository.deleteCustomer(customer)
                            }
                            selectedCustomerIds = emptySet()
                            showDeleteDialog = false
                            com.example.ui.components.ToastManager.showSuccess(context, "$count customer(s) deleted successfully")
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = false },
                    shape = CircleShape
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomerCard(
    customer: Customer,
    totalJobsCount: Int,
    totalBilled: Double,
    totalPaid: Double,
    pendingDue: Double,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    showDivider: Boolean = true,
    onToggleSelect: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected) Modifier.clip(RoundedCornerShape(8.dp)) else Modifier
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isSelectionMode) {
                            Icon(
                                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(customer.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.Phone,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = customer.mobile,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (customer.village.isNotEmpty()) {
                            Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(
                                Icons.Default.LocationOn,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = customer.village,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!isSelectionMode) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${customer.mobile}"))
                                context.startActivity(intent)
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Phone, contentDescription = "Call", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                val msg = "Hello ${customer.name}, your total bill is ₹${formatIndianCurrency(totalBilled)}, Total Paid: ₹${formatIndianCurrency(totalPaid)}, and Pending Due: ₹${formatIndianCurrency(pendingDue)} for Time Bill work. Thank you!"
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=${customer.mobile}&text=${Uri.encode(msg)}"))
                                context.startActivity(intent)
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Chat, contentDescription = "WhatsApp", tint = Color(0xFF25D366), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Total Jobs", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("$totalJobsCount", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Total Billed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("₹${formatIndianCurrency(totalBilled)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Total Paid", style = MaterialTheme.typography.labelSmall, color = Color(0xFF16A34A))
                    Text("₹${formatIndianCurrency(totalPaid)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Color(0xFF16A34A))
                }
                Column(horizontalAlignment = Alignment.End) {
                    val isNewCustomer = totalJobsCount == 0
                    val pendingColor = if (pendingDue > 0) Color(0xFFDC2626) else if (isNewCustomer) Color(0xFF2563EB) else Color(0xFF16A34A)
                    val pendingText = if (pendingDue > 0) "₹${formatIndianCurrency(pendingDue)}" else if (isNewCustomer) "₹0" else "All Paid"

                    Text("Pending Dues", style = MaterialTheme.typography.labelSmall, color = pendingColor)
                    Text(
                        text = pendingText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = pendingColor
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.8.dp,
                color = Color.LightGray.copy(alpha = 0.5f)
            )
        }
    }
}
