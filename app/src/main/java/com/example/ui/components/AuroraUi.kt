package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.AppBackgroundMode
import com.example.ui.theme.AuroraBg
import com.example.ui.theme.AuroraGlowIndigo
import com.example.ui.theme.AuroraGlowTeal
import com.example.ui.theme.AuroraGlowViolet
import com.example.ui.theme.LocalVeloAppearance
import com.example.ui.theme.PureBlackBg
import com.example.ui.theme.StudioLightBg

/**
 * Ambient full-screen backdrop supporting Aurora, Pure black (AMOLED), and Light modes.
 */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val appearance = LocalVeloAppearance.current
    val accent = appearance.accent

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                when (appearance.backgroundMode) {
                    AppBackgroundMode.AURORA -> {
                        drawRect(color = AuroraBg)
                        // Subtle deep teal glow upper-left
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(AuroraGlowTeal.copy(alpha = 0.85f), Color.Transparent),
                                center = Offset(size.width * 0.25f, size.height * 0.12f),
                                radius = size.width * 0.95f
                            )
                        )
                        // Subtle accent-tinted indigo glow top-right
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(AuroraGlowIndigo.copy(alpha = 0.72f), accent.primary.copy(alpha = 0.12f), Color.Transparent),
                                center = Offset(size.width * 0.88f, size.height * 0.22f),
                                radius = size.width * 0.85f
                            )
                        )
                        // Deep plum/violet glow lower-left
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(AuroraGlowViolet.copy(alpha = 0.95f), Color.Transparent),
                                center = Offset(size.width * 0.18f, size.height * 0.68f),
                                radius = size.width * 1.15f
                            )
                        )
                        // Soft accent wash bottom-right
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(accent.gradientEnd.copy(alpha = 0.14f), Color.Transparent),
                                center = Offset(size.width * 0.82f, size.height * 0.88f),
                                radius = size.width * 0.9f
                            )
                        )
                    }
                    AppBackgroundMode.PURE_BLACK -> {
                        drawRect(color = PureBlackBg)
                    }
                    AppBackgroundMode.LIGHT -> {
                        drawRect(color = StudioLightBg)
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(accent.primary.copy(alpha = 0.08f), Color.Transparent),
                                center = Offset(size.width * 0.85f, size.height * 0.08f),
                                radius = size.width * 0.9f
                            )
                        )
                    }
                }
            },
        content = content
    )
}

/**
 * Translucent glassmorphic card container with crisp thin border adapting to Aurora / Pure black / Light.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    strong: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val appearance = LocalVeloAppearance.current
    val fill = if (strong) appearance.glassSurfaceStrong else appearance.glassSurface
    val border = BorderStroke(0.9.dp, appearance.glassBorder)

    if (onClick != null) {
        Surface(
            onClick = onClick,
            color = fill,
            shape = shape,
            border = border,
            modifier = modifier,
            content = content
        )
    } else {
        Surface(
            color = fill,
            shape = shape,
            border = border,
            modifier = modifier,
            content = content
        )
    }
}

/**
 * Vibrant iOS-style rounded-square icon tile used across Settings and sub-screens.
 */
@Composable
fun VeloColoredIconTile(
    icon: ImageVector,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    iconSize: Dp = 18.dp,
    iconTint: Color = Color.White
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(backgroundColor)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Sleek rounded-square gradient app mark used inside Settings and About screens.
 */
@Composable
fun VeloAppBadge(
    size: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    val appearance = LocalVeloAppearance.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF1A2238),
                        appearance.accent.primary.copy(alpha = 0.55f),
                        appearance.accent.gradientEnd.copy(alpha = 0.8f)
                    )
                )
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size * 0.62f)
                .clip(CircleShape)
                .background(appearance.accentGradient)
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = null,
                tint = appearance.accent.onPrimary,
                modifier = Modifier.size(size * 0.36f)
            )
        }
    }
}
