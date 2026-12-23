package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// 9 Gradient Accent Palettes matching the Appearance & theme picker
data class VeloAccentPalette(
    val id: Int,
    val primary: Color,
    val gradientEnd: Color,
    val containerDark: Color,
    val containerLight: Color,
    val onPrimary: Color = Color.White
)

val VeloAccentPalettes = listOf(
    // 0: Electric Blue -> Indigo (default Aurora signature)
    VeloAccentPalette(
        id = 0,
        primary = Color(0xFF3B82F6),
        gradientEnd = Color(0xFF6366F1),
        containerDark = Color(0xFF172544),
        containerLight = Color(0xFFDBEAFE)
    ),
    // 1: Magenta -> Violet
    VeloAccentPalette(
        id = 1,
        primary = Color(0xFFEC4899),
        gradientEnd = Color(0xFF8B5CF6),
        containerDark = Color(0xFF33183A),
        containerLight = Color(0xFFFCE7F3)
    ),
    // 2: Emerald -> Cyan
    VeloAccentPalette(
        id = 2,
        primary = Color(0xFF10B981),
        gradientEnd = Color(0xFF0EA5E9),
        containerDark = Color(0xFF102E2B),
        containerLight = Color(0xFFD1FAE5)
    ),
    // 3: Sunset Coral -> Red
    VeloAccentPalette(
        id = 3,
        primary = Color(0xFFFF5C35),
        gradientEnd = Color(0xFFEF4444),
        containerDark = Color(0xFF361914),
        containerLight = Color(0xFFFFE6DF)
    ),
    // 4: Rose -> Crimson
    VeloAccentPalette(
        id = 4,
        primary = Color(0xFFF43F5E),
        gradientEnd = Color(0xFFFB7185),
        containerDark = Color(0xFF381620),
        containerLight = Color(0xFFFFE4E6)
    ),
    // 5: Vivid Orange -> Tangerine
    VeloAccentPalette(
        id = 5,
        primary = Color(0xFFFF6B2C),
        gradientEnd = Color(0xFFFB923C),
        containerDark = Color(0xFF361C12),
        containerLight = Color(0xFFFFEDD5)
    ),
    // 6: Amber -> Gold
    VeloAccentPalette(
        id = 6,
        primary = Color(0xFFF59E0B),
        gradientEnd = Color(0xFFFACC15),
        containerDark = Color(0xFF35260C),
        containerLight = Color(0xFFFEF3C7),
        onPrimary = Color(0xFF16130B)
    ),
    // 7: Aqua -> Mint
    VeloAccentPalette(
        id = 7,
        primary = Color(0xFF06B6D4),
        gradientEnd = Color(0xFF2DD4BF),
        containerDark = Color(0xFF0D2B31),
        containerLight = Color(0xFFCFFAFE),
        onPrimary = Color(0xFF081D21)
    ),
    // 8: Silver -> Slate
    VeloAccentPalette(
        id = 8,
        primary = Color(0xFF94A3B8),
        gradientEnd = Color(0xFFCBD5E1),
        containerDark = Color(0xFF232731),
        containerLight = Color(0xFFE2E8F0),
        onPrimary = Color(0xFF111827)
    )
)

// Semantic / iOS-style Settings Badge Colors
val BadgeBlue = Color(0xFF2F80ED)
val BadgeAmber = Color(0xFFF5A623)
val BadgeCyan = Color(0xFF5AC8FA)
val BadgePink = Color(0xFFFF3B6B)
val BadgeIndigo = Color(0xFF5E5CE6)
val BadgeGreen = Color(0xFF34C759)
val BadgeYellow = Color(0xFFFFD60A)
val BadgePurple = Color(0xFFBF5AF2)
val BadgeBrown = Color(0xFFA2845E)
val BadgeGray = Color(0xFF8E8E93)
val BadgeRed = Color(0xFFFF453A)

// Aurora Midnight Navy Surfaces
val AuroraBg = Color(0xFF0B1020)
val AuroraGlowTeal = Color(0xFF11354C)
val AuroraGlowIndigo = Color(0xFF1B234A)
val AuroraGlowViolet = Color(0xFF26123C)
val AuroraGlass = Color(0x303B455C)
val AuroraGlassStrong = Color(0x454A556E)
val AuroraBorder = Color(0x28FFFFFF)
val AuroraBottomBar = Color(0xFF07090F)

// Pure Black AMOLED Surfaces
val PureBlackBg = Color(0xFF000000)
val PureBlackSurface = Color(0xFF161618)
val PureBlackSurfaceHigh = Color(0xFF222226)
val PureBlackBorder = Color(0x1EFFFFFF)

// Crisp Light Surfaces
val StudioLightBg = Color(0xFFF2F4F8)
val StudioLightSurface = Color(0xFFFFFFFF)
val StudioLightSurfaceLow = Color(0xFFE8ECF2)
val StudioLightSurfaceHigh = Color(0xFFDEE4ED)
val StudioLightBorder = Color(0x16000000)
val StudioLightOnSurface = Color(0xFF0F172A)
val StudioLightOnSurfaceVariant = Color(0xFF475569)

// Shared semantic feedback
val VeloEmerald = Color(0xFF34C759)
val VeloAmber = Color(0xFFF5A623)
val VeloError = Color(0xFFFF453A)
val VeloErrorContainerDark = Color(0xFF3B1517)
val VeloErrorContainerLight = Color(0xFFFEE2E2)
