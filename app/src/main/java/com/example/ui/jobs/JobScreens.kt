package com.example.ui.jobs

import androidx.activity.compose.BackHandler
import android.content.Intent
import com.example.ui.util.formatIndianCurrency
import com.example.ui.util.PdfInvoiceGenerator
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Work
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Job
import com.example.data.repository.TimeBillRepository
import com.example.ui.navigation.Screen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobListScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    showBottomBar: Boolean = true,
    showTopBar: Boolean = true,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val jobsState = repository.observeJobs(currentUserId).collectAsState(initial = repository.getCachedJobs(currentUserId))
    val isDataLoaded = jobsState.value != null
    val scope = rememberCoroutineScope()
    var filterStatus by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("All") }
    var searchQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var isRefreshing by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    var previousJobCount by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(jobsState.value?.size) {
        val loadedSize = jobsState.value?.size
        if (loadedSize != null) {
            if (previousJobCount != -1 && loadedSize > previousJobCount) {
                listState.animateScrollToItem(0)
            }
            previousJobCount = loadedSize
        }
    }

    val allJobs = jobsState.value ?: emptyList()
    val pendingJobs = remember(allJobs) { allJobs.filter { it.pendingAmount > 0 } }
    val paidJobs = remember(allJobs) { allJobs.filter { it.pendingAmount <= 0 } }

    val baseJobs = when (filterStatus) {
        "Pending" -> pendingJobs
        "Paid" -> paidJobs
        else -> allJobs
    }

    val filteredJobs = remember(baseJobs, searchQuery) {
        val filtered = if (searchQuery.isBlank()) {
            baseJobs
        } else {
            baseJobs.filter {
                it.customerName.contains(searchQuery, ignoreCase = true) ||
                it.serviceName.contains(searchQuery, ignoreCase = true) ||
                it.date.contains(searchQuery, ignoreCase = true)
            }
        }
        filtered.sortedWith(
            compareByDescending<Job> { it.createdAt }
                .thenByDescending { it.jobId }
        )
    }

    Scaffold(
        containerColor = if (showTopBar) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentWindowInsets = if (showTopBar) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0),
        topBar = {
            if (showTopBar) {
                CenterAlignedTopAppBar(
                    title = { Text("Job & Invoice Management", fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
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
                        selected = true,
                        onClick = {}
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.People, contentDescription = null) },
                        label = { Text("Customers", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        selected = false,
                        onClick = { onNavigate(Screen.Customers.route) }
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
                    PullToRefreshDefaults.Indicator(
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
                    // Search Input
                    com.example.ui.components.CompactPillSearchBar(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Search jobs, customer..."
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Consistent Filter Tabs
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
                            shape = androidx.compose.foundation.shape.CircleShape,
                            label = { Text("All (${allJobs.size})", fontWeight = if (filterStatus == "All") FontWeight.Bold else FontWeight.Normal) }
                        )
                        FilterChip(
                            selected = filterStatus == "Pending",
                            onClick = { filterStatus = "Pending" },
                            shape = androidx.compose.foundation.shape.CircleShape,
                            label = { Text("Pending Dues (${pendingJobs.size})", fontWeight = if (filterStatus == "Pending") FontWeight.Bold else FontWeight.Normal) }
                        )
                        FilterChip(
                            selected = filterStatus == "Paid",
                            onClick = { filterStatus = "Paid" },
                            shape = androidx.compose.foundation.shape.CircleShape,
                            label = { Text("Paid (${paidJobs.size})", fontWeight = if (filterStatus == "Paid") FontWeight.Bold else FontWeight.Normal) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (!isDataLoaded) {
                Box(modifier = Modifier.fillMaxSize())
            } else if (filteredJobs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (filterStatus == "Pending") "No pending dues found! All jobs are paid." else "No jobs found.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp)
                ) {
                    items(filteredJobs.size, key = { filteredJobs[it].jobId }) { index ->
                        val job = filteredJobs[index]
                        JobCard(
                            job = job,
                            showDivider = index < filteredJobs.lastIndex,
                            onClick = { onNavigate(Screen.JobDetail.createRoute(job.jobId)) }
                        )
                    }
                }
            }
        }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JobCard(job: Job, showDivider: Boolean = true, onClick: () -> Unit) {
    val isPaid = job.pendingAmount <= 0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = job.customerName.ifBlank { "Customer" },
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = job.serviceName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Default.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = job.date,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "₹${formatIndianCurrency(job.finalAmount)}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isPaid) Color(0xFFDCFCE7) else Color(0xFFFEE2E2)
                    ) {
                        Text(
                            text = if (isPaid) "Paid" else "Pending: ₹${formatIndianCurrency(job.pendingAmount)}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            fontSize = 11.sp,
                            color = if (isPaid) Color(0xFF166534) else Color(0xFF991B1B),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        Icons.Default.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${job.billableDurationMinutes / 60}h ${job.billableDurationMinutes % 60}m (@ ₹${job.rate.toInt()}/hr)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!isPaid && job.paidAmount > 0) {
                    Text(
                        text = "Paid: ₹${job.paidAmount.toInt()}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF16A34A)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobDetailScreen(
    currentUserId: String,
    jobId: String,
    repository: TimeBillRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val jobsState = repository.observeJobs(currentUserId).collectAsState(initial = repository.getCachedJobs(currentUserId) ?: emptyList())
    val userProfileState = repository.observeUserProfile(currentUserId).collectAsState(initial = repository.getCachedUserProfile(currentUserId))
    val userProfile = userProfileState.value
    val job = jobsState.value.find { h -> h.jobId == jobId }

    if (job == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val isPaid = job.pendingAmount <= 0
    val detailCardShape = RoundedCornerShape(16.dp)

    val topBarContent: @Composable () -> Unit = {
        TopAppBar(
            title = { Text("Invoice", fontWeight = FontWeight.Bold) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = {
                    PdfInvoiceGenerator.generateAndShareInvoicePdf(context, job, userProfile)
                }) {
                    Icon(Icons.Default.Share, contentDescription = "Share Invoice PDF")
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
        }
    ) { padding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
            shape = if (isTopBarHoisted) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + padding.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            item {
                val isDark = androidx.compose.foundation.isSystemInDarkTheme()
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = detailCardShape,
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface
                    ),
                    border = androidx.compose.foundation.BorderStroke(0.8.dp, if (isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.LightGray.copy(alpha = 0.5f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Customer Name:", fontWeight = FontWeight.Medium)
                            Text(job.customerName, fontWeight = FontWeight.Bold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Service Name:", fontWeight = FontWeight.Medium)
                            Text(job.serviceName, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Date & Time:", fontWeight = FontWeight.Medium)
                            Text("${job.date} (${job.startTime} - ${job.endTime})")
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Working Duration:", fontWeight = FontWeight.Medium)
                            Text("${job.billableDurationMinutes / 60}h ${job.billableDurationMinutes % 60}m")
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Hourly Rate:", fontWeight = FontWeight.Medium)
                            Text("₹${formatIndianCurrency(job.rate)}/hr")
                        }

                        HorizontalDivider(thickness = 0.8.dp, color = Color.LightGray.copy(alpha = 0.5f))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total Bill Amount:", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("₹${formatIndianCurrency(job.finalAmount)}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Paid Amount:", fontWeight = FontWeight.Medium)
                            Text("₹${formatIndianCurrency(job.paidAmount)}", color = Color(0xFF16A34A), fontWeight = FontWeight.SemiBold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Pending Due:", fontWeight = FontWeight.Medium)
                            Text(
                                text = if (job.pendingAmount > 0) "₹${formatIndianCurrency(job.pendingAmount)}" else "₹0 (Fully Paid)",
                                color = if (job.pendingAmount > 0) Color(0xFFDC2626) else Color(0xFF16A34A),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
        }
    }
}
