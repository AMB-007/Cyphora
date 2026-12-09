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
    primary = CyberTealLight,
    onPrimary = CyberOnTealLight,
    primaryContainer = CyberTealContainerLight,
    onPrimaryContainer = CyberOnTealContainerLight,
    secondary = CyberBlueLight,
    onSecondary = CyberOnBlueLight,
    secondaryContainer = CyberBlueContainerLight,
    onSecondaryContainer = CyberOnBlueContainerLight,
    tertiary = CyberIndigoLight,
    onTertiary = CyberOnIndigoLight,
    tertiaryContainer = CyberIndigoContainerLight,
    onTertiaryContainer = CyberOnIndigoContainerLight,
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
    primary = CyberMintDark,
    onPrimary = CyberOnMintDark,
    primaryContainer = CyberMintContainerDark,
    onPrimaryContainer = CyberOnMintContainerDark,
    secondary = CyberSkyDark,
    onSecondary = CyberOnSkyDark,
    secondaryContainer = CyberSkyContainerDark,
    onSecondaryContainer = CyberOnSkyContainerDark,
    tertiary = CyberIndigoDark,
    onTertiary = CyberOnIndigoDark,
    tertiaryContainer = CyberIndigoContainerDark,
    onTertiaryContainer = CyberOnIndigoContainerDark,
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
