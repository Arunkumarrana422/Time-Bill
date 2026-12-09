package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme =
    darkColorScheme(
        primary = PrimaryContainerGreen,
        onPrimary = OnPrimaryContainerGreen,
        primaryContainer = PrimaryGreen,
        onPrimaryContainer = OnPrimaryGreen,
        secondary = SecondaryAmber,
        onSecondary = OnSecondaryAmber,
        surface = SurfaceDark,
        onSurface = OnSurfaceDark,
        background = BackgroundDark
    )

private val LightColorScheme =
    lightColorScheme(
        primary = PrimaryGreen,
        onPrimary = OnPrimaryGreen,
        primaryContainer = PrimaryContainerGreen,
        onPrimaryContainer = OnPrimaryContainerGreen,
        secondary = SecondaryAmber,
        onSecondary = OnSecondaryAmber,
        surface = SurfaceLight,
        onSurface = OnSurfaceLight,
        background = BackgroundLight
    )

@Composable
fun TimeBillTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme =
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val context = LocalContext.current
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            darkTheme -> DarkColorScheme
            else -> LightColorScheme
        }

    val currentDensity = androidx.compose.ui.platform.LocalDensity.current
    val balancedDensity = androidx.compose.runtime.remember(currentDensity) {
        androidx.compose.ui.unit.Density(
            density = currentDensity.density * 0.90f,
            fontScale = (currentDensity.fontScale * 0.92f).coerceIn(0.85f, 1.0f)
        )
    }

    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides balancedDensity
    ) {
        MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
    }
}

