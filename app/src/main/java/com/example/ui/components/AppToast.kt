package com.example.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class ToastType {
    SUCCESS,
    ERROR,
    INFO,
    OFFLINE
}

data class ToastMessage(
    val message: String,
    val type: ToastType = ToastType.INFO,
    val durationMs: Long = 3500L
)

object ToastManager {
    private val _toastEvents = MutableSharedFlow<ToastMessage>(extraBufferCapacity = 10)
    val toastEvents = _toastEvents.asSharedFlow()

    fun showSuccess(context: Context? = null, message: String) {
        _toastEvents.tryEmit(ToastMessage(message, ToastType.SUCCESS))
    }

    fun showError(context: Context? = null, message: String) {
        _toastEvents.tryEmit(ToastMessage(message, ToastType.ERROR, durationMs = 3500L))
    }

    fun showInfo(context: Context? = null, message: String) {
        _toastEvents.tryEmit(ToastMessage(message, ToastType.INFO))
    }

    fun showOffline(context: Context? = null, message: String = "No internet data pack! Please recharge or connect to internet.") {
        _toastEvents.tryEmit(ToastMessage(message, ToastType.OFFLINE, durationMs = 3500L))
    }
}

@Composable
fun InAppToastHost(modifier: Modifier = Modifier) {
    var currentToast by remember { mutableStateOf<ToastMessage?>(null) }

    LaunchedEffect(Unit) {
        ToastManager.toastEvents.collect { toast ->
            currentToast = toast
            delay(toast.durationMs)
            if (currentToast == toast) {
                currentToast = null
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 84.dp, start = 20.dp, end = 20.dp)
            .zIndex(10000f),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = currentToast != null,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
        ) {
            currentToast?.let { toast ->
                val isDark = androidx.compose.foundation.isSystemInDarkTheme()
                val surfaceColor = if (isDark) Color(0xFF2B2D31) else Color(0xFF1F2937)
                val borderColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.10f)

                Surface(
                    shape = CircleShape,
                    color = surfaceColor,
                    shadowElevation = 6.dp,
                    border = BorderStroke(0.8.dp, borderColor),
                    modifier = Modifier.widthIn(max = 400.dp)
                ) {
                    Text(
                        text = toast.message,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp)
                    )
                }
            }
        }
    }
}
