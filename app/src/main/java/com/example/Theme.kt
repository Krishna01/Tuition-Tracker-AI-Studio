package com.example

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

private val TealLightScheme = lightColorScheme(
    primary = Color(0xFF00796B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB2DFDB),
    onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A6360),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8E2),
    onSecondaryContainer = Color(0xFF05201D),
    tertiary = Color(0xFF6B5778),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF2DAFF),
    onTertiaryContainer = Color(0xFF251431),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFAFDFB),
    onBackground = Color(0xFF191C1B),
    surface = Color(0xFFFAFDFB),
    onSurface = Color(0xFF191C1B),
    surfaceVariant = Color(0xFFDAE5E1),
    onSurfaceVariant = Color(0xFF3F4947),
    outline = Color(0xFF6F7977),
    outlineVariant = Color(0xFFBEC9C6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF5F2),
    surfaceContainer = Color(0xFFE9EFEC),
    surfaceContainerHigh = Color(0xFFE3E9E6),
    surfaceContainerHighest = Color(0xFFDDE4E1)
)

private val TealDarkScheme = darkColorScheme(
    primary = Color(0xFF80CBC4),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005048),
    onPrimaryContainer = Color(0xFFB2DFDB),
    secondary = Color(0xFFB1CCC7),
    onSecondary = Color(0xFF1C3532),
    secondaryContainer = Color(0xFF334B48),
    onSecondaryContainer = Color(0xFFCCE8E2),
    tertiary = Color(0xFFD7BEE4),
    onTertiary = Color(0xFF3B2948),
    tertiaryContainer = Color(0xFF533F5F),
    onTertiaryContainer = Color(0xFFF2DAFF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1513),
    onBackground = Color(0xFFDDE4E1),
    surface = Color(0xFF0E1513),
    onSurface = Color(0xFFDDE4E1),
    surfaceVariant = Color(0xFF3F4947),
    onSurfaceVariant = Color(0xFFBEC9C6),
    outline = Color(0xFF899390),
    outlineVariant = Color(0xFF3F4947),
    surfaceContainerLowest = Color(0xFF090F0E),
    surfaceContainerLow = Color(0xFF161E1C),
    surfaceContainer = Color(0xFF1A2220),
    surfaceContainerHigh = Color(0xFF252D2B),
    surfaceContainerHighest = Color(0xFF2F3836)
)

@Immutable
data class SemanticColors(
    val goldContainer: Color,
    val onGoldContainer: Color,
    val success: Color,
    val onSuccess: Color
)

private val LightSemanticColors = SemanticColors(
    goldContainer = Color(0xFFFFE9B3),
    onGoldContainer = Color(0xFF3B2800),
    success = Color(0xFF2E7D32),
    onSuccess = Color(0xFFFFFFFF)
)

private val DarkSemanticColors = SemanticColors(
    goldContainer = Color(0xFF4D3800),
    onGoldContainer = Color(0xFFFFE49A),
    success = Color(0xFF66BB6A),
    onSuccess = Color(0xFF052100)
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

@Composable
fun TuitionTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) TealDarkScheme else TealLightScheme
    val semantics = if (darkTheme) DarkSemanticColors else LightSemanticColors
    CompositionLocalProvider(LocalSemanticColors provides semantics) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

val GoldContainer: Color
    @Composable get() = LocalSemanticColors.current.goldContainer

val OnGoldContainer: Color
    @Composable get() = LocalSemanticColors.current.onGoldContainer

val SuccessColor: Color
    @Composable get() = LocalSemanticColors.current.success

val OnSuccessColor: Color
    @Composable get() = LocalSemanticColors.current.onSuccess
