package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.AppThemeMode

private val NetNotDarkScheme = darkColorScheme(
    primary = NetNotOrange,
    onPrimary = Color(0xFF090A0C),
    primaryContainer = NetNotOrangeMuted,
    onPrimaryContainer = Color(0xFFFFD8C2),
    secondary = PhosphorGreen,
    onSecondary = Color(0xFF002112),
    secondaryContainer = PhosphorGreenMuted,
    onSecondaryContainer = Color(0xFFA6F7CE),
    tertiary = AmberSignal,
    onTertiary = Color.Black,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnBackground,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineSubtle,
    error = DangerCrimson,
    onError = Color.White
)

private val NetNotLightScheme = lightColorScheme(
    primary = NetNotOrange,
    onPrimary = Color.White,
    primaryContainer = NetNotOrangeLightContainer,
    onPrimaryContainer = Color(0xFF4D1A00),
    secondary = Color(0xFF0E8F52),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6F7E5),
    onSecondaryContainer = Color(0xFF002112),
    tertiary = Color(0xFFB36B00),
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnBackground,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineSubtle,
    error = DangerCrimson,
    onError = Color.White
)

val NetNotShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun NetNotTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    MaterialTheme(
        colorScheme = if (isDark) NetNotDarkScheme else NetNotLightScheme,
        typography = NetNotTypography,
        shapes = NetNotShapes,
        content = content
    )
}
