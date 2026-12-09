package com.example.ui.reports

import androidx.activity.compose.BackHandler
import com.example.ui.util.formatIndianCurrency
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.TimeBillRepository
import com.example.ui.navigation.Screen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    showBottomBar: Boolean = true,
    showTopBar: Boolean = true,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

    val jobsState = repository.observeJobs(currentUserId).collectAsState(initial = repository.getCachedJobs(currentUserId) ?: emptyList())
    val paymentsState = repository.observePayments(currentUserId).collectAsState(initial = repository.getCachedPayments(currentUserId) ?: emptyList())
    val expensesState = repository.observeExpenses(currentUserId).collectAsState(initial = repository.getCachedExpenses(currentUserId) ?: emptyList())
    val customersState = repository.observeCustomers(currentUserId).collectAsState(initial = repository.getCachedCustomers(currentUserId) ?: emptyList())

    val totalIncome = jobsState.value.sumOf { it.finalAmount }
    val totalReceived = paymentsState.value.sumOf { it.amount }
    val totalPending = maxOf(0.0, totalIncome - totalReceived)
    val totalExpenses = expensesState.value.sumOf { it.amount }
    val netProfit = totalIncome - totalExpenses
    val totalMinutes = jobsState.value.sumOf { it.billableDurationMinutes }

    Scaffold(
        containerColor = if (showTopBar) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentWindowInsets = if (showTopBar) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0),
        topBar = {
            if (showTopBar) {
                CenterAlignedTopAppBar(
                    title = { Text("Business Reports & Analytics", fontWeight = FontWeight.Bold) },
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
                        selected = true,
                        onClick = {}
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
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + padding.calculateBottomPadding()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
            // Net Profit Banner Card
            val isDark = androidx.compose.foundation.isSystemInDarkTheme()
            val netProfitGlassAccent = Color(0xFF22D3EE)
            val netProfitBorder = if (isDark) {
                androidx.compose.foundation.BorderStroke(
                    width = 1.3.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF67E8F9).copy(alpha = 0.92f),
                            Color.White.copy(alpha = 0.50f),
                            netProfitGlassAccent.copy(alpha = 0.68f)
                        )
                    )
                )
            } else {
                androidx.compose.foundation.BorderStroke(0.8.dp, Color.LightGray.copy(alpha = 0.5f))
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isDark) netProfitGlassAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                ),
                border = netProfitBorder,
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Net Business Profit",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFFE0F2FE) else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Icon(
                            imageVector = Icons.Default.AccountBalanceWallet,
                            contentDescription = null,
                            tint = if (isDark) netProfitGlassAccent else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "₹${formatIndianCurrency(netProfit)}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) netProfitGlassAccent else MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Revenue (₹${formatIndianCurrency(totalIncome)}) - Expenses (₹${formatIndianCurrency(totalExpenses)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isDark) Color(0xFFBAE6FD).copy(alpha = 0.88f) else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }

            // 2x2 Grid of Colorful Cards
            Text("Financial Breakdown", fontWeight = FontWeight.Bold, fontSize = 16.sp)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AnalyticsStatCard(
                    title = "Total Invoiced",
                    amount = "₹${formatIndianCurrency(totalIncome)}",
                    icon = Icons.Default.TrendingUp,
                    cardColor = Color(0xFFE0F2FE),
                    textColor = Color(0xFF0369A1),
                    darkAccentColor = Color(0xFF38BDF8),
                    modifier = Modifier.weight(1f)
                )
                AnalyticsStatCard(
                    title = "Total Received",
                    amount = "₹${formatIndianCurrency(totalReceived)}",
                    icon = Icons.Default.CheckCircle,
                    cardColor = Color(0xFFDCFCE7),
                    textColor = Color(0xFF15803D),
                    darkAccentColor = Color(0xFF4ADE80),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AnalyticsStatCard(
                    title = "Pending Dues",
                    amount = "₹${formatIndianCurrency(totalPending)}",
                    icon = Icons.Default.HourglassTop,
                    cardColor = Color(0xFFFFEDD5),
                    textColor = Color(0xFFC2410C),
                    darkAccentColor = Color(0xFFFB923C),
                    modifier = Modifier.weight(1f)
                )
                AnalyticsStatCard(
                    title = "Total Expenses",
                    amount = "₹${formatIndianCurrency(totalExpenses)}",
                    icon = Icons.Default.ReceiptLong,
                    cardColor = Color(0xFFFFE4E6),
                    textColor = Color(0xFFBE123C),
                    darkAccentColor = Color(0xFFFB7185),
                    modifier = Modifier.weight(1f)
                )
            }

            // Productivity & Work Summary Section
            Text("Work & Operations", fontWeight = FontWeight.Bold, fontSize = 16.sp)

            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ProductivityRow(
                    title = "Total Working Hours",
                    value = "${totalMinutes / 60}h ${totalMinutes % 60}m",
                    icon = Icons.Default.Schedule,
                    iconTint = Color(0xFF6366F1)
                )
                HorizontalDivider(thickness = 0.8.dp, color = Color.LightGray.copy(alpha = 0.5f))
                ProductivityRow(
                    title = "Total Jobs Completed",
                    value = "${jobsState.value.size} Jobs",
                    icon = Icons.Default.Agriculture,
                    iconTint = Color(0xFF0284C7)
                )
                HorizontalDivider(thickness = 0.8.dp, color = Color.LightGray.copy(alpha = 0.5f))
                ProductivityRow(
                    title = "Active Customers",
                    value = "${customersState.value.size} Clients",
                    icon = Icons.Default.People,
                    iconTint = Color(0xFF0D9488)
                )
            }
        }
        }
        }
    }
}

@Composable
fun AnalyticsStatCard(
    title: String,
    amount: String,
    icon: ImageVector,
    cardColor: Color,
    textColor: Color,
    darkAccentColor: Color = textColor,
    modifier: Modifier = Modifier
) {
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()
    val effectiveTextColor = if (isDark) darkAccentColor else textColor
    val cardBorder = if (isDark) {
        androidx.compose.foundation.BorderStroke(
            width = 1.25.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    darkAccentColor.copy(alpha = 0.90f),
                    Color.White.copy(alpha = 0.45f),
                    darkAccentColor.copy(alpha = 0.65f)
                )
            )
        )
    } else {
        androidx.compose.foundation.BorderStroke(0.8.dp, textColor.copy(alpha = 0.25f))
    }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) darkAccentColor.copy(alpha = 0.14f) else cardColor.copy(alpha = 0.7f)
        ),
        border = cardBorder,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = effectiveTextColor)
                Icon(icon, contentDescription = null, tint = effectiveTextColor, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(amount, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = effectiveTextColor)
        }
    }
}

@Composable
fun ProductivityRow(
    title: String,
    value: String,
    icon: ImageVector,
    iconTint: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = iconTint.copy(alpha = 0.12f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp)
        }
        Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}
