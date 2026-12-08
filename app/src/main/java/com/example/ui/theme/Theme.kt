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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class AppThemeMode {
    LIGHT,
    DARK,
    SYSTEM
}

@Immutable
data class ZenithExtendedColors(
    val glassSurface: Color,
    val glassBorder: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val isCalmMode: Boolean,
    val isDark: Boolean
)

val LocalZenithColors = staticCompositionLocalOf {
    ZenithExtendedColors(
        glassSurface = ZenithLightSurfaceGlass,
        glassBorder = ZenithLightOutlineSubtle,
        success = ZenithSuccess,
        successContainer = ZenithSuccessContainer,
        warning = ZenithWarning,
        warningContainer = ZenithWarningContainer,
        isCalmMode = false,
        isDark = false
    )
}

private val EditorialLightScheme = lightColorScheme(
    primary = ZenithLightPrimary,
    onPrimary = Color.White,
    primaryContainer = ZenithLightPrimaryContainer,
    onPrimaryContainer = ZenithLightOnPrimaryContainer,
    secondary = ZenithLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = ZenithLightSecondaryContainer,
    onSecondaryContainer = ZenithLightOnPrimaryContainer,
    tertiary = ZenithLightTertiary,
    onTertiary = Color.White,
    background = ZenithLightBackground,
    onBackground = ZenithLightInk,
    surface = ZenithLightSurface,
    onSurface = ZenithLightInk,
    surfaceVariant = ZenithLightSurfaceVariant,
    onSurfaceVariant = ZenithLightInkMuted,
    outline = ZenithLightOutline,
    outlineVariant = ZenithLightOutlineSubtle,
    error = ZenithDanger,
    onError = Color.White,
    errorContainer = ZenithDangerContainer,
    onErrorContainer = Color(0xFF7F1D1D)
)

private val MidnightDarkScheme = darkColorScheme(
    primary = ZenithDarkPrimary,
    onPrimary = Color(0xFF100C3A),
    primaryContainer = ZenithDarkPrimaryContainer,
    onPrimaryContainer = ZenithDarkOnPrimaryContainer,
    secondary = ZenithDarkSecondary,
    onSecondary = Color(0xFF161342),
    secondaryContainer = ZenithDarkSecondaryContainer,
    onSecondaryContainer = ZenithDarkOnPrimaryContainer,
    tertiary = ZenithDarkTertiary,
    onTertiary = Color(0xFF0A1F4A),
    background = ZenithDarkBackground,
    onBackground = ZenithDarkInk,
    surface = ZenithDarkSurface,
    onSurface = ZenithDarkInk,
    surfaceVariant = ZenithDarkSurfaceVariant,
    onSurfaceVariant = ZenithDarkInkMuted,
    outline = ZenithDarkOutline,
    outlineVariant = ZenithDarkOutlineSubtle,
    error = Color(0xFFFF6B6E),
    onError = Color(0xFF3E060A),
    errorContainer = Color(0xFF4D1A1D),
    onErrorContainer = Color(0xFFFFDADA)
)

private val CalmLightScheme = lightColorScheme(
    primary = CalmLightPrimary,
    onPrimary = Color.White,
    primaryContainer = CalmLightPrimaryContainer,
    onPrimaryContainer = CalmLightOnPrimaryContainer,
    secondary = CalmLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = CalmLightSurfaceVariant,
    onSecondaryContainer = CalmLightInk,
    tertiary = CalmLightSecondary,
    onTertiary = Color.White,
    background = CalmLightBackground,
    onBackground = CalmLightInk,
    surface = CalmLightSurface,
    onSurface = CalmLightInk,
    surfaceVariant = CalmLightSurfaceVariant,
    onSurfaceVariant = CalmLightInkMuted,
    outline = CalmLightOutline,
    outlineVariant = CalmLightSurfaceVariant,
    error = Color(0xFF945252),
    onError = Color.White,
    errorContainer = Color(0xFFEDE2E2),
    onErrorContainer = Color(0xFF472525)
)

private val CalmDarkScheme = darkColorScheme(
    primary = CalmDarkPrimary,
    onPrimary = Color(0xFF1A1C1F),
    primaryContainer = CalmDarkPrimaryContainer,
    onPrimaryContainer = CalmDarkOnPrimaryContainer,
    secondary = CalmDarkSecondary,
    onSecondary = Color(0xFF1A1C1F),
    secondaryContainer = CalmDarkSurfaceVariant,
    onSecondaryContainer = CalmDarkInk,
    tertiary = CalmDarkSecondary,
    onTertiary = Color(0xFF1A1C1F),
    background = CalmDarkBackground,
    onBackground = CalmDarkInk,
    surface = CalmDarkSurface,
    onSurface = CalmDarkInk,
    surfaceVariant = CalmDarkSurfaceVariant,
    onSurfaceVariant = CalmDarkInkMuted,
    outline = CalmDarkOutline,
    outlineVariant = CalmDarkSurfaceVariant,
    error = Color(0xFFC28E8E),
    onError = Color(0xFF2B1717),
    errorContainer = Color(0xFF382626),
    onErrorContainer = Color(0xFFEAD7D7)
)

val ZenithShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun ZenithTheme(
    themeMode: AppThemeMode = AppThemeMode.LIGHT,
    calmMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        AppThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = when {
        calmMode && useDark -> CalmDarkScheme
        calmMode && !useDark -> CalmLightScheme
        useDark -> MidnightDarkScheme
        else -> EditorialLightScheme
    }

    val extended = ZenithExtendedColors(
        glassSurface = when {
            calmMode && useDark -> Color(0xEB1E1F1E)
            calmMode && !useDark -> Color(0xF0FAF9F6)
            useDark -> ZenithDarkSurfaceGlass
            else -> ZenithLightSurfaceGlass
        },
        glassBorder = when {
            calmMode && useDark -> CalmDarkOutline
            calmMode && !useDark -> CalmLightOutline
            useDark -> ZenithDarkOutlineSubtle
            else -> ZenithLightOutlineSubtle
        },
        success = if (calmMode) CalmLightPrimary else ZenithSuccess,
        successContainer = if (calmMode) colorScheme.surfaceVariant else if (useDark) Color(0xFF133326) else ZenithSuccessContainer,
        warning = if (calmMode) CalmLightSecondary else ZenithWarning,
        warningContainer = if (calmMode) colorScheme.surfaceVariant else if (useDark) Color(0xFF3A2910) else ZenithWarningContainer,
        isCalmMode = calmMode,
        isDark = useDark
    )

    CompositionLocalProvider(LocalZenithColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ZenithShapes,
            content = content
        )
    }
}
