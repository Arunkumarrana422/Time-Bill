package com.example.ui.settings

import android.content.Context
import com.example.R
import com.example.ui.util.formatIndianCurrency
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.UserProfile
import com.example.data.repository.TimeBillRepository
import com.example.ui.components.UserAvatar
import com.example.ui.navigation.Screen
import com.example.ui.util.BackendIdGenerator
import com.example.ui.util.ImageUtils
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentUserId: String,
    repository: TimeBillRepository,
    showBottomBar: Boolean = true,
    showTopBar: Boolean = true,
    onNavigate: (String) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val auth = Firebase.auth
    val scope = rememberCoroutineScope()
    val userProfileState = repository.observeUserProfile(currentUserId).collectAsState(initial = repository.getCachedUserProfile(currentUserId))
    val observedProfile = userProfileState.value

    var localProfileOverride by remember { mutableStateOf<UserProfile?>(null) }
    val userProfile = localProfileOverride ?: observedProfile

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showEraseDataDialog by remember { mutableStateOf(false) }
    var eraseConfirmationText by remember { mutableStateOf("") }
    var isErasingData by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showPhotoOptionsDialog by remember { mutableStateOf(false) }
    var isPhotoLoading by remember { mutableStateOf(false) }

    var editName by remember { mutableStateOf("") }
    var editBusinessName by remember { mutableStateOf("") }
    var editMobile by remember { mutableStateOf("") }
    var editAddress by remember { mutableStateOf("") }
    var editDefaultService by remember { mutableStateOf("") }
    var editDefaultRate by remember { mutableStateOf("") }
    var editProfileError by remember { mutableStateOf<String?>(null) }
    var isSavingProfile by remember { mutableStateOf(false) }

    // Instant sync on opening Account / Settings to guarantee registration data & photo appear immediately
    LaunchedEffect(currentUserId) {
        if (currentUserId.isNotEmpty() && currentUserId != "local_offline_user") {
            try {
                val fetched = repository.fetchAndCacheUserProfile(currentUserId)
                if (fetched != null && localProfileOverride == null) {
                    localProfileOverride = fetched
                }
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    // Convert and save photo as Base64 in Firestore & Room
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                isPhotoLoading = true
                val base64 = ImageUtils.uriToBase64(context, it, maxDimension = 320, quality = 80)
                if (base64 != null) {
                    val current = userProfile ?: UserProfile(userId = currentUserId)
                    val updatedProfile = current.copy(
                        userId = currentUserId,
                        profilePhotoUri = base64
                    )
                    localProfileOverride = updatedProfile
                    repository.saveUserProfile(updatedProfile)
                    com.example.ui.components.ToastManager.showSuccess(context, "Photo updated successfully!")
                }
                isPhotoLoading = false
            }
        }
    }

    val displayEmail = auth.currentUser?.email?.trim().orEmpty().ifBlank { "Not set" }

    val activePhotoUri = remember(userProfile?.profilePhotoUri, auth.currentUser?.photoUrl) {
        userProfile?.profilePhotoUri?.takeIf { it.isNotBlank() }
            ?: auth.currentUser?.photoUrl?.toString()?.takeIf { it.isNotBlank() }
    }

    // Decode Base64 bitmap instantly if available
    val decodedBitmap by remember(activePhotoUri) {
        derivedStateOf {
            val photo = activePhotoUri
            if (!photo.isNullOrEmpty()) {
                ImageUtils.base64ToBitmap(photo)
            } else null
        }
    }

    val inferredName = remember(userProfile?.name, auth.currentUser?.displayName, displayEmail) {
        userProfile?.name?.takeIf { it.isNotBlank() && it != "Owner" }
            ?: auth.currentUser?.displayName?.takeIf { it.isNotBlank() && it != "Owner" }
            ?: BackendIdGenerator.deriveNameFromEmail(displayEmail.takeIf { it != "Not set" })
    }

    val displayBusiness = remember(userProfile) {
        userProfile?.businessName?.takeIf { 
            it.isNotBlank() && it != "My Business" && !it.endsWith("Farm & Machinery Services") 
        } ?: "Not set"
    }
    val displayMobile = userProfile?.mobile?.takeIf { it.isNotBlank() } ?: auth.currentUser?.phoneNumber?.takeIf { it.isNotBlank() } ?: "Not set"
    val displayAddress = userProfile?.address?.takeIf { it.isNotBlank() } ?: "Not set"
    val displayService = userProfile?.defaultService?.takeIf { it.isNotBlank() } ?: "Tractor Ploughing"
    val displayRate = "₹${formatIndianCurrency(userProfile?.defaultRate ?: 1000.0)}/hr"

    val isProfileIncomplete = (userProfile?.mobile.isNullOrBlank() || userProfile?.address.isNullOrBlank() || userProfile?.name.isNullOrBlank() || userProfile?.name == "Owner" || displayBusiness == "Not set")

    Scaffold(
        containerColor = if (showTopBar) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentWindowInsets = if (showTopBar) ScaffoldDefaults.contentWindowInsets else WindowInsets(0, 0, 0, 0),
        topBar = {
            if (showTopBar) {
                CenterAlignedTopAppBar(
                    title = { Text("Account & Profile", fontWeight = FontWeight.Bold) },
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
                        selected = false,
                        onClick = { onNavigate(Screen.Reports.route) }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Settings", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        selected = true,
                        onClick = {}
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + padding.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            // Setup Incomplete Notice Banner if mobile/address/name not set
            if (isProfileIncomplete) {
                val bannerShape = RoundedCornerShape(14.dp)
                Surface(
                    shape = bannerShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(bannerShape)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("⚡ Complete Business Profile", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("Set your name, mobile number & village location", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                        }
                        Button(
                            onClick = {
                                editName = inferredName
                                editBusinessName = userProfile?.businessName?.takeIf { it != "My Business" && !it.endsWith("Farm & Machinery Services") } ?: ""
                                editMobile = userProfile?.mobile ?: ""
                                editAddress = userProfile?.address ?: ""
                                editDefaultService = userProfile?.defaultService ?: "Tractor Ploughing"
                                editDefaultRate = (userProfile?.defaultRate ?: 1000.0).toInt().toString()
                                showEditProfileDialog = true
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("Setup Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Business Profile Header Row + Elevated Profile Card
            val isDark = isSystemInDarkTheme()
            val profileCardBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLow else Color.White
            val profileCardBorder = if (isDark) {
                BorderStroke(
                    width = 1.2.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                            Color.White.copy(alpha = 0.34f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                        )
                    )
                )
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            }
            val rowDividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.32f else 0.45f)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header Row: "Business Profile" + Outlined Pill "Edit Profile" Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Business Profile",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedButton(
                        onClick = {
                            editName = inferredName
                            editBusinessName = userProfile?.businessName?.takeIf { it != "My Business" && !it.endsWith("Farm & Machinery Services") } ?: ""
                            editMobile = userProfile?.mobile ?: ""
                            editAddress = userProfile?.address ?: ""
                            editDefaultService = userProfile?.defaultService ?: "Tractor Ploughing"
                            editDefaultRate = (userProfile?.defaultRate ?: 1000.0).toInt().toString()
                            showEditProfileDialog = true
                        },
                        shape = CircleShape,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.6f else 0.45f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.06f),
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .testTag("edit_profile_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Edit Profile",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Business Profile Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = profileCardBg,
                    border = profileCardBorder,
                    shadowElevation = if (isDark) 4.dp else 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("business_profile_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Profile Photo Circle with Outer Ring, Inner Gap & Camera Badge
                        Box(
                            modifier = Modifier.size(104.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(98.dp)
                                    .clip(CircleShape)
                                    .border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    .background(profileCardBg)
                                    .padding(4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                UserAvatar(
                                    photoUri = activePhotoUri,
                                    name = inferredName,
                                    email = displayEmail,
                                    size = 90.dp,
                                    borderColor = Color.Transparent,
                                    borderWidth = 0.dp,
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                            }

                            if (isPhotoLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(32.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 3.dp
                                )
                            }

                            // Bottom-Right Camera Icon Badge
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                shadowElevation = 3.dp,
                                border = BorderStroke(2.5.dp, profileCardBg),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(34.dp)
                                    .testTag("change_profile_photo_button")
                                    .clickable {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.CameraAlt,
                                        contentDescription = "Change Photo",
                                        modifier = Modifier.size(17.dp),
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Centered Owner Name below Avatar
                        Text(
                            text = inferredName,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        HorizontalDivider(thickness = 0.8.dp, color = rowDividerColor)

                        // Icon-Prefixed Business Details List
                        Column(modifier = Modifier.fillMaxWidth()) {
                            ProfileInfoRow(
                                icon = Icons.Default.Person,
                                label = "Owner Name",
                                value = inferredName
                            )
                            HorizontalDivider(thickness = 0.8.dp, color = rowDividerColor)

                            ProfileInfoRow(
                                icon = Icons.Default.BusinessCenter,
                                label = "Business Name",
                                value = displayBusiness,
                                valueColor = if (displayBusiness == "Not set") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            HorizontalDivider(thickness = 0.8.dp, color = rowDividerColor)

                            ProfileInfoRow(
                                icon = Icons.Default.Email,
                                label = "Email Address",
                                value = displayEmail
                            )
                            HorizontalDivider(thickness = 0.8.dp, color = rowDividerColor)

                            ProfileInfoRow(
                                icon = Icons.Default.Phone,
                                label = "Mobile Number",
                                value = displayMobile,
                                valueColor = if (displayMobile == "Not set") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            HorizontalDivider(thickness = 0.8.dp, color = rowDividerColor)

                            ProfileInfoRow(
                                icon = Icons.Default.LocationOn,
                                label = "Village / Location",
                                value = displayAddress,
                                valueColor = if (displayAddress == "Not set") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            HorizontalDivider(thickness = 0.8.dp, color = rowDividerColor)

                            ProfileInfoRow(
                                icon = Icons.Default.CurrencyRupee,
                                label = "Default Hourly Rate",
                                value = displayRate,
                                filledCircleIcon = true,
                                highlightBadge = true,
                                isDark = isDark
                            )
                        }
                    }
                }
            }

            // Quick App Management List without Card or shadow
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Business Management", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(modifier = Modifier.height(4.dp))

                SettingsActionItem(
                    icon = Icons.Default.Build,
                    title = "Services & Hourly Rates",
                    subtitle = "Configure machinery & billing rates",
                    onClick = { onNavigate(Screen.Services.route) }
                )
                HorizontalDivider(thickness = 0.8.dp, color = Color.LightGray.copy(alpha = 0.5f))
                SettingsActionItem(
                    icon = Icons.Default.Receipt,
                    title = "Expenses Manager",
                    subtitle = "Track diesel, repair & maintenance",
                    onClick = { onNavigate(Screen.Expenses.route) }
                )
                HorizontalDivider(thickness = 0.8.dp, color = Color.LightGray.copy(alpha = 0.5f))
                SettingsActionItem(
                    icon = Icons.Default.Assessment,
                    title = "Reports & Profit Analytics",
                    subtitle = "View earnings, received & pending dues",
                    onClick = { onNavigate(Screen.Reports.route) }
                )
                HorizontalDivider(thickness = 0.8.dp, color = Color.LightGray.copy(alpha = 0.5f))
                SettingsActionItem(
                    icon = Icons.Default.Lock,
                    title = "Update Password",
                    subtitle = "Change your account password securely",
                    onClick = { onNavigate(Screen.UpdatePassword.route) }
                )
            }



            // Account Actions / Logout & Erase All Data Section
            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Clean Outlined Logout Button (Border Only)
                OutlinedButton(
                    onClick = { showLogoutDialog = true },
                    shape = CircleShape,
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("logout_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Logout,
                        contentDescription = "Logout",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Logout",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1
                    )
                }

                // Clean Outlined Erase All Data Button (Border Only, to the right of Logout)
                OutlinedButton(
                    onClick = {
                        eraseConfirmationText = ""
                        showEraseDataDialog = true
                    },
                    shape = CircleShape,
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("erase_all_data_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = "Erase All Data",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Erase All Data",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
        }
    }

    // Photo Options Dialog: Gallery Picker, Preset Avatars, Remove
    if (showPhotoOptionsDialog) {
        val presetList = listOf(
            Triple("Farmer", "AG", 0xFF2E7D32.toInt()),
            Triple("Tractor", "TR", 0xFF1B5E20.toInt()),
            Triple("Business", "BP", 0xFF1565C0.toInt()),
            Triple("Contractor", "CO", 0xFFE65100.toInt()),
            Triple("Technician", "TC", 0xFF00695C.toInt()),
            Triple("Leader", "ST", 0xFF6A1B9A.toInt())
        )

        AlertDialog(
            onDismissRequest = { showPhotoOptionsDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Profile Photo", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        "Upload from device or choose a custom preset avatar:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Option 1: Gallery Picker Button
                    OutlinedButton(
                        onClick = {
                            showPhotoOptionsDialog = false
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = CircleShape
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Choose from Gallery")
                    }

                    Text(
                        "Or Choose a Preset Avatar:",
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Preset Avatars Grid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        presetList.take(3).forEach { (label, initials, colorInt) ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val base64 = ImageUtils.generatePresetAvatarBase64(initials, colorInt)
                                        if (base64.isNotEmpty()) {
                                            val current = userProfile ?: UserProfile(userId = currentUserId)
                                            val updated = current.copy(userId = currentUserId, profilePhotoUri = base64)
                                            localProfileOverride = updated
                                            scope.launch {
                                                repository.saveUserProfile(updated)
                                            }
                                            com.example.ui.components.ToastManager.showSuccess(context, "Avatar updated successfully!")
                                            showPhotoOptionsDialog = false
                                        }
                                    }
                                    .padding(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(Color(colorInt)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(label, fontSize = 11.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        presetList.drop(3).take(3).forEach { (label, initials, colorInt) ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val base64 = ImageUtils.generatePresetAvatarBase64(initials, colorInt)
                                        if (base64.isNotEmpty()) {
                                            val current = userProfile ?: UserProfile(userId = currentUserId)
                                            val updated = current.copy(userId = currentUserId, profilePhotoUri = base64)
                                            localProfileOverride = updated
                                            scope.launch {
                                                repository.saveUserProfile(updated)
                                            }
                                            com.example.ui.components.ToastManager.showSuccess(context, "Avatar updated successfully!")
                                            showPhotoOptionsDialog = false
                                        }
                                    }
                                    .padding(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(Color(colorInt)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(label, fontSize = 11.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    if (!activePhotoUri.isNullOrEmpty()) {
                        TextButton(
                            onClick = {
                                val current = userProfile ?: UserProfile(userId = currentUserId)
                                val updated = current.copy(userId = currentUserId, profilePhotoUri = "")
                                localProfileOverride = updated
                                scope.launch {
                                    repository.saveUserProfile(updated)
                                }
                                com.example.ui.components.ToastManager.showSuccess(context, "Photo removed. Initials avatar active.")
                                showPhotoOptionsDialog = false
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Remove Photo (Use Initials)")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPhotoOptionsDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // Edit Profile Dialog
    if (showEditProfileDialog) {
        val isNameError = editProfileError != null && editName.isBlank()
        val isBusinessError = editProfileError != null && editBusinessName.isBlank()
        val isMobileError = (editProfileError != null && (editMobile.isBlank() || editMobile.length != 10)) || (editMobile.isNotEmpty() && editMobile.length < 10)

        AlertDialog(
            onDismissRequest = { 
                showEditProfileDialog = false 
                editProfileError = null
            },
            title = { Text("Edit Profile & Business Details", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { 
                            editName = it
                            editProfileError = null
                        },
                        label = { Text("Owner / Full Name *") },
                        singleLine = true,
                        isError = isNameError,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editBusinessName,
                        onValueChange = { 
                            editBusinessName = it
                            editProfileError = null
                        },
                        label = { Text("Business Name *") },
                        singleLine = true,
                        isError = isBusinessError,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editMobile,
                        onValueChange = { 
                            editMobile = it.filter { ch -> ch.isDigit() }.take(10)
                            editProfileError = null
                        },
                        label = { Text("Mobile Number *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = isMobileError,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editAddress,
                        onValueChange = { editAddress = it },
                        label = { Text("Village / Location / Address (Optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editDefaultService,
                        onValueChange = { editDefaultService = it },
                        label = { Text("Default Service Name") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editDefaultRate,
                        onValueChange = { editDefaultRate = it },
                        label = { Text("Default Hourly Rate (₹)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalName = editName.trim().ifBlank { inferredName }
                        val finalBusiness = editBusinessName.trim()
                        val finalMobile = editMobile.trim()

                        if (finalName.isBlank()) {
                            editProfileError = "Owner name is required *"
                            return@Button
                        }
                        if (finalBusiness.isBlank()) {
                            editProfileError = "Business name is required *"
                            return@Button
                        }
                        if (finalMobile.isBlank() || finalMobile.length != 10) {
                            editProfileError = "Valid 10-digit mobile number is required *"
                            return@Button
                        }

                        isSavingProfile = true
                        scope.launch {
                            val finalAddress = editAddress.trim()
                            val finalService = editDefaultService.trim().ifBlank { "Tractor Ploughing" }
                            val finalRate = editDefaultRate.toDoubleOrNull() ?: 1000.0

                            val current = userProfile ?: UserProfile(userId = currentUserId)
                            val updated = current.copy(
                                userId = currentUserId,
                                name = finalName,
                                businessName = finalBusiness,
                                mobile = finalMobile,
                                address = finalAddress,
                                defaultService = finalService,
                                defaultRate = finalRate,
                                isSetupComplete = true
                            )
                            // Update local state immediately
                            localProfileOverride = updated
                            
                            // Update Firebase user profile displayName
                            try {
                                auth.currentUser?.let { user ->
                                    val profileUpdates = userProfileChangeRequest {
                                        displayName = updated.name
                                    }
                                    user.updateProfile(profileUpdates).await()
                                }
                            } catch (e: Exception) {
                                // ignore
                            }
                            repository.saveUserProfile(updated)
                            com.example.ui.components.ToastManager.showSuccess(context, "Profile updated successfully!")
                            isSavingProfile = false
                            showEditProfileDialog = false
                        }
                    },
                    enabled = !isSavingProfile,
                    shape = CircleShape
                ) {
                    if (isSavingProfile) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Save Changes")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { 
                        showEditProfileDialog = false 
                        editProfileError = null
                    },
                    shape = CircleShape
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Logout Confirmation") },
            text = { Text("Are you sure you want to log out of your account?") },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        auth.signOut()
                        onSignOut()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Logout")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLogoutDialog = false },
                    shape = CircleShape
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showEraseDataDialog) {
        val isConfirmed = eraseConfirmationText.trim().equals("DELETE", ignoreCase = true)

        AlertDialog(
            onDismissRequest = {
                if (!isErasingData) {
                    showEraseDataDialog = false
                    eraseConfirmationText = ""
                }
            },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                Text(
                    text = "Erase All Data?",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "This will permanently delete all data",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val items = listOf(
                                "All Customers & Balances",
                                "All Jobs & Work Records",
                                "All Payments & Invoices",
                                "All Diesel & Expense Entries",
                                "Custom Services"
                            )
                            items.forEach { item ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = item,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF2E7D32),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Your User Profile & Login Account will remain saved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF2E7D32),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = "To confirm permanent deletion, type DELETE below:",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    OutlinedTextField(
                        value = eraseConfirmationText,
                        onValueChange = { eraseConfirmationText = it },
                        placeholder = { Text("Type DELETE here") },
                        singleLine = true,
                        enabled = !isErasingData,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("erase_confirmation_input")
                    )

                    if (isErasingData) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = "Erasing data from device and database...",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            isErasingData = true
                            try {
                                repository.eraseAllUserDataExceptProfile(currentUserId)
                                com.example.ui.components.ToastManager.showSuccess(
                                    context,
                                    "All data has been erased successfully! Profile kept safe."
                                )
                                showEraseDataDialog = false
                                eraseConfirmationText = ""
                            } catch (e: Exception) {
                                com.example.ui.components.ToastManager.showError(
                                    context,
                                    "Error erasing data: ${e.localizedMessage}"
                                )
                            } finally {
                                isErasingData = false
                            }
                        }
                    },
                    enabled = isConfirmed && !isErasingData,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_erase_button")
                ) {
                    if (isErasingData) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onError,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Erase All Data")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showEraseDataDialog = false
                        eraseConfirmationText = ""
                    },
                    enabled = !isErasingData,
                    shape = CircleShape
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun ProfileInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    filledCircleIcon: Boolean = false,
    highlightBadge: Boolean = false,
    isDark: Boolean = isSystemInDarkTheme()
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(end = 12.dp)
        ) {
            if (filledCircleIcon) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        if (highlightBadge) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.12f)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        } else {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

@Composable
fun SettingsActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val itemShape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        shape = itemShape,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(itemShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
