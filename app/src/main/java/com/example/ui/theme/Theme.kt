package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode {
    SYSTEM, DARK, LIGHT, AMOLED
}

@Immutable
data class NexoraExtendedColors(
    val isDark: Boolean,
    val headerContainer: Color,
    val outgoingBubble: Color,
    val incomingBubble: Color,
    val outgoingText: Color,
    val incomingText: Color,
    val heroGradient: Brush,
    val accentGradient: Brush,
    val onlineDot: Color,
    val warning: Color,
    val danger: Color,
    val violetAccent: Color,
    val cyanAccent: Color,
    val cardBorder: Color,
    val scrimOverlay: Color
)

val LocalNexoraColors = staticCompositionLocalOf {
    NexoraExtendedColors(
        isDark = true,
        headerContainer = NexoraEmeraldHeader,
        outgoingBubble = NexoraEmeraldDeep,
        incomingBubble = NexoraSurfaceElevated,
        outgoingText = NexoraDarkTextPrimary,
        incomingText = NexoraDarkTextPrimary,
        heroGradient = Brush.linearGradient(listOf(NexoraViolet, NexoraCyan, NexoraEmeraldNeon)),
        accentGradient = Brush.horizontalGradient(listOf(NexoraEmeraldPrimary, NexoraEmeraldNeon)),
        onlineDot = NexoraSuccess,
        warning = NexoraWarning,
        danger = NexoraDanger,
        violetAccent = NexoraViolet,
        cyanAccent = NexoraCyan,
        cardBorder = NexoraOutlineDark,
        scrimOverlay = Color(0xAA050A14)
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = NexoraEmeraldPrimary,
    onPrimary = Color(0xFF042213),
    primaryContainer = NexoraEmeraldDeep,
    onPrimaryContainer = NexoraEmeraldSoft,
    secondary = NexoraCyan,
    onSecondary = Color(0xFF03202B),
    tertiary = NexoraViolet,
    onTertiary = Color.White,
    background = NexoraDeepNavy,
    onBackground = NexoraDarkTextPrimary,
    surface = NexoraSurfaceDark,
    onSurface = NexoraDarkTextPrimary,
    surfaceVariant = NexoraSurfaceElevated,
    onSurfaceVariant = NexoraDarkTextSecondary,
    outline = NexoraOutlineDark,
    error = NexoraDanger,
    onError = Color.White
)

private val AmoledColorScheme = DarkColorScheme.copy(
    background = NexoraAmoledBg,
    surface = NexoraAmoledSurface,
    surfaceVariant = Color(0xFF111927)
)

private val LightColorScheme = lightColorScheme(
    primary = NexoraEmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = NexoraEmeraldSoft,
    onPrimaryContainer = NexoraEmeraldHeader,
    secondary = Color(0xFF007EA7),
    onSecondary = Color.White,
    tertiary = NexoraViolet,
    onTertiary = Color.White,
    background = NexoraLightBg,
    onBackground = NexoraLightTextPrimary,
    surface = NexoraLightSurface,
    onSurface = NexoraLightTextPrimary,
    surfaceVariant = NexoraLightSurfaceVariant,
    onSurfaceVariant = NexoraLightTextSecondary,
    outline = NexoraOutlineLight,
    error = NexoraDanger,
    onError = Color.White
)

private val NexoraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NexoraTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.LIGHT -> false
    }

    val colorScheme = when (themeMode) {
        ThemeMode.AMOLED -> AmoledColorScheme
        ThemeMode.DARK -> DarkColorScheme
        ThemeMode.LIGHT -> LightColorScheme
        ThemeMode.SYSTEM -> if (systemDark) DarkColorScheme else LightColorScheme
    }

    val extended = if (useDark) {
        NexoraExtendedColors(
            isDark = true,
            headerContainer = NexoraEmeraldHeader,
            outgoingBubble = Color(0xFF124E32),
            incomingBubble = if (themeMode == ThemeMode.AMOLED) Color(0xFF121A28) else NexoraSurfaceElevated,
            outgoingText = NexoraDarkTextPrimary,
            incomingText = NexoraDarkTextPrimary,
            heroGradient = Brush.linearGradient(listOf(NexoraViolet, NexoraCyan, NexoraEmeraldNeon)),
            accentGradient = Brush.horizontalGradient(listOf(NexoraEmeraldPrimary, NexoraEmeraldNeon)),
            onlineDot = NexoraSuccess,
            warning = NexoraWarning,
            danger = NexoraDanger,
            violetAccent = NexoraViolet,
            cyanAccent = NexoraCyan,
            cardBorder = NexoraOutlineDark,
            scrimOverlay = Color(0xBB050A14)
        )
    } else {
        NexoraExtendedColors(
            isDark = false,
            headerContainer = NexoraEmeraldHeader,
            outgoingBubble = Color(0xFFD1F7DF),
            incomingBubble = NexoraLightSurface,
            outgoingText = NexoraLightTextPrimary,
            incomingText = NexoraLightTextPrimary,
            heroGradient = Brush.linearGradient(listOf(NexoraViolet, NexoraCyan, NexoraEmeraldPrimary)),
            accentGradient = Brush.horizontalGradient(listOf(NexoraEmeraldHeader, NexoraEmeraldPrimary)),
            onlineDot = NexoraEmeraldPrimary,
            warning = NexoraWarning,
            danger = NexoraDanger,
            violetAccent = NexoraViolet,
            cyanAccent = Color(0xFF0088CC),
            cardBorder = NexoraOutlineLight,
            scrimOverlay = Color(0x880A1220)
        )
    }

    CompositionLocalProvider(LocalNexoraColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NexoraTypography,
            shapes = NexoraShapes,
            content = content
        )
    }
}
