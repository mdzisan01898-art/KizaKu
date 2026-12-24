// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Flat translucent card: no white sheen, no glow. */
fun Modifier.kizakuFlatCard(
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    tintOverride: Color? = null
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val base = this.background(Color(0xFF1B1A1F).copy(alpha = if (elevated) 0.62f else 0.50f), shape)
    val tinted = if (tintOverride != null) base.background(tintOverride.copy(alpha = 0.22f), shape) else base
    return tinted.border(1.dp, Color.White.copy(alpha = 0.07f), shape)
}

@Composable
private fun SkeletonBlock(
    phase: State<Float>,
    modifier: Modifier,
    shape: Shape = RoundedCornerShape(14.dp)
) {
    ShimmerSurface(phase = phase, modifier = modifier.clip(shape))
}

@Composable
fun KizakuHomeSkeleton(modifier: Modifier = Modifier) {
    val phase = rememberShimmerPhase()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(KestrelTheme.colors.canvas),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SkeletonBlock(phase, Modifier.fillMaxWidth().height(400.dp), RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
        repeat(2) {
            SkeletonBlock(phase, Modifier.padding(start = 16.dp).width(160.dp).height(18.dp), RoundedCornerShape(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                repeat(3) {
                    SkeletonBlock(phase, Modifier.weight(1f).height(166.dp))
                }
            }
        }
    }
}

@Composable
fun KizakuDetailSkeleton(modifier: Modifier = Modifier) {
    val phase = rememberShimmerPhase()
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            SkeletonBlock(phase, Modifier.fillMaxWidth().height(300.dp), RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
            Row(
                modifier = Modifier.align(Alignment.BottomStart).statusBarsPadding().padding(16.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(Modifier.width(104.dp).height(154.dp).kizakuFlatCard(14.dp, elevated = true))
                Box(Modifier.width(180.dp).height(44.dp).kizakuFlatCard(12.dp, elevated = true))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SkeletonBlock(phase, Modifier.weight(1f).height(48.dp), CircleShape)
            SkeletonBlock(phase, Modifier.size(48.dp), CircleShape)
            SkeletonBlock(phase, Modifier.size(48.dp), CircleShape)
        }
        repeat(3) {
            SkeletonBlock(phase, Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(110.dp), RoundedCornerShape(20.dp))
        }
    }
}

/** 3-column cover grid shown while a manga or novel provider list loads. */
@Composable
fun KizakuGridSkeleton(modifier: Modifier = Modifier) {
    val phase = rememberShimmerPhase()
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        repeat(3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(3) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SkeletonBlock(phase, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                        SkeletonBlock(phase, Modifier.fillMaxWidth(0.75f).height(12.dp), RoundedCornerShape(4.dp))
                    }
                }
            }
        }
    }
}

/** Pulse alpha for readers, where the placeholder must follow the reader's own colors. */
@Composable
private fun rememberSkeletonPulse(): State<Float> =
    rememberInfiniteTransition(label = "readerSkeleton").animateFloat(
        initialValue = 0.07f,
        targetValue = 0.18f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "readerSkeletonAlpha"
    )

/** Full page placeholder for the manga reader. */
@Composable
fun KizakuReaderPageSkeleton(color: Color, modifier: Modifier = Modifier) {
    val alpha by rememberSkeletonPulse()
    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(12.dp)
            .background(color.copy(alpha = alpha), RoundedCornerShape(12.dp))
    )
}

/** Paragraph placeholder for the novel reader. */
@Composable
fun KizakuTextSkeleton(color: Color, modifier: Modifier = Modifier) {
    val alpha by rememberSkeletonPulse()
    Column(
        modifier = modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 22.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(18) { line ->
            val width = if (line % 6 == 5) 0.55f else 1f
            Box(
                Modifier
                    .fillMaxWidth(width)
                    .height(14.dp)
                    .background(color.copy(alpha = alpha), RoundedCornerShape(5.dp))
            )
        }
    }
}
