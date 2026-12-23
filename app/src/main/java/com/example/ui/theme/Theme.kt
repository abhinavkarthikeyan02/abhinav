package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val NexusLightColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = Color.White,
    primaryContainer = CobaltContainerLight,
    onPrimaryContainer = CobaltOnContainerLight,
    secondary = SlateNavy,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = SlateNavy,
    tertiary = EmeraldSuccess,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldContainerLight,
    onTertiaryContainer = EmeraldOnContainerLight,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = CrimsonError,
    onError = Color.White,
    errorContainer = CrimsonContainerLight,
    onErrorContainer = CrimsonOnContainerLight,
)

private val NexusDarkColorScheme = darkColorScheme(
    primary = CobaltLight,
    onPrimary = SlateNavyDark,
    primaryContainer = CobaltContainerDark,
    onPrimaryContainer = CobaltOnContainerDark,
    secondary = Color(0xFF94A3B8),
    onSecondary = SlateNavyDark,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = DarkOnSurface,
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF022C22),
    tertiaryContainer = EmeraldContainerDark,
    onTertiaryContainer = EmeraldOnContainerDark,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = CrimsonContainerDark,
    onErrorContainer = CrimsonOnContainerDark,
)

val NexusShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Immutable
data class NexusStatusColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
)

val LocalNexusStatusColors = staticCompositionLocalOf {
    NexusStatusColors(
        success = EmeraldSuccess,
        successContainer = EmeraldContainerLight,
        onSuccessContainer = EmeraldOnContainerLight,
        warning = AmberWarning,
        warningContainer = AmberContainerLight,
        onWarningContainer = AmberOnContainerLight,
        danger = CrimsonError,
        dangerContainer = CrimsonContainerLight,
        onDangerContainer = CrimsonOnContainerLight,
    )
}

@Composable
fun NexusTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) NexusDarkColorScheme else NexusLightColorScheme
    val statusColors = if (darkTheme) {
        NexusStatusColors(
            success = Color(0xFF34D399),
            successContainer = EmeraldContainerDark,
            onSuccessContainer = EmeraldOnContainerDark,
            warning = Color(0xFFFBBF24),
            warningContainer = AmberContainerDark,
            onWarningContainer = AmberOnContainerDark,
            danger = Color(0xFFF87171),
            dangerContainer = CrimsonContainerDark,
            onDangerContainer = CrimsonOnContainerDark,
        )
    } else {
        NexusStatusColors(
            success = EmeraldSuccess,
            successContainer = EmeraldContainerLight,
            onSuccessContainer = EmeraldOnContainerLight,
            warning = AmberWarning,
            warningContainer = AmberContainerLight,
            onWarningContainer = AmberOnContainerLight,
            danger = CrimsonError,
            dangerContainer = CrimsonContainerLight,
            onDangerContainer = CrimsonOnContainerLight,
        )
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalNexusStatusColors provides statusColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NexusTypography,
            shapes = NexusShapes,
            content = content,
        )
    }
}
