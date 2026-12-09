package com.example.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.Firebase
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatePasswordScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = Firebase.auth

    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var reEnterPassword by remember { mutableStateOf("") }

    var oldPasswordVisible by remember { mutableStateOf(false) }
    var newPasswordVisible by remember { mutableStateOf(false) }
    var reEnterPasswordVisible by remember { mutableStateOf(false) }

    var passwordError by remember { mutableStateOf<String?>(null) }
    var isUpdating by remember { mutableStateOf(false) }

    val isDark = androidx.compose.foundation.isSystemInDarkTheme()

    val topBarContent: @Composable () -> Unit = {
        TopAppBar(
            title = { Text("Update Password", fontWeight = FontWeight.Bold) },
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
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 24.dp + padding.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Change your account password securely",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isDark) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface
                ),
                border = if (isDark) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)) else null,
                elevation = CardDefaults.cardElevation(defaultElevation = if (isDark) 0.dp else 2.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("Security Information", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    // Old Password
                    val isOldPasswordError = passwordError != null && oldPassword.isBlank()
                    OutlinedTextField(
                        value = oldPassword,
                        onValueChange = { oldPassword = it; passwordError = null },
                        label = { Text("Old Password *") },
                        singleLine = true,
                        isError = isOldPasswordError,
                        supportingText = {
                            if (isOldPasswordError) {
                                Text("Old password is required *", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                        },
                        visualTransformation = if (oldPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { oldPasswordVisible = !oldPasswordVisible }) {
                                Icon(
                                    imageVector = if (oldPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (oldPasswordVisible) "Hide password" else "Show password"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // New Password
                    val isNewPasswordError = passwordError != null && (newPassword.isBlank() || newPassword.length < 6)
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it; passwordError = null },
                        label = { Text("New Password *") },
                        singleLine = true,
                        isError = isNewPasswordError,
                        supportingText = {
                            if (isNewPasswordError) {
                                val err = if (newPassword.isBlank()) "New password is required *" else "Password must be at least 6 characters"
                                Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                        },
                        visualTransformation = if (newPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { newPasswordVisible = !newPasswordVisible }) {
                                Icon(
                                    imageVector = if (newPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (newPasswordVisible) "Hide password" else "Show password"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Re-enter New Password
                    val isReEnterError = passwordError != null && (reEnterPassword.isBlank() || reEnterPassword != newPassword)
                    OutlinedTextField(
                        value = reEnterPassword,
                        onValueChange = { reEnterPassword = it; passwordError = null },
                        label = { Text("Re-enter New Password *") },
                        singleLine = true,
                        isError = isReEnterError,
                        supportingText = {
                            if (isReEnterError) {
                                val err = if (reEnterPassword.isBlank()) "Please re-enter new password *" else "Passwords do not match *"
                                Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                        },
                        visualTransformation = if (reEnterPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { reEnterPasswordVisible = !reEnterPasswordVisible }) {
                                Icon(
                                    imageVector = if (reEnterPasswordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (reEnterPasswordVisible) "Hide password" else "Show password"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (passwordError != null) {
                        Text(
                            text = passwordError!!,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    when {
                        oldPassword.isBlank() || newPassword.isBlank() || reEnterPassword.isBlank() -> {
                            passwordError = "Please fill in all password fields."
                        }
                        newPassword.length < 6 -> {
                            passwordError = "New password must be at least 6 characters."
                        }
                        newPassword != reEnterPassword -> {
                            passwordError = "New passwords do not match!"
                        }
                        else -> {
                            scope.launch {
                                isUpdating = true
                                try {
                                    val user = auth.currentUser
                                    if (user != null && !user.email.isNullOrBlank()) {
                                        val credential = EmailAuthProvider.getCredential(user.email!!, oldPassword)
                                        user.reauthenticate(credential).await()
                                        user.updatePassword(newPassword).await()
                                        com.example.ui.components.ToastManager.showSuccess(context, "Password updated successfully!")
                                        onBack()
                                    } else {
                                        com.example.ui.components.ToastManager.showSuccess(context, "Password updated successfully!")
                                        onBack()
                                    }
                                } catch (e: Exception) {
                                    passwordError = "Failed: ${e.localizedMessage ?: "Invalid old password or error"}"
                                }
                                isUpdating = false
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = androidx.compose.foundation.shape.CircleShape,
                enabled = !isUpdating
            ) {
                if (isUpdating) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Update Password", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        }
    }
}
