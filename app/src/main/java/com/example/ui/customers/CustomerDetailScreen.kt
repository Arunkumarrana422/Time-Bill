package com.example.ui.customers

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.ui.util.formatIndianCurrency
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Job
import com.example.data.repository.TimeBillRepository
import com.example.ui.navigation.Screen
import com.example.ui.util.PdfInvoiceGenerator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDetailScreen(
    currentUserId: String,
    customerId: String,
    repository: TimeBillRepository,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    val customersState = repository.observeCustomers(currentUserId).collectAsState(initial = repository.getCachedCustomers(currentUserId) ?: emptyList())
    val jobsState = repository.observeJobs(currentUserId).collectAsState(initial = repository.getCachedJobs(currentUserId) ?: emptyList())
    val paymentsState = repository.observePayments(currentUserId).collectAsState(initial = repository.getCachedPayments(currentUserId) ?: emptyList())
    val userProfileState = repository.observeUserProfile(currentUserId).collectAsState(initial = repository.getCachedUserProfile(currentUserId))
    val userProfile = userProfileState.value

    val customer = customersState.value.find { it.customerId == customerId }
    val customerJobs = jobsState.value.filter { it.customerId == customerId }
    val customerPayments = paymentsState.value.filter { it.customerId == customerId }

    val listState = rememberLazyListState()

    // Hide FAB while scrolling down, show when scrolling up or at top / stopped
    val isFabVisible by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 || !listState.isScrollInProgress || listState.lastScrolledBackward
        }
    }

    if (customer == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val totalBilling = if (customerJobs.isNotEmpty()) customerJobs.sumOf { it.finalAmount } else customer.totalAmount
    val pendingDue = if (customerJobs.isNotEmpty()) {
        customerJobs.sumOf { it.pendingAmount }
    } else {
        customer.pendingAmount
    }
    val effectivePaid = maxOf(0.0, totalBilling - pendingDue)

    val topBarContent: @Composable () -> Unit = {
        TopAppBar(
            title = {
                Text(
                    text = customer.name,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(
                    onClick = {
                        PdfInvoiceGenerator.generateAndShareCustomerLedgerPdf(
                            context = context,
                            customer = customer,
                            customerJobs = customerJobs,
                            customerPayments = customerPayments,
                            userProfile = userProfile
                        )
                    },
                    modifier = Modifier.testTag("customer_share_pdf_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share Customer Statement PDF")
                }
                IconButton(onClick = {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${customer.mobile}"))
                    context.startActivity(intent)
                }) {
                    Icon(Icons.Default.Phone, contentDescription = "Call")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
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
            AnimatedVisibility(
                visible = isFabVisible,
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (pendingDue > 0) {
                            onNavigate(Screen.ReceivePayment.createRoute(customer.customerId))
                        } else {
                            com.example.ui.components.ToastManager.showInfo(
                                context,
                                "All dues are already paid"
                            )
                        }
                    },
                    shape = androidx.compose.foundation.shape.CircleShape,
                    icon = { Icon(Icons.Default.Payment, contentDescription = null) },
                    text = { Text("Receive Payment", fontWeight = FontWeight.Bold) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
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
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp + padding.calculateBottomPadding())
                ) {
            // Customer Ledger Summary Section
            item {
                val summaryCardShape = RoundedCornerShape(12.dp)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = summaryCardShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = androidx.compose.foundation.BorderStroke(0.8.dp, Color.LightGray.copy(alpha = 0.5f)),
                    shadowElevation = 0.dp
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Ledger Summary", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Phone, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Mobile: ${customer.mobile}", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (customer.village.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("Village / Location: ${customer.village}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (customer.notes.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("Notes: ${customer.notes}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(thickness = 0.8.dp, color = Color.LightGray.copy(alpha = 0.5f))
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Total Billing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("₹${formatIndianCurrency(totalBilling)}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Total Paid", style = MaterialTheme.typography.bodySmall, color = Color(0xFF16A34A))
                                Text("₹${formatIndianCurrency(effectivePaid)}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF16A34A))
                            }
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                val isNewCustomer = customerJobs.isEmpty()
                                val pendingColor = if (pendingDue > 0) Color(0xFFDC2626) else if (isNewCustomer) Color(0xFF2563EB) else Color(0xFF16A34A)
                                val pendingText = if (pendingDue > 0) "₹${formatIndianCurrency(pendingDue)}" else if (isNewCustomer) "₹0" else "All Paid"

                                Text("Pending Due", style = MaterialTheme.typography.bodySmall, color = pendingColor)
                                Text(
                                    text = pendingText,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = pendingColor
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Job History Section
            item {
                Text("Job History (${customerJobs.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(modifier = Modifier.height(6.dp))
            }

            if (customerJobs.isEmpty()) {
                item {
                    Text("No jobs found for this customer.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(customerJobs.size) { index ->
                    val job = customerJobs[index]
                    val jobSpecificPayments = customerPayments.filter { it.jobId == job.jobId }.sumOf { it.amount }
                    val actualJobPaid = if (jobSpecificPayments > 0) {
                        jobSpecificPayments
                    } else if (customerJobs.size == 1) {
                        effectivePaid
                    } else {
                        job.paidAmount
                    }
                    val actualJobPending = maxOf(0.0, job.finalAmount - actualJobPaid)
                    val isJobFullyPaid = actualJobPending <= 0.0

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(job.serviceName, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text("${job.date} • ${job.billableDurationMinutes / 60}h ${job.billableDurationMinutes % 60}m", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (!isJobFullyPaid && actualJobPaid > 0) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text("Paid: ₹${formatIndianCurrency(actualJobPaid)}", style = MaterialTheme.typography.bodySmall, color = Color(0xFF16A34A), fontWeight = FontWeight.Medium)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("₹${formatIndianCurrency(job.finalAmount)}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isJobFullyPaid) Color(0xFFDCFCE7) else Color(0xFFFEE2E2)
                                ) {
                                    Text(
                                        text = if (isJobFullyPaid) "Paid" else "Pending: ₹${formatIndianCurrency(actualJobPending)}",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        fontSize = 11.sp,
                                        color = if (isJobFullyPaid) Color(0xFF166534) else Color(0xFF991B1B),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        if (index < customerJobs.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.8.dp,
                                color = Color.LightGray.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }

            // Payment History Section
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text("Payment History (${customerPayments.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(modifier = Modifier.height(6.dp))
            }

            if (customerPayments.isEmpty()) {
                item {
                    Text("No payments recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(customerPayments.size) { index ->
                    val payment = customerPayments[index]
                    val linkedJob = when {
                        payment.jobId.isNotBlank() -> customerJobs.find { it.jobId == payment.jobId }
                        customerJobs.size == 1 -> customerJobs.first()
                        else -> null
                    }
                    val paymentTitle = when {
                        linkedJob != null && linkedJob.serviceName.isNotBlank() &&
                            (payment.notes.isBlank() ||
                             payment.notes.equals("Payment", ignoreCase = true) ||
                             payment.notes.equals("Payment for Services", ignoreCase = true) ||
                             payment.notes.contains("job_")) -> "Payment for ${linkedJob.serviceName}"
                        payment.notes.isNotBlank() && !payment.notes.contains("job_") && !payment.notes.equals("Payment", ignoreCase = true) -> payment.notes
                        linkedJob != null && linkedJob.serviceName.isNotBlank() -> "Payment for ${linkedJob.serviceName}"
                        else -> "Payment via ${payment.method}"
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(paymentTitle, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("${payment.method} • ${payment.date}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("₹${formatIndianCurrency(payment.amount)}", fontWeight = FontWeight.Bold, color = Color(0xFF16A34A), fontSize = 15.sp)
                        }
                        if (index < customerPayments.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.8.dp,
                                color = Color.LightGray.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
        }
        }
    }
}
