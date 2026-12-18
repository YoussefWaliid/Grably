package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.model.AppThemeMode

private val ColorShiftHigh = androidx.compose.ui.graphics.Color(0xFF263646)

private val VeloDarkColorScheme = darkColorScheme(
    primary = VeloMint,
    onPrimary = VeloOnMintDark,
    primaryContainer = VeloMintContainerDark,
    onPrimaryContainer = VeloMint,
    secondary = VeloCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = VeloCyanContainerDark,
    onSecondaryContainer = VeloCyan,
    background = ObsidianBg,
    onBackground = ObsidianOnSurface,
    surface = ObsidianSurface,
    onSurface = ObsidianOnSurface,
    surfaceVariant = ObsidianSurfaceContainer,
    onSurfaceVariant = ObsidianOnSurfaceVariant,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurfaceLow,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ColorShiftHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = VeloError,
    onError = ObsidianBg,
    errorContainer = VeloErrorContainerDark,
    onErrorContainer = VeloError
)

private val VeloLightColorScheme = lightColorScheme(
    primary = VeloMintDark,
    onPrimary = MistSurface,
    primaryContainer = VeloMintContainerLight,
    onPrimaryContainer = VeloOnMintDark,
    secondary = VeloCyanDark,
    onSecondary = MistSurface,
    secondaryContainer = VeloCyanContainerLight,
    onSecondaryContainer = MistOnSurface,
    background = MistBg,
    onBackground = MistOnSurface,
    surface = MistSurface,
    onSurface = MistOnSurface,
    surfaceVariant = MistSurfaceContainer,
    onSurfaceVariant = MistOnSurfaceVariant,
    surfaceContainerLowest = MistSurface,
    surfaceContainerLow = MistSurfaceLow,
    surfaceContainer = MistSurfaceContainer,
    surfaceContainerHigh = MistSurfaceHigh,
    surfaceContainerHighest = MistOutlineVariant,
    outline = MistOutline,
    outlineVariant = MistOutlineVariant,
    error = VeloError,
    onError = MistSurface,
    errorContainer = VeloErrorContainerLight,
    onErrorContainer = VeloError
)

val VeloShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VeloTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> VeloDarkColorScheme
        else -> VeloLightColorScheme
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    MaterialTheme(
        colorScheme = colorScheme,
        typography = buildVeloTypography(isRtl),
        shapes = VeloShapes,
        content = content
    )
}
