package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import com.example.data.repository.TimeBillRepository
import com.example.ui.components.UserAvatar
import com.example.ui.customers.CustomerListScreen
import com.example.ui.customers.CustomerSelectionBarState
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.jobs.JobListScreen
import com.example.ui.reports.ReportsScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.util.BackendIdGenerator
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class BottomNavTab(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MainTabContainerScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    initialTab: Int = 0,
    isConnected: Boolean = true,
    onOfflineActionBlocked: () -> Unit = {},
    onNavigate: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val pagerState = rememberPagerState(initialPage = initialTab.coerceIn(0, 4), pageCount = { 5 })
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var backPressedTime by remember { mutableStateOf(0L) }

    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 4)) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var activeScrollJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var scrollToken by remember { mutableIntStateOf(0) }
    var beyondViewportCount by remember { mutableIntStateOf(0) }
    var customerSelectionBar by remember { mutableStateOf(CustomerSelectionBarState()) }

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

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(340)
        beyondViewportCount = 4
    }

    LaunchedEffect(pagerState.currentPage, pagerState.targetPage, pagerState.isScrollInProgress, isProgrammaticScroll) {
        if (!isProgrammaticScroll) {
            selectedTab = if (pagerState.isScrollInProgress) pagerState.targetPage else pagerState.currentPage
        }
    }

    val smoothTabSpec = remember {
        tween<Float>(
            durationMillis = 260,
            easing = FastOutSlowInEasing
        )
    }

    val animateToTab: (Int) -> Unit = { targetPage ->
        val clampedTarget = targetPage.coerceIn(0, 4)
        selectedTab = clampedTarget
        if (pagerState.currentPage != clampedTarget || pagerState.isScrollInProgress) {
            val token = ++scrollToken
            isProgrammaticScroll = true
            activeScrollJob?.cancel()
            activeScrollJob = scope.launch {
                try {
                    pagerState.animateScrollToPage(
                        page = clampedTarget,
                        animationSpec = smoothTabSpec
                    )
                } finally {
                    if (scrollToken == token) {
                        isProgrammaticScroll = false
                        selectedTab = clampedTarget
                    }
                }
            }
        }
    }

    // Back handling:
    // 1. If on Customers tab with active selection, clear selection first.
    // 2. If on another tab, smoothly transition to Home (tab 0).
    // 3. If on Home (tab 0), double back within 2s exits the app.
    BackHandler(enabled = true) {
        if (selectedTab == 2 && customerSelectionBar.selectedCount > 0) {
            customerSelectionBar.onClearSelection()
        } else if (selectedTab != 0 || pagerState.currentPage != 0) {
            animateToTab(0)
        } else {
            val now = System.currentTimeMillis()
            if (now - backPressedTime < 2000L) {
                var ctx: android.content.Context? = context
                while (ctx is android.content.ContextWrapper) {
                    if (ctx is android.app.Activity) {
                        ctx.finish()
                        break
                    }
                    ctx = ctx.baseContext
                }
            } else {
                backPressedTime = now
                com.example.ui.components.ToastManager.showInfo(context, "Press back again to exit")
            }
        }
    }

    // Direct tab navigation handler for inner quick actions and buttons
    val handleTabNavigation: (String) -> Unit = { route ->
        if (!isConnected && route != Screen.Timer.route) {
            onOfflineActionBlocked()
        } else {
            when (route) {
                Screen.Dashboard.route -> animateToTab(0)
                Screen.Jobs.route -> animateToTab(1)
                Screen.Customers.route -> animateToTab(2)
                Screen.Reports.route -> animateToTab(3)
                Screen.Settings.route -> animateToTab(4)
                else -> onNavigate(route)
            }
        }
    }

    val tabs = remember {
        listOf(
            BottomNavTab("Home", Icons.Filled.Home, Icons.Outlined.Home),
            BottomNavTab("Jobs", Icons.Filled.Work, Icons.Outlined.WorkOutline),
            BottomNavTab("Customers", Icons.Filled.People, Icons.Outlined.PeopleOutline),
            BottomNavTab("Reports", Icons.Filled.BarChart, Icons.Outlined.BarChart),
            BottomNavTab("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
        )
    }

    val isDark = androidx.compose.foundation.isSystemInDarkTheme()
    val navDividerColor = if (isDark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color(0xFFD1D5DB)
    }

    val isCustomerSelectionActive = selectedTab == 2 && customerSelectionBar.selectedCount > 0
    val topBarContainerColor = if (isCustomerSelectionActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }

    val topBarContent: @Composable () -> Unit = {
        when (selectedTab) {
            0 -> {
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
                                val dateFormatted = remember {
                                    SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
                                }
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
                                onClick = { animateToTab(4) }
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
            2 -> {
                if (isCustomerSelectionActive) {
                    TopAppBar(
                        title = {
                            Text(
                                "${customerSelectionBar.selectedCount} Selected",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = customerSelectionBar.onClearSelection) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Cancel Selection",
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = customerSelectionBar.onToggleSelectAll) {
                                Icon(
                                    if (customerSelectionBar.isAllSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                                    contentDescription = "Select All",
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            IconButton(onClick = customerSelectionBar.onRequestDelete) {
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
            else -> {
                val headerTitle = when (selectedTab) {
                    1 -> "Job & Invoice Management"
                    3 -> "Business Reports & Analytics"
                    4 -> "Account & Profile"
                    else -> ""
                }
                CenterAlignedTopAppBar(
                    title = { Text(headerTitle, fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }
    }

    val isTopBarHoisted = RegisterStationaryTopBar(
        containerColor = topBarContainerColor,
        content = topBarContent
    )

    Scaffold(
        containerColor = if (isTopBarHoisted) MaterialTheme.colorScheme.surface else topBarContainerColor,
        contentWindowInsets = if (isTopBarHoisted) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!isTopBarHoisted) {
                topBarContent()
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = navDividerColor
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            val isSelected = selectedTab == index
                            ModernBottomNavButton(
                                tab = tab,
                                isSelected = isSelected,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (!isConnected && index != 0) {
                                        onOfflineActionBlocked()
                                    } else {
                                        animateToTab(index)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding()
                ),
            shape = if (isTopBarHoisted) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = isConnected,
                beyondViewportPageCount = beyondViewportCount,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                Box(modifier = Modifier.fillMaxSize()) {
                    when (page) {
                        0 -> DashboardScreen(
                            currentUserId = currentUserId,
                            repository = repository,
                            showBottomBar = false,
                            showTopBar = false,
                            onNavigate = handleTabNavigation
                        )
                        1 -> JobListScreen(
                            currentUserId = currentUserId,
                            repository = repository,
                            showBottomBar = false,
                            showTopBar = false,
                            onNavigate = handleTabNavigation,
                            onBack = { animateToTab(0) }
                        )
                        2 -> CustomerListScreen(
                            currentUserId = currentUserId,
                            repository = repository,
                            showBottomBar = false,
                            showTopBar = false,
                            onSelectionBarChange = { customerSelectionBar = it },
                            onNavigate = handleTabNavigation,
                            onBack = { animateToTab(0) }
                        )
                        3 -> ReportsScreen(
                            currentUserId = currentUserId,
                            repository = repository,
                            showBottomBar = false,
                            showTopBar = false,
                            onNavigate = handleTabNavigation,
                            onBack = { animateToTab(0) }
                        )
                        4 -> SettingsScreen(
                            currentUserId = currentUserId,
                            repository = repository,
                            showBottomBar = false,
                            showTopBar = false,
                            onNavigate = handleTabNavigation,
                            onSignOut = onSignOut,
                            onBack = { animateToTab(0) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModernBottomNavButton(
    tab: BottomNavTab,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    var measuredTextWidthPx by remember(tab.title) { mutableIntStateOf(0) }

    val fullTextWidthDp = if (measuredTextWidthPx > 0) {
        with(density) { measuredTextWidthPx.toDp() }
    } else {
        (tab.title.length * 6).dp
    }

    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) 1.06f else 0.95f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "nav_icon_scale"
    )

    val verticalOffset by animateDpAsState(
        targetValue = if (isSelected) (-2).dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "nav_vertical_offset"
    )

    val badgeAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "nav_badge_alpha"
    )

    val badgeScale by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.72f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "nav_badge_scale"
    )

    val iconTintColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "nav_icon_tint"
    )

    val labelColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "nav_label_color"
    )

    val lineWidth by animateDpAsState(
        targetValue = if (isSelected) fullTextWidthDp else 0.dp,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "nav_line_width"
    )

    val lineAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "nav_line_alpha"
    )

    val primaryColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Pure Circular Icon Badge without translucent hardware shadow polygon mesh
        Box(
            modifier = Modifier
                .size(36.dp)
                .offset(y = verticalOffset),
            contentAlignment = Alignment.Center
        ) {
            if (badgeAlpha > 0.005f) {
                androidx.compose.foundation.Canvas(
                    modifier = Modifier.fillMaxSize()
                ) {
                    drawCircle(
                        color = primaryColor.copy(alpha = badgeAlpha),
                        radius = (size.minDimension / 2f) * badgeScale
                    )
                }
            }
            Icon(
                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                contentDescription = tab.title,
                tint = iconTintColor,
                modifier = Modifier
                    .size(20.dp)
                    .scale(iconScale)
            )
        }

        Spacer(modifier = Modifier.height(3.dp))

        Text(
            text = tab.title,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            softWrap = false,
            onTextLayout = { layoutResult ->
                measuredTextWidthPx = layoutResult.size.width
            }
        )

        Spacer(modifier = Modifier.height(2.dp))

        // Bottom Animated Pill Line Indicator matching exact text length
        Box(
            modifier = Modifier
                .height(3.dp)
                .width(lineWidth)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = lineAlpha))
        )
    }
}
