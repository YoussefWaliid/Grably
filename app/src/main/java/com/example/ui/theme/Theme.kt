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

private val VeloDarkColorScheme = darkColorScheme(
    primary = VeloCoral,
    onPrimary = VeloOnCoral,
    primaryContainer = VeloCoralContainerDark,
    onPrimaryContainer = VeloCoral,
    secondary = VeloEmerald,
    onSecondary = CarbonBg,
    secondaryContainer = CarbonSurfaceHigh,
    onSecondaryContainer = CarbonOnSurface,
    tertiary = VeloAmber,
    background = CarbonBg,
    onBackground = CarbonOnSurface,
    surface = CarbonSurface,
    onSurface = CarbonOnSurface,
    surfaceVariant = CarbonSurfaceContainer,
    onSurfaceVariant = CarbonOnSurfaceVariant,
    surfaceContainerLowest = CarbonBg,
    surfaceContainerLow = CarbonSurfaceLow,
    surfaceContainer = CarbonSurfaceContainer,
    surfaceContainerHigh = CarbonSurfaceHigh,
    surfaceContainerHighest = CarbonSurfaceHighest,
    outline = CarbonOutline,
    outlineVariant = CarbonOutlineVariant,
    error = VeloError,
    onError = VeloOnCoral,
    errorContainer = VeloErrorContainerDark,
    onErrorContainer = VeloError
)

private val VeloLightColorScheme = lightColorScheme(
    primary = VeloCoralDeep,
    onPrimary = VeloOnCoral,
    primaryContainer = VeloCoralContainerLight,
    onPrimaryContainer = VeloOnCoralContainerLight,
    secondary = VeloEmeraldDark,
    onSecondary = VeloOnCoral,
    secondaryContainer = PaperSurfaceHigh,
    onSecondaryContainer = PaperOnSurface,
    tertiary = VeloAmber,
    background = PaperBg,
    onBackground = PaperOnSurface,
    surface = PaperSurface,
    onSurface = PaperOnSurface,
    surfaceVariant = PaperSurfaceLow,
    onSurfaceVariant = PaperOnSurfaceVariant,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = PaperSurfaceLow,
    surfaceContainer = PaperSurfaceContainer,
    surfaceContainerHigh = PaperSurfaceHigh,
    surfaceContainerHighest = PaperSurfaceHighest,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
    error = VeloError,
    onError = VeloOnCoral,
    errorContainer = VeloErrorContainerLight,
    onErrorContainer = VeloError
)

val VeloShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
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
