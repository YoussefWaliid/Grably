package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.model.AppBackgroundMode
import com.example.data.model.AppThemeMode

@Immutable
data class VeloAppearance(
    val backgroundMode: AppBackgroundMode = AppBackgroundMode.AURORA,
    val accent: VeloAccentPalette = VeloAccentPalettes[0],
    val isDark: Boolean = true,
    val glassSurface: Color = AuroraGlass,
    val glassSurfaceStrong: Color = AuroraGlassStrong,
    val glassBorder: Color = AuroraBorder,
    val bottomBarColor: Color = AuroraBottomBar
) {
    val accentGradient: Brush
        get() = Brush.linearGradient(listOf(accent.primary, accent.gradientEnd))
}

val LocalVeloAppearance = staticCompositionLocalOf { VeloAppearance() }

val VeloShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun VeloTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    backgroundMode: AppBackgroundMode = AppBackgroundMode.AURORA,
    accentColorId: Int = 0,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = backgroundMode != AppBackgroundMode.LIGHT
    val accent = VeloAccentPalettes.getOrElse(accentColorId) { VeloAccentPalettes[0] }
    val context = LocalContext.current

    val appearance = when (backgroundMode) {
        AppBackgroundMode.AURORA -> VeloAppearance(
            backgroundMode = AppBackgroundMode.AURORA,
            accent = accent,
            isDark = true,
            glassSurface = AuroraGlass,
            glassSurfaceStrong = AuroraGlassStrong,
            glassBorder = AuroraBorder,
            bottomBarColor = AuroraBottomBar
        )
        AppBackgroundMode.PURE_BLACK -> VeloAppearance(
            backgroundMode = AppBackgroundMode.PURE_BLACK,
            accent = accent,
            isDark = true,
            glassSurface = PureBlackSurface,
            glassSurfaceStrong = PureBlackSurfaceHigh,
            glassBorder = PureBlackBorder,
            bottomBarColor = Color(0xFF000000)
        )
        AppBackgroundMode.LIGHT -> VeloAppearance(
            backgroundMode = AppBackgroundMode.LIGHT,
            accent = accent,
            isDark = false,
            glassSurface = StudioLightSurface,
            glassSurfaceStrong = StudioLightSurfaceHigh,
            glassBorder = StudioLightBorder,
            bottomBarColor = Color(0xFFF8FAFC)
        )
    }

    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> darkColorScheme(
            primary = accent.primary,
            onPrimary = accent.onPrimary,
            primaryContainer = accent.containerDark,
            onPrimaryContainer = accent.primary,
            secondary = VeloEmerald,
            onSecondary = Color.White,
            secondaryContainer = appearance.glassSurfaceStrong,
            onSecondaryContainer = Color(0xFFF8FAFC),
            tertiary = VeloAmber,
            background = if (backgroundMode == AppBackgroundMode.PURE_BLACK) PureBlackBg else AuroraBg,
            onBackground = Color(0xFFF8FAFC),
            surface = if (backgroundMode == AppBackgroundMode.PURE_BLACK) PureBlackSurface else Color(0xFF141B2D),
            onSurface = Color(0xFFF8FAFC),
            surfaceVariant = appearance.glassSurface,
            onSurfaceVariant = Color(0xFFB3BDD0),
            surfaceContainerLowest = if (backgroundMode == AppBackgroundMode.PURE_BLACK) PureBlackBg else Color(0xFF080C18),
            surfaceContainerLow = if (backgroundMode == AppBackgroundMode.PURE_BLACK) Color(0xFF121215) else Color(0xFF161D31),
            surfaceContainer = if (backgroundMode == AppBackgroundMode.PURE_BLACK) PureBlackSurface else Color(0xFF1C2338),
            surfaceContainerHigh = if (backgroundMode == AppBackgroundMode.PURE_BLACK) PureBlackSurfaceHigh else Color(0xFF252D46),
            surfaceContainerHighest = if (backgroundMode == AppBackgroundMode.PURE_BLACK) Color(0xFF2D2D33) else Color(0xFF303956),
            outline = Color(0xFF475569),
            outlineVariant = appearance.glassBorder,
            error = VeloError,
            onError = Color.White,
            errorContainer = VeloErrorContainerDark,
            onErrorContainer = VeloError
        )
        else -> lightColorScheme(
            primary = accent.primary,
            onPrimary = accent.onPrimary,
            primaryContainer = accent.containerLight,
            onPrimaryContainer = accent.primary,
            secondary = VeloEmerald,
            onSecondary = Color.White,
            secondaryContainer = StudioLightSurfaceHigh,
            onSecondaryContainer = StudioLightOnSurface,
            tertiary = VeloAmber,
            background = StudioLightBg,
            onBackground = StudioLightOnSurface,
            surface = StudioLightSurface,
            onSurface = StudioLightOnSurface,
            surfaceVariant = StudioLightSurfaceLow,
            onSurfaceVariant = StudioLightOnSurfaceVariant,
            surfaceContainerLowest = StudioLightSurface,
            surfaceContainerLow = StudioLightSurfaceLow,
            surfaceContainer = StudioLightSurface,
            surfaceContainerHigh = StudioLightSurfaceHigh,
            surfaceContainerHighest = Color(0xFFD1D9E6),
            outline = Color(0xFF94A3B8),
            outlineVariant = StudioLightBorder,
            error = VeloError,
            onError = Color.White,
            errorContainer = VeloErrorContainerLight,
            onErrorContainer = VeloError
        )
    }

    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    CompositionLocalProvider(LocalVeloAppearance provides appearance) {
        MaterialTheme(
            colorScheme = baseScheme,
            typography = buildVeloTypography(isRtl),
            shapes = VeloShapes,
            content = content
        )
    }
}
