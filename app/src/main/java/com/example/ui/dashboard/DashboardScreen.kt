package com.example.ui.dashboard

import androidx.activity.compose.BackHandler
import com.example.ui.util.formatIndianCurrency
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.data.model.Job
import com.example.data.model.UserProfile
import com.example.data.repository.TimeBillRepository
import com.example.ui.jobs.JobCard
import com.example.ui.navigation.Screen
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.example.ui.components.UserAvatar
import com.example.ui.util.BackendIdGenerator
import androidx.compose.ui.text.style.TextOverflow
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private var hasShownInitialAppLoading = false

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    showBottomBar: Boolean = true,
    showTopBar: Boolean = true,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    var backPressedTime by remember { mutableStateOf(0L) }
    var showExitBanner by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    if (showBottomBar) {
        BackHandler {
            val currentTime = System.currentTimeMillis()
            if (currentTime - backPressedTime < 2000L) {
                (context as? android.app.Activity)?.finish()
            } else {
                backPressedTime = currentTime
                showExitBanner = true
                scope.launch {
                    delay(2000L)
                    showExitBanner = false
                }
            }
        }
    }

    val jobsState = repository.observeJobs(currentUserId).collectAsState(initial = repository.getCachedJobs(currentUserId) ?: emptyList())
    val customersState = repository.observeCustomers(currentUserId).collectAsState(initial = repository.getCachedCustomers(currentUserId) ?: emptyList())
    val paymentsState = repository.observePayments(currentUserId).collectAsState(initial = repository.getCachedPayments(currentUserId) ?: emptyList())
    val userProfileState = repository.observeUserProfile(currentUserId).collectAsState(initial = repository.getCachedUserProfile(currentUserId))
    val userProfile = userProfileState.value

    val authUser = try { Firebase.auth.currentUser } catch (e: Exception) { null }
    val userEmail = authUser?.email?.trim().orEmpty()
    val displayName = remember(userProfile?.name, authUser?.displayName, userEmail) {
        userProfile?.name?.takeIf { it.isNotBlank() && it != "Owner" }
            ?: authUser?.displayName?.takeIf { it.isNotBlank() && it != "Owner" }
            ?: BackendIdGenerator.deriveNameFromEmail(userEmail)
    }

    val displayPhotoUri = remember(userProfile?.profilePhotoUri, authUser?.photoUrl) {
        userProfile?.profilePhotoUri?.takeIf { it.isNotBlank() }
            ?: authUser?.photoUrl?.toString()?.takeIf { it.isNotBlank() }
    }

    // Automatically fetch & cache user profile if missing or default on Dashboard load
    LaunchedEffect(currentUserId) {
        if (currentUserId.isNotEmpty() && currentUserId != "local_offline_user") {
            try {
                repository.fetchAndCacheUserProfile(currentUserId)
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    val activeTimerData by com.example.service.TimerStateManager.timerData.collectAsState()
    val liveTimerSeconds by com.example.service.TimerStateManager.elapsedSeconds.collectAsState()

    val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
    val currentMonthStr = SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(Date())

    val todayJobs = jobsState.value.filter { it.date == todayStr }
    val todayMinutes = todayJobs.sumOf { it.billableDurationMinutes }
    val todayEarnings = todayJobs.sumOf { it.finalAmount }
    val todayHoursFormatted = String.format(Locale.getDefault(), "%dh %02dm", todayMinutes / 60, todayMinutes % 60)

    val monthJobs = jobsState.value.filter { it.date.startsWith(currentMonthStr) }
    val monthEarnings = monthJobs.sumOf { it.finalAmount }

    val totalPending = jobsState.value.sumOf { it.pendingAmount }
    val totalReceived = paymentsState.value.sumOf { it.amount }
    val pendingCustomersCount = remember(customersState.value, jobsState.value) {
        customersState.value.count { cust ->
            val custJobs = jobsState.value.filter { it.customerId == cust.customerId }
            val dues = if (custJobs.isNotEmpty()) custJobs.sumOf { it.pendingAmount } else cust.pendingAmount
            dues > 0
        }
    }

    val recentJobs = remember(jobsState.value) {
        jobsState.value.sortedWith(
            compareByDescending<Job> { it.createdAt }
                .thenByDescending { it.jobId }
        ).take(5)
    }

    var isLoading by remember { mutableStateOf(!hasShownInitialAppLoading) }
    LaunchedEffect(Unit) {
        if (!hasShownInitialAppLoading) {
            delay(600)
            hasShownInitialAppLoading = true
            isLoading = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = if (showTopBar) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            contentWindowInsets = if (showTopBar) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0),
            topBar = {
                if (showTopBar) {
                    TopAppBar(
                        title = {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val dateFormatted = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
                                    Text(
                                        text = dateFormatted,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                UserAvatar(
                                    photoUri = displayPhotoUri,
                                    name = displayName,
                                    email = userEmail,
                                    size = 48.dp,
                                    borderColor = MaterialTheme.colorScheme.surface,
                                    borderWidth = 2.dp,
                                    onClick = { onNavigate(Screen.Settings.route) }
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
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
                            selected = true,
                            onClick = {}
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
                            icon = { Icon(Icons.Default.Menu, contentDescription = null) },
                            label = { Text("More", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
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
                                repository.fetchAndCacheUserProfile(currentUserId)
                                repository.syncDataFromFirestore(currentUserId)
                            } catch (e: Exception) {
                                // ignore
                            }
                            delay(1000)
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
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp + padding.calculateBottomPadding())
                    ) {

                // Summary Cards Grid
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MetricCard(
                            modifier = Modifier.weight(1f),
                            title = "Today's Earnings",
                            value = "₹${formatIndianCurrency(todayEarnings)}",
                            subtitle = todayHoursFormatted,
                            icon = Icons.Default.TrendingUp,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            darkGlassAccent = Color(0xFF22D3EE)
                        )
                        MetricCard(
                            modifier = Modifier.weight(1f),
                            title = "Pending Payments",
                            value = "₹${formatIndianCurrency(totalPending)}",
                            subtitle = "$pendingCustomersCount customers",
                            icon = Icons.Default.Pending,
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            darkGlassAccent = Color(0xFFFB7185)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MetricCard(
                            modifier = Modifier.weight(1f),
                            title = "Month Earnings",
                            value = "₹${formatIndianCurrency(monthEarnings)}",
                            subtitle = "${monthJobs.size} jobs done",
                            icon = Icons.Default.CalendarMonth,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            darkGlassAccent = Color(0xFF38BDF8)
                        )
                        MetricCard(
                            modifier = Modifier.weight(1f),
                            title = "Total Received",
                            value = "₹${formatIndianCurrency(totalReceived)}",
                            subtitle = "${paymentsState.value.size} payments",
                            icon = Icons.Default.CheckCircle,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            darkGlassAccent = Color(0xFF34D399)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Live Active Timer Banner
                if (activeTimerData.isRunning) {
                    item {
                        val hours = liveTimerSeconds / 3600
                        val minutes = (liveTimerSeconds % 3600) / 60
                        val seconds = liveTimerSeconds % 60
                        val timeFormatted = String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
                        val liveAmount = ((liveTimerSeconds / 3600.0) * activeTimerData.hourlyRate).toInt()

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onNavigate(Screen.Timer.route) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(14.dp)
                                    .fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Timelapse,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "⏱️ ${activeTimerData.customer?.name ?: "Customer"} ($timeFormatted)",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Text(
                                            text = "${activeTimerData.service?.name ?: "Work"} • ₹$liveAmount (${if (activeTimerData.isPaused) "Paused" else "Running"})",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onNavigate(Screen.Timer.route) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onPrimary,
                                        contentColor = MaterialTheme.colorScheme.primary
                                    ),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text("Open", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                // Quick Actions
                item {
                    Text(
                        text = "Quick Actions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        QuickActionButton(
                            label = if (activeTimerData.isRunning) "Live Timer ⏱️" else "Start Timer",
                            icon = if (activeTimerData.isRunning) Icons.Default.Timelapse else Icons.Default.Timer,
                            circleBgColor = Color(0xFFFFD88E),
                            borderColor = Color(0xFFF3BA58),
                            iconTintColor = Color(0xFFB35E00)
                        ) { onNavigate(Screen.Timer.route) }
                        QuickActionButton(
                            label = "Manual Job",
                            icon = Icons.Default.EditNote,
                            circleBgColor = Color(0xFFB5E3DD),
                            borderColor = Color(0xFF93CEC6),
                            iconTintColor = Color(0xFF005C53)
                        ) { onNavigate(Screen.ManualJob.route) }
                        QuickActionButton(
                            label = "Customers",
                            icon = Icons.Default.PersonAdd,
                            circleBgColor = Color(0xFFFDB4C8),
                            borderColor = Color(0xFFF28EA9),
                            iconTintColor = Color(0xFF9E1F47)
                        ) { onNavigate(Screen.Customers.route) }
                        QuickActionButton(
                            label = "Expenses",
                            icon = Icons.Default.Receipt,
                            circleBgColor = Color(0xFFB7D3FB),
                            borderColor = Color(0xFF92B7F2),
                            iconTintColor = Color(0xFF1A4F9C)
                        ) { onNavigate(Screen.Expenses.route) }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        QuickActionButton(
                            label = "Payments",
                            icon = Icons.Default.Payments,
                            circleBgColor = Color(0xFFD9AEEC),
                            borderColor = Color(0xFFC18BDC),
                            iconTintColor = Color(0xFF63267E)
                        ) { onNavigate(Screen.Payments.route) }
                        QuickActionButton(
                            label = "Calendar",
                            icon = Icons.Default.DateRange,
                            circleBgColor = Color(0xFFFAA98B),
                            borderColor = Color(0xFFEE8A66),
                            iconTintColor = Color(0xFF9E3811)
                        ) { onNavigate(Screen.Calendar.route) }
                        QuickActionButton(
                            label = "Services",
                            icon = Icons.Default.Build,
                            circleBgColor = Color(0xFFBDD7A8),
                            borderColor = Color(0xFFA0C286),
                            iconTintColor = Color(0xFF335B1E)
                        ) { onNavigate(Screen.Services.route) }
                        QuickActionButton(
                            label = "Reports",
                            icon = Icons.Default.Assessment,
                            circleBgColor = Color(0xFFF2A0A0),
                            borderColor = Color(0xFFE17F7F),
                            iconTintColor = Color(0xFF981B2B)
                        ) { onNavigate(Screen.Reports.route) }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                // Recent Jobs Section
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recent Jobs",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = { onNavigate(Screen.Jobs.route) }) {
                            Text("View All")
                        }
                    }
                }

                if (jobsState.value.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.padding(20.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("No jobs recorded yet.", style = MaterialTheme.typography.bodyLarge)
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { onNavigate(Screen.Timer.route) },
                                shape = CircleShape
                            ) {
                                Text("Start Your First Job")
                            }
                        }
                    }
                } else {
                    items(recentJobs.size, key = { recentJobs[it].jobId }) { index ->
                        val job = recentJobs[index]
                        JobCard(
                            job = job,
                            showDivider = index < recentJobs.lastIndex,
                            onClick = { onNavigate(Screen.JobDetail.createRoute(job.jobId)) }
                        )
                    }
                }
            }
        }
        }
        }

        // Floating Animated Pill Banner
        AnimatedVisibility(
            visible = showExitBanner,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 75.dp),
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -it })
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.inverseSurface,
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Press back again to exit",
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 4.dp
                )
            }
        }
    }
}

@Composable
fun MetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    containerColor: androidx.compose.ui.graphics.Color,
    darkGlassAccent: androidx.compose.ui.graphics.Color = Color(0xFF22D3EE)
) {
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()
    val cardShape = RoundedCornerShape(12.dp)

    val finalContainerColor = if (isDark) {
        darkGlassAccent.copy(alpha = 0.14f)
    } else {
        containerColor.copy(alpha = 0.7f)
    }

    val cardBorder = if (isDark) {
        androidx.compose.foundation.BorderStroke(
            width = 1.25.dp,
            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(
                    darkGlassAccent.copy(alpha = 0.90f),
                    Color.White.copy(alpha = 0.45f),
                    darkGlassAccent.copy(alpha = 0.65f)
                )
            )
        )
    } else {
        androidx.compose.foundation.BorderStroke(1.dp, Color.LightGray.copy(alpha = 0.5f))
    }

    Surface(
        modifier = modifier,
        shape = cardShape,
        color = finalContainerColor,
        border = cardBorder,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title, 
                    style = MaterialTheme.typography.bodySmall, 
                    fontWeight = FontWeight.Medium,
                    color = if (isDark) Color.White.copy(alpha = 0.92f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    icon, 
                    contentDescription = null, 
                    modifier = Modifier.size(18.dp),
                    tint = if (isDark) darkGlassAccent else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                subtitle, 
                style = MaterialTheme.typography.bodySmall,
                color = if (isDark) Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun RowScope.QuickActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    circleBgColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    borderColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
    iconTintColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scope = rememberCoroutineScope()
    val scaleAnim = remember { androidx.compose.animation.core.Animatable(1f) }
    var isBouncing by remember { mutableStateOf(false) }

    LaunchedEffect(isPressed) {
        if (isPressed && !isBouncing) {
            scaleAnim.animateTo(
                targetValue = 0.86f,
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = 70,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing
                )
            )
        } else if (!isPressed && !isBouncing && scaleAnim.value != 1f) {
            scaleAnim.animateTo(
                targetValue = 1f,
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                    stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
                )
            )
        }
    }

    val triggerBounceClick: () -> Unit = {
        if (!isBouncing) {
            isBouncing = true
            scope.launch {
                try {
                    if (scaleAnim.value > 0.90f) {
                        scaleAnim.animateTo(
                            targetValue = 0.84f,
                            animationSpec = androidx.compose.animation.core.tween(
                                durationMillis = 65,
                                easing = androidx.compose.animation.core.FastOutSlowInEasing
                            )
                        )
                    }
                    launch {
                        scaleAnim.animateTo(
                            targetValue = 1.08f,
                            animationSpec = androidx.compose.animation.core.tween(
                                durationMillis = 85,
                                easing = androidx.compose.animation.core.LinearOutSlowInEasing
                            )
                        )
                        scaleAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = androidx.compose.animation.core.spring(
                                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                                stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
                            )
                        )
                    }
                    delay(95)
                    onClick()
                } finally {
                    isBouncing = false
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .weight(1f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = triggerBounceClick
            )
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            onClick = triggerBounceClick,
            interactionSource = interactionSource,
            modifier = Modifier
                .size(48.dp)
                .graphicsLayer {
                    scaleX = scaleAnim.value
                    scaleY = scaleAnim.value
                },
            shape = CircleShape,
            color = circleBgColor,
            border = androidx.compose.foundation.BorderStroke(1.5.dp, borderColor),
            shadowElevation = 2.5.dp,
            tonalElevation = 0.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(22.dp),
                    tint = iconTintColor
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1
        )
    }
}
