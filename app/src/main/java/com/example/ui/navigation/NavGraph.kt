package com.example.ui.navigation

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.example.data.model.UserProfile
import com.example.data.repository.TimeBillRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.calendar.CalendarScreen
import com.example.ui.customers.AddCustomerScreen
import com.example.ui.customers.CustomerDetailScreen
import com.example.ui.expenses.ExpenseListScreen
import com.example.ui.jobs.JobDetailScreen
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.payments.PaymentListScreen
import com.example.ui.payments.ReceivePaymentScreen
import com.example.ui.services.ServiceListScreen
import com.example.ui.setup.SetupScreen
import com.example.ui.timer.ManualJobScreen
import com.example.ui.timer.TimerScreen
import com.example.ui.legal.LegalDocumentScreen
import com.example.ui.legal.LegalSection
import com.example.ui.settings.UpdatePasswordScreen
import com.example.ui.util.PdfInvoiceGenerator
import com.example.ui.util.formatIndianCurrency

data class StationaryTopBarEntry(
    val containerColor: Color,
    val content: @Composable () -> Unit
)

class StationaryTopBarRegistry {
    val entries = mutableStateMapOf<String, StationaryTopBarEntry>()
}

val LocalStationaryTopBarRegistry = staticCompositionLocalOf<StationaryTopBarRegistry?> { null }
val LocalNavBackStackEntryId = compositionLocalOf<String?> { null }

@Composable
fun RegisterStationaryTopBar(
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    content: @Composable () -> Unit
): Boolean {
    val registry = LocalStationaryTopBarRegistry.current
    val entryId = LocalNavBackStackEntryId.current
    if (registry != null && entryId != null) {
        val currentContent by rememberUpdatedState(content)
        SideEffect {
            registry.entries[entryId] = StationaryTopBarEntry(
                containerColor = containerColor,
                content = { currentContent() }
            )
        }
        return true
    }
    return false
}

sealed class Screen(val route: String) {
    object Onboarding : Screen("onboarding")
    object Auth : Screen("auth")
    object Setup : Screen("setup")
    object MainTabs : Screen("main_tabs")
    object Dashboard : Screen("dashboard")
    object Timer : Screen("timer")
    object ManualJob : Screen("manual_job")
    object Customers : Screen("customers")
    object AddCustomer : Screen("add_customer")
    object CustomerDetail : Screen("customer_detail/{customerId}") {
        fun createRoute(customerId: String) = "customer_detail/$customerId"
    }
    object ReceivePayment : Screen("receive_payment?customerId={customerId}") {
        fun createRoute(customerId: String = "") = if (customerId.isNotEmpty()) "receive_payment?customerId=$customerId" else "receive_payment"
    }
    object Services : Screen("services")
    object Jobs : Screen("jobs")
    object JobDetail : Screen("job_detail/{jobId}") {
        fun createRoute(jobId: String) = "job_detail/$jobId"
    }
    object Payments : Screen("payments")
    object Expenses : Screen("expenses")
    object Reports : Screen("reports")
    object Calendar : Screen("calendar")
    object Settings : Screen("settings")
    object UpdatePassword : Screen("update_password")
    object Legal : Screen("legal?section={section}") {
        fun createRoute(section: String = LegalSection.TERMS.key) = "legal?section=$section"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeBillNavGraph(
    navController: NavHostController,
    repository: TimeBillRepository,
    currentUserId: String,
    userProfile: UserProfile?,
    isConnected: Boolean = true,
    onOfflineActionBlocked: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val startRoute = Screen.MainTabs.route
    val topBarRegistry = remember { StationaryTopBarRegistry() }

    val safeNavigate: (String) -> Unit = { route ->
        if (!isConnected && route != Screen.Timer.route && !route.startsWith("legal")) {
            onOfflineActionBlocked()
        } else {
            navController.navigate(route)
        }
    }

    val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(
        durationMillis = 320,
        easing = androidx.compose.animation.core.FastOutSlowInEasing
    )
    val fadeSpec = tween<Float>(
        durationMillis = 320,
        easing = androidx.compose.animation.core.FastOutSlowInEasing
    )

    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route
    val currentEntryId = currentBackStackEntry?.id
    val registeredTopBar = currentEntryId?.let { topBarRegistry.entries[it] }
    val hasStationaryHeader = currentRoute !in listOf(Screen.Onboarding.route, Screen.Auth.route, Screen.Setup.route)

    CompositionLocalProvider(LocalStationaryTopBarRegistry provides topBarRegistry) {
        Scaffold(
            containerColor = if (hasStationaryHeader) {
                registeredTopBar?.containerColor ?: MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
            topBar = {
                if (hasStationaryHeader) {
                    if (registeredTopBar != null) {
                        registeredTopBar.content()
                    } else {
                        // Frame-0 instant header fallback before new screen registers its SideEffect
                        when (currentRoute) {
                            Screen.JobDetail.route -> {
                                TopAppBar(
                                    title = { Text("Invoice", fontWeight = FontWeight.Bold) },
                                    navigationIcon = {
                                        IconButton(onClick = { navController.popBackStack() }) {
                                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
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
                            Screen.CustomerDetail.route -> {
                                val customerId = currentBackStackEntry?.arguments?.getString("customerId") ?: ""
                                val customer = repository.getCachedCustomers(currentUserId)?.find { it.customerId == customerId }
                                val cachedCustomerJobs = repository.getCachedJobs(currentUserId)?.filter { it.customerId == customerId } ?: emptyList()
                                val cachedCustomerPayments = repository.getCachedPayments(currentUserId)?.filter { it.customerId == customerId } ?: emptyList()
                                TopAppBar(
                                    title = {
                                        Text(
                                            text = customer?.name ?: "Customer",
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    },
                                    navigationIcon = {
                                        IconButton(onClick = { navController.popBackStack() }) {
                                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                                        }
                                    },
                                    actions = {
                                        if (customer != null) {
                                            IconButton(onClick = {
                                                PdfInvoiceGenerator.generateAndShareCustomerLedgerPdf(
                                                    context = context,
                                                    customer = customer,
                                                    customerJobs = cachedCustomerJobs,
                                                    customerPayments = cachedCustomerPayments,
                                                    userProfile = userProfile
                                                )
                                            }) {
                                                Icon(Icons.Default.Share, contentDescription = "Share Customer Statement PDF")
                                            }
                                            IconButton(onClick = {
                                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${customer.mobile}"))
                                                context.startActivity(intent)
                                            }) {
                                                Icon(Icons.Default.Phone, contentDescription = "Call")
                                            }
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
                            else -> {
                                val fallbackTitle = when (currentRoute) {
                                    Screen.Timer.route -> "Work Timer & Billing"
                                    Screen.ManualJob.route -> "Manual Job Entry"
                                    Screen.AddCustomer.route -> "Add Customer"
                                    Screen.ReceivePayment.route -> "Receive Payment"
                                    Screen.Services.route -> "Services & Rates"
                                    Screen.Payments.route -> "Payment History"
                                    Screen.Expenses.route -> "Expenses Manager"
                                    Screen.Calendar.route -> "Job Calendar"
                                    Screen.UpdatePassword.route -> "Update Password"
                                    Screen.Legal.route -> LegalSection.fromKey(currentBackStackEntry?.arguments?.getString("section")).fullTitle
                                    else -> ""
                                }
                                if (fallbackTitle.isNotEmpty()) {
                                    TopAppBar(
                                        title = { Text(fallbackTitle, fontWeight = FontWeight.Bold) },
                                        navigationIcon = {
                                            IconButton(onClick = { navController.popBackStack() }) {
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
                            }
                        }
                    }
                }
            }
        ) { rootPadding ->
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = if (hasStationaryHeader) rootPadding.calculateTopPadding() else 0.dp),
                shape = if (hasStationaryHeader) RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) else RoundedCornerShape(0.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                NavHost(
                    navController = navController,
                    startDestination = startRoute,
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { fullWidth -> fullWidth },
                            animationSpec = slideSpec
                        )
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { fullWidth -> -fullWidth / 3 },
                            animationSpec = slideSpec
                        ) + fadeOut(
                            targetAlpha = 0.85f,
                            animationSpec = fadeSpec
                        )
                    },
                    popEnterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { fullWidth -> -fullWidth / 3 },
                            animationSpec = slideSpec
                        ) + fadeIn(
                            initialAlpha = 0.85f,
                            animationSpec = fadeSpec
                        )
                    },
                    popExitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { fullWidth -> fullWidth },
                            animationSpec = slideSpec
                        )
                    }
                ) {
                    composable(Screen.MainTabs.route) { backStackEntry ->
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            MainTabContainerScreen(
                                currentUserId = currentUserId,
                                repository = repository,
                                initialTab = 0,
                                isConnected = isConnected,
                                onOfflineActionBlocked = onOfflineActionBlocked,
                                onNavigate = safeNavigate,
                                onSignOut = onSignOut
                            )
                        }
                    }
                    composable(Screen.Onboarding.route) {
                        OnboardingScreen(
                            onFinish = { safeNavigate(Screen.Setup.route) }
                        )
                    }
                    composable(Screen.Auth.route) {
                        AuthScreen(
                            onAuthSuccess = {
                                navController.navigate(Screen.MainTabs.route) { popUpTo(Screen.Auth.route) { inclusive = true } }
                            }
                        )
                    }
                    composable(Screen.Setup.route) {
                        SetupScreen(
                            currentUserId = currentUserId,
                            initialProfile = userProfile,
                            onSaveComplete = { profile ->
                                scope.launch {
                                    try {
                                        repository.saveUserProfile(profile)
                                    } catch (e: Exception) {
                                        // ignore
                                    }
                                }
                                navController.navigate(Screen.MainTabs.route) { popUpTo(Screen.Setup.route) { inclusive = true } }
                            }
                        )
                    }
                    composable(Screen.Timer.route) { backStackEntry ->
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            TimerScreen(
                                currentUserId = currentUserId,
                                repository = repository,
                                onFinish = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Screen.ManualJob.route) { backStackEntry ->
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            ManualJobScreen(
                                currentUserId = currentUserId,
                                repository = repository,
                                onFinish = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Screen.AddCustomer.route) { backStackEntry ->
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            AddCustomerScreen(
                                currentUserId = currentUserId,
                                repository = repository,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Screen.CustomerDetail.route) { backStackEntry ->
                        val customerId = backStackEntry.arguments?.getString("customerId") ?: ""
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            CustomerDetailScreen(
                                currentUserId = currentUserId,
                                customerId = customerId,
                                repository = repository,
                                onNavigate = safeNavigate,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(
                        route = Screen.ReceivePayment.route,
                        arguments = listOf(
                            navArgument("customerId") {
                                type = NavType.StringType
                                defaultValue = ""
                                nullable = true
                            }
                        )
                    ) { backStackEntry ->
                        val customerId = backStackEntry.arguments?.getString("customerId") ?: ""
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            ReceivePaymentScreen(
                                currentUserId = currentUserId,
                                initialCustomerId = customerId,
                                repository = repository,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Screen.Services.route) { backStackEntry ->
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            ServiceListScreen(
                                currentUserId = currentUserId,
                                repository = repository,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Screen.JobDetail.route) { backStackEntry ->
                        val jobId = backStackEntry.arguments?.getString("jobId") ?: ""
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            JobDetailScreen(
                                currentUserId = currentUserId,
                                jobId = jobId,
                                repository = repository,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Screen.Payments.route) { backStackEntry ->
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            PaymentListScreen(
                                currentUserId = currentUserId,
                                repository = repository,
                                onNavigate = safeNavigate,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Screen.Expenses.route) { backStackEntry ->
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            ExpenseListScreen(
                                currentUserId = currentUserId,
                                repository = repository,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Screen.Calendar.route) { backStackEntry ->
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            CalendarScreen(
                                currentUserId = currentUserId,
                                repository = repository,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(Screen.UpdatePassword.route) { backStackEntry ->
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            UpdatePasswordScreen(
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    composable(
                        route = Screen.Legal.route,
                        arguments = listOf(
                            navArgument("section") {
                                type = NavType.StringType
                                defaultValue = LegalSection.TERMS.key
                                nullable = true
                            }
                        )
                    ) { backStackEntry ->
                        val sectionKey = backStackEntry.arguments?.getString("section")
                        CompositionLocalProvider(LocalNavBackStackEntryId provides backStackEntry.id) {
                            LegalDocumentScreen(
                                initialSection = LegalSection.fromKey(sectionKey),
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
