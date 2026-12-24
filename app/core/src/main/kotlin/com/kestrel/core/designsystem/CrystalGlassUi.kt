// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

/**
 * Rich translucent Liquid Crystal Glass ambient backdrop matching the frosted 3D glass UI.
 * Adapts cleanly to Light, Dark, Purple, Black (OLED), and Custom Accent themes.
 * Uses cached radial gradient orbs on Canvas (zero bitmap blur overhead, 120fps smooth).
 */
@Composable
fun CrystalGlassAmbientBackdrop(
    modifier: Modifier = Modifier,
    accentGlow: Color = KestrelTheme.colors.accent,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = KestrelTheme.colors
    val isLight = colors.isLightTheme
    val backdropColor = colors.canvas

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdropColor)
            .drawWithCache {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) {
                    return@drawWithCache onDrawBehind {}
                }
                val glowAlphaTop = if (isLight) 0.18f else 0.28f
                val glowAlphaMid = if (isLight) 0.14f else 0.24f
                val glowAlphaBot = if (isLight) 0.16f else 0.22f

                val c1 = Offset(w * 0.18f, h * 0.14f)
                val r1 = (w * 0.78f).coerceAtLeast(1f)
                val b1 = Brush.radialGradient(
                    colors = listOf(
                        accentGlow.copy(alpha = glowAlphaTop),
                        accentGlow.copy(alpha = glowAlphaTop * 0.35f),
                        Color.Transparent
                    ),
                    center = c1,
                    radius = r1
                )

                val secondaryAqua = Color(0xFF38BDF8)
                val c2 = Offset(w * 0.88f, h * 0.28f)
                val r2 = (w * 0.68f).coerceAtLeast(1f)
                val b2 = Brush.radialGradient(
                    colors = listOf(
                        secondaryAqua.copy(alpha = glowAlphaMid * 0.72f),
                        secondaryAqua.copy(alpha = glowAlphaMid * 0.22f),
                        Color.Transparent
                    ),
                    center = c2,
                    radius = r2
                )

                val c3 = Offset(w * 0.14f, h * 0.56f)
                val r3 = (w * 0.72f).coerceAtLeast(1f)
                val b3 = Brush.radialGradient(
                    colors = listOf(
                        accentGlow.copy(alpha = glowAlphaMid),
                        accentGlow.copy(alpha = glowAlphaMid * 0.30f),
                        Color.Transparent
                    ),
                    center = c3,
                    radius = r3
                )

                val secondaryLavender = Color(0xFF818CF8)
                val c4 = Offset(w * 0.74f, h * 0.84f)
                val r4 = (w * 0.82f).coerceAtLeast(1f)
                val b4 = Brush.radialGradient(
                    colors = listOf(
                        secondaryLavender.copy(alpha = glowAlphaBot),
                        accentGlow.copy(alpha = glowAlphaBot * 0.38f),
                        Color.Transparent
                    ),
                    center = c4,
                    radius = r4
                )

                onDrawBehind {
                    drawCircle(brush = b1, radius = r1, center = c1)
                    drawCircle(brush = b2, radius = r2, center = c2)
                    drawCircle(brush = b3, radius = r3, center = c3)
                    drawCircle(brush = b4, radius = r4, center = c4)
                }
            }
    ) {
        content()
    }
}

/**
 * Luminous 3D Frosted Crystal Glass modifier (never muddy black):
 * 1) Translucent milky/tinted frosted glass body that lets ambient aurora glow shine through
 * 2) 3D curved top specular highlight + subtle bottom refraction lip
 * 3) Crisp outer crystal bevel hairline rim
 * Safe inside LazyColumn/LazyRow at 120fps with zero per-frame allocations.
 */
fun Modifier.kestrelCrystalGlass(
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    tintOverride: Color? = null
): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) {
        return@drawWithCache onDrawBehind {}
    }
    val r = min(cornerRadius.toPx(), min(w, h) / 2f)
    val cr = CornerRadius(r, r)

    val topTint = tintOverride?.copy(alpha = if (elevated) 0.28f else 0.18f)
        ?: Color.White.copy(alpha = if (elevated) 0.22f else 0.14f)
    val midFill = tintOverride?.copy(alpha = if (elevated) 0.16f else 0.11f)
        ?: Color.White.copy(alpha = if (elevated) 0.12f else 0.08f)
    val botFill = tintOverride?.copy(alpha = if (elevated) 0.12f else 0.08f)
        ?: Color.White.copy(alpha = if (elevated) 0.08f else 0.05f)

    // Soft smoky depth veil behind frost so white/light typography remains crisp on bright backgrounds
    val depthVeil = Color(0xFF141824).copy(alpha = if (elevated) 0.26f else 0.32f)

    val fillBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to topTint,
            0.34f to midFill,
            1.0f to botFill
        ),
        startY = 0f,
        endY = h
    )

    val topSheen = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (elevated) 0.28f else 0.18f),
            Color.White.copy(alpha = 0.04f),
            Color.Transparent
        ),
        startY = 0f,
        endY = h * 0.42f
    )

    val bottomLip = Brush.verticalGradient(
        colors = listOf(
            Color.Transparent,
            Color.White.copy(alpha = if (elevated) 0.10f else 0.06f)
        ),
        startY = h * 0.72f,
        endY = h
    )

    val rimBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (elevated) 0.68f else 0.46f),
            Color.White.copy(alpha = if (elevated) 0.22f else 0.14f),
            Color.White.copy(alpha = if (elevated) 0.40f else 0.24f)
        ),
        startY = 0f,
        endY = h
    )
    val strokePx = (if (elevated) 1.35.dp else 1.dp).toPx()
    val innerRimPx = 0.75.dp.toPx()

    onDrawBehind {
        drawRoundRect(color = depthVeil, cornerRadius = cr)
        drawRoundRect(brush = fillBrush, cornerRadius = cr)
        drawRoundRect(brush = topSheen, cornerRadius = cr)
        drawRoundRect(brush = bottomLip, cornerRadius = cr)
        drawRoundRect(
            brush = rimBrush,
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(w - strokePx, h - strokePx),
            cornerRadius = CornerRadius((r - strokePx / 2f).coerceAtLeast(0f)),
            style = Stroke(width = strokePx)
        )
        if (w > 12f && h > 12f) {
            drawRoundRect(
                color = Color.White.copy(alpha = if (elevated) 0.16f else 0.10f),
                topLeft = Offset(strokePx + innerRimPx, strokePx + innerRimPx),
                size = Size(w - (strokePx + innerRimPx) * 2f, h - (strokePx + innerRimPx) * 2f),
                cornerRadius = CornerRadius((r - strokePx - innerRimPx).coerceAtLeast(0f)),
                style = Stroke(width = innerRimPx)
            )
        }
    }
}

@Composable
fun CrystalGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    tintOverride: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .kestrelCrystalGlass(
                cornerRadius = cornerRadius,
                elevated = elevated,
                tintOverride = tintOverride
            ),
        content = content
    )
}

@Composable
fun CrystalGlassCircleButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    size: Dp = 42.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .kestrelCrystalGlass(cornerRadius = size / 2, elevated = true)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun CrystalGlassTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .kestrelCrystalGlass(cornerRadius = 18.dp, elevated = false)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEachIndexed { index, title ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .then(
                        if (selected) {
                            Modifier.kestrelCrystalGlass(
                                cornerRadius = 14.dp,
                                elevated = true,
                                tintOverride = colors.accent
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else colors.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}
