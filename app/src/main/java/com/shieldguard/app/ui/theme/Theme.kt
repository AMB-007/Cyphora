package com.shieldguard.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = AuroraIndigoLight,
    onPrimary = AuroraOnIndigoLight,
    primaryContainer = AuroraIndigoContainerLight,
    onPrimaryContainer = AuroraOnIndigoContainerLight,
    secondary = AuroraCyanLight,
    onSecondary = AuroraOnCyanLight,
    secondaryContainer = AuroraCyanContainerLight,
    onSecondaryContainer = AuroraOnCyanContainerLight,
    tertiary = AuroraEmeraldLight,
    onTertiary = AuroraOnEmeraldLight,
    tertiaryContainer = AuroraEmeraldContainerLight,
    onTertiaryContainer = AuroraOnEmeraldContainerLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    background = BackgroundLight,
    surface = SurfaceLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceVariant = SurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    onSurface = OnSurfaceLight,
    onSurfaceVariant = OnSurfaceVariantLight,
)

private val DarkColors = darkColorScheme(
    primary = AuroraIndigoDark,
    onPrimary = AuroraOnIndigoDark,
    primaryContainer = AuroraIndigoContainerDark,
    onPrimaryContainer = AuroraOnIndigoContainerDark,
    secondary = AuroraCyanDark,
    onSecondary = AuroraOnCyanDark,
    secondaryContainer = AuroraCyanContainerDark,
    onSecondaryContainer = AuroraOnCyanContainerDark,
    tertiary = AuroraEmeraldDark,
    onTertiary = AuroraOnEmeraldDark,
    tertiaryContainer = AuroraEmeraldContainerDark,
    onTertiaryContainer = AuroraOnEmeraldContainerDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    background = BackgroundDark,
    surface = SurfaceDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceVariant = SurfaceVariantDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    onSurface = OnSurfaceDark,
    onSurfaceVariant = OnSurfaceVariantDark,
)

@Composable
fun CyphoraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = CyphoraTypography,
        content = content,
    )
}
